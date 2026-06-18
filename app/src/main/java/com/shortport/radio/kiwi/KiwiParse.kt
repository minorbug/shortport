package com.shortport.radio.kiwi

import com.shortport.radio.Mode
import com.shortport.radio.Station

/**
 * Pure KiwiSDR protocol helpers — no Android, no I/O, so they're unit-testable.
 * Protocol reference: https://github.com/jks-prv/kiwiclient
 */

/** Waterfall byte (uint8 0..255) → dBm, per KiwiSDR: dBm = -(255 - sample) - 13. */
fun wfSampleToDbm(sample: Int): Int = -(255 - sample) - 13

/** Normalize a waterfall byte to 0f..1f over a display window of [minDbm, maxDbm]. */
fun wfSampleToUnit(sample: Int, minDbm: Int = -110, maxDbm: Int = -20): Float {
    val dbm = wfSampleToDbm(sample)
    return ((dbm - minDbm).toFloat() / (maxDbm - minDbm)).coerceIn(0f, 1f)
}

/** Bucket-average resample of a unit array to [target] width (KiwiSDR sends 1024 bins). */
fun resample(src: FloatArray, target: Int): FloatArray {
    if (src.isEmpty() || target <= 0) return FloatArray(target.coerceAtLeast(0))
    if (src.size == target) return src
    val out = FloatArray(target)
    for (i in 0 until target) {
        val lo = (i.toLong() * src.size / target).toInt()
        val hi = (((i + 1).toLong() * src.size / target).toInt()).coerceAtMost(src.size)
        var sum = 0f
        var n = 0
        var j = lo
        while (j < hi) { sum += src[j]; n++; j++ }
        out[i] = if (n > 0) sum / n else src[lo.coerceIn(0, src.size - 1)]
    }
    return out
}

/** Waterfall span in kHz at a given KiwiSDR zoom level (full 0-30 MHz at zoom 0, halving each step). */
fun wfSpanKhz(zoom: Int): Double = 30_000.0 / (1 shl zoom.coerceIn(0, 14))

/** KiwiSDR mode token for a `SET mod=` command. */
fun kiwiMode(mode: Mode): String = when (mode) {
    Mode.LSB -> "lsb"
    Mode.USB -> "usb"
    Mode.AM -> "am"
    Mode.SAM -> "sam"
    Mode.CW -> "cw"
    Mode.NBFM -> "nbfm"
}

/**
 * Passband (low_cut, high_cut) in Hz for a mode at a given total bandwidth.
 * SSB sits to one side of the carrier; AM/SAM/NBFM/CW are symmetric.
 */
fun passband(mode: Mode, bwHz: Int): Pair<Int, Int> = when (mode) {
    Mode.LSB -> -bwHz to -100
    Mode.USB -> 100 to bwHz
    Mode.AM, Mode.SAM, Mode.NBFM -> -bwHz / 2 to bwHz / 2
    Mode.CW -> -bwHz / 2 to bwHz / 2
}

/**
 * Parse the rx-tx.info SDR map (`/map-sdr-points`) — an un-gated directory listing
 * ~1600 KiwiSDRs plus other SDR types. Each receiver block is:
 *   `<h3>Name | Location</h3> <a href="http://host[:port]/"> … <type>`
 * where type is KiwiSDR / WebSDR / OpenWebRX / PhantomSDR. We keep only **KiwiSDR**
 * (the protocol this app speaks). No slot metadata, so availability is verified by
 * actually streaming (the connect loop skips silent receivers).
 */
fun parseDirectory(html: String): List<Station> {
    // split-based (not one giant regex over 1.7 MB — that risks deep-recursion errors)
    val hostRe = Regex("""<a href="http://([^"/]+)/?"""")
    val seen = HashSet<String>()
    val out = ArrayList<Station>()
    val chunks = html.split("<h3>")
    for (i in 1 until chunks.size) {
        val chunk = chunks[i].take(800)              // one receiver block, bounded
        val nameEnd = chunk.indexOf("</h3>")
        if (nameEnd < 0) continue
        if (!chunk.contains("KiwiSDR")) continue     // KiwiSDR only — others use different protocols
        var host = hostRe.find(chunk)?.groupValues?.get(1) ?: continue
        if (!host.contains(':')) host = "$host:8073" // default KiwiSDR port
        if (!seen.add(host)) continue
        val parts = chunk.substring(0, nameEnd).trim().split('|', limit = 2)
        val name = parts[0].trim().ifEmpty { host }
        val loc = if (parts.size > 1) parts[1].trim() else host
        out.add(Station(name.take(48), loc.take(48), host))
    }
    return out
}
