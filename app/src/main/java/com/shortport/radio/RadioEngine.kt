package com.shortport.radio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class Mode { LSB, USB, AM, SAM, CW, NBFM }

data class Station(
    val name: String,
    val location: String,
    val host: String,
    val users: Int = 0,        // current listeners
    val usersMax: Int = 0,     // audio channel capacity (free slot if users < usersMax)
    val snr: Int = 0,          // receiver-reported signal-to-noise (dB)
)

/** A tuning snapshot saved to a memory button: receiver + where you were on it. */
data class MemorySlot(
    val host: String, val name: String, val location: String,
    val freqKhz: Double, val mode: Mode, val bandwidthHz: Int,
)

/** Number of memory preset buttons on the deck. */
const val MEMORY_SLOTS = 10

data class RadioState(
    val freqKhz: Double = 9750.0,
    val mode: Mode = Mode.AM,
    val volume: Float = 0.7f,
    val bandwidthHz: Int = 6000,      // audio passband width; user-adjustable
    val nb: Boolean = false,          // noise blanker
    val nr: Boolean = false,          // noise reduction
    val notch: Boolean = false,       // auto-notch
    val wfZoom: Int = 9,              // waterfall zoom level (KiwiSDR 0..14); sets span
    val powered: Boolean = true,      // false = standby: audio stopped, screen dimmed
    val station: Station,
    val connected: Boolean = false,   // audio is streaming
    val buffering: Boolean = false,   // connecting / waiting for the first audio frames
    val live: Boolean = false,        // receiver is responsive (audio and/or waterfall frames seen)
    val wfAvailable: Boolean = true,  // false = this receiver streams audio but no waterfall
    val signalDb: Int = -110,
    val peakLevel: Float = 0f,        // audio peak meter, 0f..1f
    val status: String = "idle",
    val memories: List<MemorySlot?> = List(MEMORY_SLOTS) { null },
    val savedSlot: Int? = null,   // transient: slot just written → LCD flashes "SET"
)

/** A named shortwave broadcast meter band and a representative tuning point. */
data class Band(val label: String, val centerKhz: Double)

val SW_BANDS = listOf(
    Band("120m", 2400.0), Band("90m", 3300.0), Band("75m", 3950.0),
    Band("60m", 4900.0), Band("49m", 6000.0), Band("41m", 7300.0),
    Band("31m", 9500.0), Band("25m", 11700.0), Band("22m", 13600.0),
    Band("19m", 15300.0), Band("16m", 17600.0), Band("13m", 21500.0),
)

/** Frequency bins per waterfall column, low → high. */
const val FFT_BINS = 320

interface RadioEngine {
    val state: StateFlow<RadioState>

    /** One waterfall column per emission: FFT_BINS magnitudes in 0f..1f, low freq → high. */
    val waterfall: SharedFlow<FloatArray>

    /** Selectable receivers; updated live when the KiwiSDR directory loads. */
    val stations: StateFlow<List<Station>>

    fun connect(station: Station)
    fun disconnect()
    fun tune(freqKhz: Double)
    /** Update the displayed frequency only (no server retune) — for live drag preview. */
    fun previewFreq(freqKhz: Double)
    /** Standby: false stops audio + closes streams; true reconnects. */
    fun setPower(on: Boolean)
    fun setMode(mode: Mode)
    fun setVolume(v: Float)
    fun setBandwidth(hz: Int)
    fun setNb(on: Boolean)
    fun setNr(on: Boolean)
    fun setNotch(on: Boolean)
    fun setZoom(zoom: Int)
    /** Write the current tuning snapshot into memory slot [index] (press-and-hold). */
    fun saveMemory(index: Int)
    /** Recall slot [index]: retune, switching receiver if the snapshot is on another. */
    fun recallMemory(index: Int)
    fun refreshStations()
}

/**
 * Synthetic engine: paints a believable HF waterfall (noise floor + drifting
 * carriers + the tuned signal) and a wandering S-meter so the whole UI is alive
 * before the real KiwiSDR WebSocket client is wired in. No audio yet.
 *
 * ponytail: mock has no real DSP/audio — it exists to drive the UI. Replaced by
 * KiwiRadioEngine once the stream protocol research lands.
 */
class MockRadioEngine(private val scope: CoroutineScope) : RadioEngine {
    override val stations = MutableStateFlow(
        listOf(
            Station("Demo Oscillator", "offline mock", "mock:0"),
        )
    )

    override fun refreshStations() = Unit

    private val _state = MutableStateFlow(RadioState(station = stations.value.first()))
    override val state = _state.asStateFlow()

    private val _waterfall = MutableSharedFlow<FloatArray>(extraBufferCapacity = 8)
    override val waterfall = _waterfall.asSharedFlow()

    init {
        scope.launch(Dispatchers.Default) {
            var t = 0.0
            val emitters = MutableList(6) { Random.nextDouble() }   // drifting carriers, 0..1 across band
            while (isActive) {
                val st = _state.value
                val frame = FloatArray(FFT_BINS) { Random.nextFloat() * 0.16f }  // noise floor

                for (k in emitters.indices) {
                    emitters[k] = (emitters[k] + (Random.nextDouble() - 0.5) * 0.003).coerceIn(0.0, 1.0)
                    val center = (emitters[k] * FFT_BINS).toInt()
                    val amp = (0.45f + 0.4f * sin(t * 0.6 + k).toFloat()).coerceIn(0.15f, 0.92f)
                    addGaussian(frame, center, 3.5, amp)
                }
                // the signal you're tuned to, parked mid-span, width set by mode
                if (st.connected) addGaussian(frame, FFT_BINS / 2, modeWidthBins(st.mode), 0.96f)

                _waterfall.tryEmit(frame)

                if (st.connected) {
                    _state.value = st.copy(
                        signalDb = (-72 + (sin(t) * 22).toInt()).coerceIn(-120, -15),
                        peakLevel = (0.45f + 0.4f * sin(t * 2.7).toFloat()).coerceIn(0f, 0.95f),
                    )
                }
                t += 0.05
                delay(45)   // ~22 fps
            }
        }
    }

    override fun connect(station: Station) {
        _state.value = _state.value.copy(station = station, connected = true, status = "connected (mock)")
    }

    override fun disconnect() {
        _state.value = _state.value.copy(connected = false, status = "idle")
    }

    override fun tune(freqKhz: Double) {
        _state.value = _state.value.copy(freqKhz = freqKhz.coerceIn(100.0, 30_000.0))
    }

    override fun setMode(mode: Mode) {
        _state.value = _state.value.copy(mode = mode)
    }

    override fun setVolume(v: Float) {
        _state.value = _state.value.copy(volume = v.coerceIn(0f, 1f))
    }

    override fun setBandwidth(hz: Int) {
        _state.value = _state.value.copy(bandwidthHz = hz.coerceIn(500, 12_000))
    }

    override fun setNb(on: Boolean) { _state.value = _state.value.copy(nb = on) }
    override fun setNr(on: Boolean) { _state.value = _state.value.copy(nr = on) }
    override fun setNotch(on: Boolean) { _state.value = _state.value.copy(notch = on) }

    override fun setZoom(zoom: Int) {
        _state.value = _state.value.copy(wfZoom = zoom.coerceIn(0, 14))
    }

    override fun previewFreq(freqKhz: Double) {
        _state.value = _state.value.copy(freqKhz = freqKhz.coerceIn(100.0, 30_000.0))
    }

    override fun setPower(on: Boolean) {
        _state.value = _state.value.copy(powered = on)
    }

    override fun saveMemory(index: Int) {
        val s = _state.value
        val slot = MemorySlot(s.station.host, s.station.name, s.station.location, s.freqKhz, s.mode, s.bandwidthHz)
        val mem = s.memories.toMutableList().also { it[index] = slot }
        _state.value = s.copy(memories = mem, savedSlot = index)
        scope.launch { delay(1300); if (_state.value.savedSlot == index) _state.value = _state.value.copy(savedSlot = null) }
    }

    override fun recallMemory(index: Int) {
        val m = _state.value.memories.getOrNull(index) ?: return
        _state.value = _state.value.copy(
            station = Station(m.name, m.location, m.host),
            freqKhz = m.freqKhz, mode = m.mode, bandwidthHz = m.bandwidthHz, connected = true,
        )
    }
}

private fun modeWidthBins(mode: Mode): Double = when (mode) {
    Mode.CW -> 1.2
    Mode.LSB, Mode.USB -> 3.0
    Mode.NBFM -> 5.0
    Mode.AM, Mode.SAM -> 6.0
}

/** Add a Gaussian bump centered at [center] (bin index) into [frame], clamped to 1f. */
private fun addGaussian(frame: FloatArray, center: Int, sigma: Double, amp: Float) {
    val span = (sigma * 4).toInt().coerceAtLeast(1)
    for (i in (center - span)..(center + span)) {
        if (i < 0 || i >= frame.size) continue
        val d = (i - center).toDouble()
        frame[i] = (frame[i] + amp * exp(-(d * d) / (2 * sigma * sigma)).toFloat()).coerceAtMost(1f)
    }
}
