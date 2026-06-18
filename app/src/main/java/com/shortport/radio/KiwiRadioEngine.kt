package com.shortport.radio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.util.Log
import com.shortport.radio.kiwi.ImaAdpcm
import com.shortport.radio.kiwi.kiwiMode
import com.shortport.radio.kiwi.parseDirectory
import com.shortport.radio.kiwi.passband
import com.shortport.radio.kiwi.resample
import com.shortport.radio.kiwi.wfSampleToUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import java.util.concurrent.TimeUnit

private const val TAG = "ShortportKiwi"
private const val AUDIO_RATE = 12000
private const val WF_HDR = 16          // "W/F" tag + pad + x_bin/flags/seq (3×u32) before 1024 bins
// Display window tuned to observed KiwiSDR waterfall data (noise floor ~-123 dBm,
// carriers ~-104). The -110..-20 default put everything below the floor → all black.
// ponytail: fixed window; if another receiver renders black, switch to a smoothed
// per-frame auto-scale (EMA of frame min/max → [0,1]).
private const val WF_MIN_DBM = -128
private const val WF_MAX_DBM = -90

/**
 * Real KiwiSDR client. Two WebSockets per receiver — `/SND` (audio) and `/W/F`
 * (waterfall) — plus text `SET` commands for tune/mode/volume.
 * Protocol: https://github.com/jks-prv/kiwiclient
 */
class KiwiRadioEngine(
    private val scope: CoroutineScope,
    private val store: SettingsStore? = null,
) : RadioEngine {

    override val stations = MutableStateFlow<List<Station>>(
        // seed so the picker isn't empty before the live directory loads
        listOf(Station("Loading directory…", "kiwisdr.com/public", "mock:0"))
    )

    private val _state = MutableStateFlow(RadioState(station = stations.value.first()))
    override val state = _state.asStateFlow()

    private val _waterfall = MutableSharedFlow<FloatArray>(extraBufferCapacity = 8)
    override val waterfall = _waterfall.asSharedFlow()

    private val http = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)   // long-lived streams
        .build()

    private var sndWs: WebSocket? = null
    private var wfWs: WebSocket? = null
    private var sndFrames = 0
    private var wfFrames = 0
    // gate live SET commands until each socket's handshake is done — sending
    // mod/zoom before the server processes `auth` stalls it after 1 MSG.
    @Volatile private var sndReady = false
    @Volatile private var wfReady = false
    private var keepalive: Job? = null
    private var wfWatchdog: Job? = null
    private var sndWatchdog: Job? = null
    private var liveMonitor: Job? = null
    private var saveJob: Job? = null
    @Volatile private var lastSndMs = 0L          // wall-clock of the last audio frame
    @Volatile private var lastMeterMs = 0L        // throttle for meter state emissions
    @Volatile private var peakSmoothed = 0f       // per-frame peak (decayed); emitted throttled
    private val adpcm = ImaAdpcm()

    private val audio: AudioTrack = run {
        val min = AudioTrack.getMinBufferSize(
            AUDIO_RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(AUDIO_RATE)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .build()
            )
            // ~2s buffer (rate*2 bytes/s * 2s) so internet jitter can't starve playback
            .setBufferSizeInBytes(maxOf(min * 4, AUDIO_RATE * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    override fun refreshStations() {
        scope.launch(Dispatchers.IO) {
            try {
                // rx-tx.info: un-gated KiwiSDR directory (kiwisdr.com/public is behind a bot gate)
                val req = Request.Builder()
                    .url("https://rx-tx.info/map-sdr-points")
                    .header("User-Agent", "Mozilla/5.0")
                    .build()
                http.newCall(req).execute().use { resp ->
                    val list = parseDirectory(resp.body?.string().orEmpty())
                    _state.value = _state.value.copy(status = "dir: ${list.size} rx")
                    if (list.isNotEmpty()) stations.value = list
                }
            } catch (e: Throwable) {
                _state.value = _state.value.copy(status = "dir err: ${e.javaClass.simpleName}")
            }
        }
    }

    override fun connect(station: Station) {
        // guard against placeholder/bad hosts so a stray tap can't crash with "Invalid URL port"
        val port = station.host.substringAfterLast(':', "").toIntOrNull()
        if (':' !in station.host || port == null || port !in 1..65535) {
            _state.value = _state.value.copy(status = "no receiver yet")
            return
        }
        disconnect()
        adpcm.reset()
        sndFrames = 0
        wfFrames = 0
        sndReady = false
        wfReady = false
        peakSmoothed = 0f
        lastSndMs = System.currentTimeMillis()
        _state.value = _state.value.copy(live = false)
        audio.play()
        val ts = System.currentTimeMillis() / 1000
        val base = "ws://${station.host}/$ts"
        _state.value = _state.value.copy(station = station, connected = false, buffering = true, wfAvailable = true, status = "connecting…")
        Log.i(TAG, "connect → $base  (SND + W/F)")

        sndWs = http.newWebSocket(Request.Builder().url("$base/SND").build(), SndListener())
        wfWs = http.newWebSocket(Request.Builder().url("$base/W/F").build(), WfListener())

        keepalive = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(1000)
                if (sndReady) sndWs?.send("SET keepalive")
                if (wfReady) wfWs?.send("SET keepalive")
            }
        }

        // WF watchdog: after switching servers (esp. after a dead/busy receiver), the new
        // W/F channel can come up empty — socket opens, setup is sent, but the server streams
        // no frames while audio is fine. Reopen the W/F socket to grab a fresh channel slot.
        wfWatchdog = scope.launch(Dispatchers.IO) {
            var tries = 0
            while (isActive && tries < 3) {
                delay(5000)
                if (sndFrames > 4 && wfFrames == 0) {   // audio alive, waterfall never started
                    tries++
                    Log.w(TAG, "WF watchdog: audio live but no waterfall → reopening W/F (try $tries)")
                    reopenWf(station.host)
                } else if (wfFrames > 0) break
            }
            if (wfFrames == 0 && sndFrames > 4) {   // gave up — receiver has no waterfall
                Log.w(TAG, "WF watchdog: no waterfall on this receiver, disabling view")
                _state.value = _state.value.copy(wfAvailable = false)
            }
        }
        // SND watchdog: the audio channel sometimes opens (HTTP 101) but the server
        // streams no frames — flaky/channel-limited receivers. Reopen the SND socket to
        // grab a fresh channel; after a few tries, give up and surface "no audio".
        // Gentle, not aggressive: KiwiSDR rate-limits per IP, so hammering reconnects makes
        // it worse. One fresh-channel retry, then give up gracefully.
        sndWatchdog = scope.launch(Dispatchers.IO) {
            delay(9000)
            if (sndFrames == 0) {
                Log.w(TAG, "SND watchdog: no audio frames → one fresh-channel retry")
                reopenSnd(station.host)
                delay(9000)
            }
            if (sndFrames == 0) {
                Log.w(TAG, "SND watchdog: no audio on this receiver")
                _state.value = _state.value.copy(buffering = false, status = "no audio")
            }
        }

        // Live monitor: once streaming, if audio frames stop for >7s the stream has
        // stalled mid-session (KiwiSDR drops/idles flaky channels). Reconnect to self-heal
        // instead of sitting frozen. Only fires while connected, so it can't storm a dead rx.
        liveMonitor = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(4000)
                val st = _state.value
                if (st.powered && st.connected && System.currentTimeMillis() - lastSndMs > 7000) {
                    Log.w(TAG, "live monitor: audio stalled mid-stream → reconnecting")
                    connect(st.station)   // disconnect()s + reopens; launches a fresh monitor
                    return@launch
                }
            }
        }
        scheduleSave()   // remember the chosen receiver
    }

    private fun reopenWf(host: String) {
        wfReady = false
        runCatching { wfWs?.close(1000, null) }
        val ts = System.currentTimeMillis() / 1000
        wfWs = http.newWebSocket(Request.Builder().url("ws://$host/$ts/W/F").build(), WfListener())
    }

    private fun reopenSnd(host: String) {
        sndReady = false
        runCatching { sndWs?.close(1000, null) }
        val ts = System.currentTimeMillis() / 1000
        sndWs = http.newWebSocket(Request.Builder().url("ws://$host/$ts/SND").build(), SndListener())
    }

    override fun disconnect() {
        sndReady = false
        wfReady = false
        keepalive?.cancel(); keepalive = null
        wfWatchdog?.cancel(); wfWatchdog = null
        sndWatchdog?.cancel(); sndWatchdog = null
        liveMonitor?.cancel(); liveMonitor = null
        sndWs?.close(1000, null); sndWs = null
        wfWs?.close(1000, null); wfWs = null
        runCatching { audio.pause(); audio.flush() }
        _state.value = _state.value.copy(connected = false, buffering = false, peakLevel = 0f, status = "idle")
    }

    override fun tune(freqKhz: Double) {
        val f = freqKhz.coerceIn(100.0, 30_000.0)
        _state.value = _state.value.copy(freqKhz = f)
        // sends are no-ops until handshake done; the handshake applies current state
        sendMod(f, _state.value.mode)
        sendWfTune()
        scheduleSave()
    }

    /** Cold-start entry: restore the last receiver + tuning, else fall back to a default. */
    fun restoreOrConnectDefault() {
        refreshStations()
        val s = store?.load()
        if (s != null) {
            _state.value = _state.value.copy(
                freqKhz = s.freqKhz, mode = s.mode, bandwidthHz = s.bandwidthHz,
                wfZoom = s.wfZoom, volume = s.volume,
                memories = List(MEMORY_SLOTS) { s.memories.getOrNull(it) },
            )
            runCatching { audio.setVolume(s.volume) }
            connect(Station(s.name, s.location, s.host))   // handshake re-applies the state above
        } else {
            tune(10000.0)
            connect(Station("Japan", "Aichi, JP", "aa842.jp:8073"))
        }
    }

    /** Debounced persist — freq changes fire rapidly from the knob, so coalesce. */
    private fun scheduleSave() {
        val st = store ?: return
        saveJob?.cancel()
        saveJob = scope.launch(Dispatchers.IO) {
            delay(800)
            val s = _state.value
            st.save(SavedSettings(s.station.host, s.station.name, s.station.location,
                s.freqKhz, s.mode, s.bandwidthHz, s.wfZoom, s.volume, s.memories))
        }
    }

    /** Recenter + rezoom the waterfall to current state (no-op until WF handshake done). */
    private fun sendWfTune() {
        if (!wfReady) return
        wfWs?.send("SET zoom=${_state.value.wfZoom} cf=${_state.value.freqKhz.toInt()}")
    }

    override fun setZoom(zoom: Int) {
        _state.value = _state.value.copy(wfZoom = zoom.coerceIn(0, 14))
        sendWfTune()
        scheduleSave()
    }

    override fun previewFreq(freqKhz: Double) {
        // readout-only: no server send, so the waterfall can pan client-side during a drag
        _state.value = _state.value.copy(freqKhz = freqKhz.coerceIn(100.0, 30_000.0))
    }

    override fun saveMemory(index: Int) {
        val s = _state.value
        if (index !in s.memories.indices) return
        val slot = MemorySlot(s.station.host, s.station.name, s.station.location, s.freqKhz, s.mode, s.bandwidthHz)
        val mem = s.memories.toMutableList().also { it[index] = slot }
        _state.value = s.copy(memories = mem, savedSlot = index)
        scheduleSave()
        // clear the "SET" flash after a beat
        scope.launch { delay(1300); if (_state.value.savedSlot == index) _state.value = _state.value.copy(savedSlot = null) }
    }

    override fun recallMemory(index: Int) {
        val m = _state.value.memories.getOrNull(index) ?: return
        val switching = m.host != _state.value.station.host
        _state.value = _state.value.copy(freqKhz = m.freqKhz, mode = m.mode, bandwidthHz = m.bandwidthHz)
        if (switching) {
            connect(Station(m.name, m.location, m.host))   // handshake re-applies freq/mode above
        } else {
            sendMod(m.freqKhz, m.mode)
            sendWfTune()
        }
        scheduleSave()
    }

    override fun setPower(on: Boolean) {
        Log.i(TAG, "setPower(on=$on) powered=${_state.value.powered} connected=${_state.value.connected} sndWs=${sndWs != null}")
        if (on == _state.value.powered) return
        if (on) {
            _state.value = _state.value.copy(powered = true)
            connect(_state.value.station)
        } else {
            disconnect()
            _state.value = _state.value.copy(powered = false, status = "off")
        }
    }

    override fun setMode(mode: Mode) {
        _state.value = _state.value.copy(mode = mode)
        sendMod(_state.value.freqKhz, mode)
        scheduleSave()
    }

    override fun setVolume(v: Float) {
        val vol = v.coerceIn(0f, 1f)
        _state.value = _state.value.copy(volume = vol)
        runCatching { audio.setVolume(vol) }
        scheduleSave()
    }

    private fun sendMod(freqKhz: Double, mode: Mode) {
        if (!sndReady) return   // handshake re-applies state once ready
        val (lo, hi) = passband(mode, _state.value.bandwidthHz)
        sndWs?.send("SET mod=${kiwiMode(mode)} low_cut=$lo high_cut=$hi freq=${"%.2f".format(freqKhz)}")
    }

    override fun setBandwidth(hz: Int) {
        _state.value = _state.value.copy(bandwidthHz = hz.coerceIn(500, 12_000))
        sendMod(_state.value.freqKhz, _state.value.mode)   // re-sends mod with the new passband
        scheduleSave()
    }

    // KiwiSDR DSP commands (verified against rx_sound_cmd.cpp / rx_noise.h):
    //   nb algo: NB_OFF=0 NB_STD=1 ; nb type: NB_BLANKER=0
    //   nr algo: NR_OFF=0 NR_WDSP=1 ; nr type: NR_DENOISE=0 NR_AUTONOTCH=1 (shared NR engine)
    override fun setNb(on: Boolean) { _state.value = _state.value.copy(nb = on); applyNb() }
    override fun setNr(on: Boolean) { _state.value = _state.value.copy(nr = on); applyNr() }
    override fun setNotch(on: Boolean) { _state.value = _state.value.copy(notch = on); applyNr() }

    private fun applyNb() {
        if (!sndReady) return
        val on = _state.value.nb
        sndWs?.send("SET nb algo=${if (on) 1 else 0}")
        sndWs?.send("SET nb type=0 en=${if (on) 1 else 0}")
    }

    private fun applyNr() {
        if (!sndReady) return
        val s = _state.value
        sndWs?.send("SET nr algo=${if (s.nr || s.notch) 1 else 0}")   // engine on if either NR type is on
        sndWs?.send("SET nr type=0 en=${if (s.nr) 1 else 0}")          // de-noise
        sndWs?.send("SET nr type=1 en=${if (s.notch) 1 else 0}")       // auto-notch
    }

    // ---- audio socket ----
    private inner class SndListener : WebSocketListener() {
        override fun onOpen(ws: WebSocket, response: Response) {
            Log.i(TAG, "SND onOpen code=${response.code} → SET auth")
            ws.send("SET auth t=kiwi p=")
            // Mirror W/F: the sample_rate MSG normally drives the audio-start handshake, but
            // some connections send no MSG, so it never fires and audio stays dead. Fall back
            // to starting audio on a timer once auth has had time to process.
            scope.launch(Dispatchers.IO) {
                delay(800)
                if (!audioStarted) startAudio(ws, 12000)
            }
        }

        override fun onMessage(ws: WebSocket, text: String) {
            Log.d(TAG, "SND text MSG: ${text.take(80)}")
            handleMsg(ws, text)
        }

        override fun onMessage(ws: WebSocket, bytes: ByteString) {
            try {
                val b = bytes.toByteArray()
                if (b.size < 3) return
                when (tag(b)) {
                    "MSG" -> handleMsg(ws, String(b, Charsets.US_ASCII))
                    "SND" -> handleSnd(b)
                    else -> Log.d(TAG, "SND unknown tag '${tag(b)}' ${b.size}B")
                }
            } catch (e: Exception) { Log.e(TAG, "SND frame error", e) }
        }

        override fun onClosed(ws: WebSocket, code: Int, reason: String) {
            Log.w(TAG, "SND closed code=$code reason=$reason")
        }

        @Volatile private var audioStarted = false
        @Volatile private var arSent = false

        /** Send the audio-start commands once (from the sample_rate MSG, or the timer fallback). */
        private fun startAudio(ws: WebSocket, audioRate: Int) {
            if (audioStarted) return
            audioStarted = true
            sndReady = true     // now safe to send live SET commands
            // out must match our AudioTrack rate (we play natively at audioRate, no resample)
            if (!arSent) { arSent = true; ws.send("SET AR OK in=$audioRate out=$audioRate") }
            ws.send("SET squelch=0 max=0")
            ws.send("SET gen=0 mix=-1")
            ws.send("SET compression=0")            // raw PCM, no ADPCM
            ws.send("SET agc=1 hang=0 thresh=-100 slope=6 decay=1000 manGain=50")
            sendMod(_state.value.freqKhz, _state.value.mode)
            applyNb()      // re-apply noise settings so they survive (re)connects
            applyNr()
            ws.send("SET keepalive")
        }

        private fun handleMsg(ws: WebSocket, msg: String) {
            Log.d(TAG, "SND MSG: ${msg.removePrefix("MSG ").take(80)}")
            // audio_rate + sample_rate arrive in separate MSGs, so these must be independent ifs.
            if ("audio_rate=" in msg && !arSent) {
                val rate = Regex("audio_rate=(\\d+)").find(msg)?.groupValues?.get(1)?.toIntOrNull() ?: 12000
                arSent = true
                ws.send("SET AR OK in=$rate out=$rate")
            }
            if ("sample_rate=" in msg && !audioStarted) {
                val sr = Regex("sample_rate=([\\d.]+)").find(msg)?.groupValues?.get(1)?.toFloatOrNull()?.toInt() ?: 12000
                startAudio(ws, sr)
            }
            if ("too_busy" in msg) _state.value = _state.value.copy(status = "audio full")
            if ("down" in msg) _state.value = _state.value.copy(status = "receiver offline")
        }

        private fun handleSnd(b: ByteArray) {
            if (b.size < 10) return
            // require a few frames before declaring "on air" so flaky/1-frame receivers are skipped
            ++sndFrames
            lastSndMs = System.currentTimeMillis()
            if (sndFrames == 1 || sndFrames % 50 == 0) Log.i(TAG, "SND audio frame #$sndFrames (${b.size}B)")
            if (!_state.value.connected && sndFrames >= 4) {
                _state.value = _state.value.copy(connected = true, buffering = false, live = true)
            }
            if (sndFrames <= 4 || sndFrames % 20 == 0)
                _state.value = _state.value.copy(status = "S$sndFrames W$wfFrames")
            val flags = b[3].toInt()
            val smeter = ((b[8].toInt() and 0xFF) shl 8) or (b[9].toInt() and 0xFF)
            val pcm = if (flags and 0x10 != 0) {
                adpcm.decode(b, 10, b.size - 10)                       // IMA ADPCM
            } else {
                val n = (b.size - 10) / 2
                ShortArray(n) { i -> bigEndianShort(b, 10 + i * 2) }    // raw PCM16 BE (KiwiSDR '>i2')
            }
            // peak meter: max |sample| this frame, fast attack, slow decay (computed every frame)
            var mx = 0
            for (i in pcm.indices) { val a = kotlin.math.abs(pcm[i].toInt()); if (a > mx) mx = a }
            peakSmoothed = maxOf((mx / 32767f).coerceIn(0f, 1f), peakSmoothed * 0.82f)
            // throttle meter state emissions to ~11 Hz so the UI doesn't recompose per frame
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastMeterMs >= 90) {
                lastMeterMs = nowMs
                _state.value = _state.value.copy(
                    signalDb = (smeter * 0.1 - 127).toInt().coerceIn(-130, 0),
                    peakLevel = peakSmoothed,
                )
            }
            // non-blocking: never stall the WebSocket reader thread on a full audio buffer
            // ponytail: drops samples on initial burst; fine for live listening
            audio.write(pcm, 0, pcm.size, AudioTrack.WRITE_NON_BLOCKING)
        }

        override fun onFailure(ws: WebSocket, t: Throwable, r: Response?) {
            Log.e(TAG, "SND onFailure code=${r?.code} ${t.javaClass.simpleName}: ${t.message}", t)
            _state.value = _state.value.copy(connected = false, buffering = false, status = "audio: ${t.message}")
        }
    }

    // ---- waterfall socket ----
    private inner class WfListener : WebSocketListener() {
        @Volatile private var setupDone = false

        override fun onOpen(ws: WebSocket, response: Response) {
            Log.i(TAG, "W/F onOpen code=${response.code} → SET auth")
            ws.send("SET auth t=kiwi p=")   // setup waits until auth is processed
            // A first MSG normally triggers setup — but on RECONNECT many receivers send
            // no MSG on this socket, so setup would never fire and the waterfall stays dead
            // (audio is fine: its handshake is driven by the always-sent sample_rate MSG).
            // Fall back to sending setup on a timer once auth has had time to process.
            scope.launch(Dispatchers.IO) {
                delay(700)
                if (!setupDone) { Log.i(TAG, "W/F no MSG after auth → setup via timeout"); sendWfSetup(ws) }
            }
        }

        override fun onMessage(ws: WebSocket, text: String) {
            Log.d(TAG, "W/F text MSG: ${text.take(80)}")
        }

        private fun sendWfSetup(ws: WebSocket) {
            if (setupDone) return
            setupDone = true
            wfReady = true      // now safe to send live SET commands
            Log.i(TAG, "W/F sending waterfall setup")
            ws.send("SET maxdb=$WF_MAX_DBM mindb=$WF_MIN_DBM")
            ws.send("SET zoom=${_state.value.wfZoom} cf=${_state.value.freqKhz.toInt()}")
            ws.send("SET wf_speed=4")
            ws.send("SET wf_comp=0")
            ws.send("SET keepalive")
        }

        override fun onMessage(ws: WebSocket, bytes: ByteString) {
            val b = bytes.toByteArray()
            if (b.size < 3) return
            if (tag(b) == "MSG") {
                if (!setupDone) sendWfSetup(ws)   // first MSG path (whichever wins the race with the timer)
                return
            }
            if (tag(b) != "W/F" || b.size <= WF_HDR) return
            ++wfFrames
            if (wfFrames == 1 || wfFrames % 50 == 0) Log.i(TAG, "W/F frame #$wfFrames (${b.size}B)")
            _state.value = _state.value.copy(live = true, wfAvailable = true)
            if (wfFrames <= 4 || wfFrames % 20 == 0)
                _state.value = _state.value.copy(status = "S$sndFrames W$wfFrames")
            val bins = FloatArray(b.size - WF_HDR) { i ->
                wfSampleToUnit(b[WF_HDR + i].toInt() and 0xFF, WF_MIN_DBM, WF_MAX_DBM)
            }
            _waterfall.tryEmit(resample(bins, FFT_BINS))
        }

        override fun onClosed(ws: WebSocket, code: Int, reason: String) {
            Log.w(TAG, "W/F closed code=$code reason=$reason")
        }

        override fun onFailure(ws: WebSocket, t: Throwable, r: Response?) {
            Log.e(TAG, "W/F onFailure code=${r?.code} ${t.javaClass.simpleName}: ${t.message}", t)
        }
    }

    private fun tag(b: ByteArray) = String(b, 0, 3, Charsets.US_ASCII)

    private fun bigEndianShort(b: ByteArray, i: Int): Short =
        (((b[i].toInt() and 0xFF) shl 8) or (b[i + 1].toInt() and 0xFF)).toShort()
}
