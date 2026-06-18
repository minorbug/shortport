package com.shortport.radio.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shortport.radio.FFT_BINS
import com.shortport.radio.RadioEngine
import com.shortport.radio.kiwi.passband
import com.shortport.radio.kiwi.wfSpanKhz
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

private const val EDGE_GRAB_PX = 48f

@Composable
fun WaterfallView(engine: RadioEngine, modifier: Modifier) {
    val state by engine.state.collectAsState()
    val w = FFT_BINS
    val h = 256
    val bmp = remember { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
    val pixels = remember { IntArray(w * h) }
    var version by remember { mutableIntStateOf(0) }
    var canvasW by remember { mutableFloatStateOf(1f) }
    var panPx by remember { mutableFloatStateOf(0f) }
    var zoomLive by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(Unit) {
        engine.waterfall.collect { frame ->
            System.arraycopy(pixels, 0, pixels, w, w * (h - 1))
            for (x in 0 until w) pixels[x] = turbo(frame[if (x < frame.size) x else frame.size - 1])
            bmp.setPixels(pixels, 0, w, 0, 0, w, h)
            version++
        }
    }

    // wipe the previous receiver's history when the station changes (switching servers)
    LaunchedEffect(state.station.host) {
        java.util.Arrays.fill(pixels, 0xFF06040A.toInt())
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
        version++
    }

    fun bakePan(px: Float) {
        val cols = (px * w / canvasW).roundToInt()
        if (cols == 0) return
        val bg = 0xFF06040A.toInt()
        for (row in 0 until h) {
            val base = row * w
            if (cols > 0) for (x in w - 1 downTo 0) pixels[base + x] = if (x - cols >= 0) pixels[base + x - cols] else bg
            else { val s = -cols; for (x in 0 until w) pixels[base + x] = if (x + s < w) pixels[base + x + s] else bg }
        }
        bmp.setPixels(pixels, 0, w, 0, 0, w, h)
    }

    fun edgesPx(): Pair<Float, Float> {
        val s = engine.state.value
        val khzPerPx = wfSpanKhz(s.wfZoom) / canvasW
        val cx = canvasW / 2f
        val (lo, hi) = passband(s.mode, s.bandwidthHz)
        return (cx + (lo / 1000.0) / khzPerPx).toFloat() to (cx + (hi / 1000.0) / khzPerPx).toFloat()
    }

    Box(
        modifier
            .background(WellBg, RoundedCornerShape(8.dp))
            .onSizeChanged { canvasW = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val first = awaitFirstDown()
                    val (leftPx, rightPx) = edgesPx()
                    val grab = when {
                        abs(first.position.x - leftPx) < EDGE_GRAB_PX -> -1
                        abs(first.position.x - rightPx) < EDGE_GRAB_PX -> 1
                        else -> 0
                    }
                    val startFreq = engine.state.value.freqKhz
                    val startZoom = engine.state.value.wfZoom
                    var pinchPrev = 0f
                    var panned = false
                    var anyDown: Boolean
                    do {
                        val ev = awaitPointerEvent()
                        val pressed = ev.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            val d = (pressed[0].position - pressed[1].position).getDistance()
                            if (pinchPrev > 0f && d > 0f) zoomLive = (zoomLive * d / pinchPrev).coerceIn(0.25f, 4f)
                            pinchPrev = d
                            pressed.forEach { it.consume() }
                        } else if (pressed.size == 1) {
                            pinchPrev = 0f
                            val dx = pressed[0].positionChange().x
                            if (dx != 0f) {
                                if (grab == 0) {
                                    panned = true
                                    panPx += dx
                                    val khzPerPx = (wfSpanKhz(startZoom) / zoomLive) / canvasW
                                    engine.previewFreq(startFreq - panPx * khzPerPx)
                                } else {
                                    val khzPerPx = wfSpanKhz(engine.state.value.wfZoom) / canvasW
                                    val deltaHz = (dx * khzPerPx * 1000.0).toInt()
                                    val cur = engine.state.value.bandwidthHz
                                    engine.setBandwidth(if (grab == 1) cur + 2 * deltaHz else cur - 2 * deltaHz)
                                }
                                pressed[0].consume()
                            }
                        }
                        anyDown = ev.changes.any { it.pressed }
                    } while (anyDown)

                    if (zoomLive != 1f) {
                        engine.setZoom((startZoom + log2(zoomLive.toDouble())).roundToInt())
                        zoomLive = 1f
                    }
                    if (panned) {
                        bakePan(panPx)
                        panPx = 0f
                        engine.tune(engine.state.value.freqKhz)
                    }
                }
            }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            version
            if (!state.powered) {
                drawRect(Color(0xFF0A0B0D))   // disconnected: dark, no signal
                return@Canvas
            }
            if (!state.wfAvailable) {
                drawRect(Color(0xFF0C0D11))   // receiver has no waterfall: dim, no spectrum
                return@Canvas
            }
            val scaledW = size.width * zoomLive
            val dstX = ((size.width - scaledW) / 2f + panPx).roundToInt()
            drawImage(
                image = bmp.asImageBitmap(),
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(w, h),
                dstOffset = IntOffset(dstX, 0),
                dstSize = IntSize(scaledW.roundToInt(), size.height.toInt()),
                filterQuality = FilterQuality.Low,
            )
            val cx = size.width / 2f
            val khzPerPx = ((wfSpanKhz(state.wfZoom) / zoomLive) / size.width).toFloat()
            val (lo, hi) = passband(state.mode, state.bandwidthHz)
            val leftPx = cx + (lo / 1000f) / khzPerPx
            val rightPx = cx + (hi / 1000f) / khzPerPx
            drawRect(Amber.copy(alpha = 0.13f), Offset(leftPx, 0f), Size(rightPx - leftPx, size.height))
            for (x in listOf(leftPx, rightPx)) {
                drawLine(Amber, Offset(x, 0f), Offset(x, size.height), strokeWidth = 3f)
                drawRect(Amber, Offset(x - 7f, 0f), Size(14f, 18f))
                drawRect(Amber, Offset(x - 7f, size.height - 18f), Size(14f, 18f))
            }
            drawLine(AmberGlow, Offset(cx, 0f), Offset(cx, size.height), strokeWidth = 2f)
        }
        if (state.powered && state.wfAvailable) {
            Text(
                "BW ${"%.1f".format(state.bandwidthHz / 1000f)}k   ·   span ${"%.0f".format(wfSpanKhz(state.wfZoom) / zoomLive)} kHz",
                color = Amber, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
                modifier = Modifier.padding(8.dp),
            )
        }
        if (state.powered && !state.wfAvailable) {
            Column(Modifier.matchParentSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                Text("WATERFALL UNAVAILABLE", color = AmberDim, fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp, letterSpacing = 3.sp)
                Text("this receiver streams audio only", color = Color(0xFF55585A),
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            }
        }
    }
}

/** Warm thermal colormap: intensity 0f..1f → ARGB int. */
private val STOPS = arrayOf(
    floatArrayOf(0.00f, 8f, 6f, 18f), floatArrayOf(0.20f, 20f, 30f, 90f),
    floatArrayOf(0.40f, 20f, 110f, 150f), floatArrayOf(0.55f, 30f, 170f, 90f),
    floatArrayOf(0.70f, 220f, 200f, 40f), floatArrayOf(0.85f, 240f, 110f, 30f),
    floatArrayOf(1.00f, 255f, 245f, 210f),
)

fun turbo(xRaw: Float): Int {
    val x = xRaw.coerceIn(0f, 1f)
    var i = 0
    while (i < STOPS.size - 1 && x > STOPS[i + 1][0]) i++
    val a = STOPS[i]; val b = STOPS[i + 1]
    val t = ((x - a[0]) / (b[0] - a[0])).coerceIn(0f, 1f)
    val r = (a[1] + (b[1] - a[1]) * t).toInt()
    val g = (a[2] + (b[2] - a[2]) * t).toInt()
    val bl = (a[3] + (b[3] - a[3]) * t).toInt()
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
}
