package com.shortport.radio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shortport.radio.Mode
import com.shortport.radio.SW_BANDS
import com.shortport.radio.Station
import com.shortport.radio.kiwi.wfSpanKhz
import kotlin.math.roundToInt

// olive LCD palette
private val LcdHi = Color(0xFFB1B69B)
private val LcdLo = Color(0xFF9BA081)
private val LcdBezel = Color(0xFF2B2F22)
private val Seg = Color(0xFF2F331C)
private val SigGhost = Color(0xFF83886D)
private val PeakGhost = Color(0xFF7E8367)

/**
 * Olive LCD laid out to the designer spec (528×136 design space, scaled to fit):
 * status line · big frequency · BW/SPAN sub-line · 4-bar SIG meter (top-right) ·
 * full-width PEAK segment bar along the bottom. Blank when powered off.
 */
@Composable
fun Lcd(
    displayFreq: String, mode: Mode, signalDb: Int, peakLevel: Float,
    bandwidthHz: Int, wfZoom: Int, powered: Boolean, buffering: Boolean, saved: Boolean,
    modifier: Modifier,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(LcdHi, LcdLo)))
            .border(7.dp, LcdBezel, RoundedCornerShape(8.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
    ) {
        if (powered) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val sx = maxWidth.value / 528f
                val sy = maxHeight.value / 136f
                val tight = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
                fun at(x: Int, y: Int) = Modifier.offset((x * sx).dp, (y * sy).dp)
                fun meter(x: Int, y: Int, w: Int, h: Int) =
                    Modifier.offset((x * sx).dp, (y * sy).dp).size((w * sx).dp, (h * sy).dp)

                val statusWord = if (buffering) "CONNECT" else if (saved) "SET" else "ON AIR"
                val sub = "BW %.1fk · SPAN %.0f kHz".format(bandwidthHz / 1000.0, wfSpanKhz(wfZoom))

                // text anchored top-left, natural height, tight metrics → nothing clips
                Text("${modeLabel(mode)}   ${nearestBand(displayFreq)}   $statusWord",
                    color = Seg, fontFamily = MatrixFont, fontSize = (15 * sy).sp, maxLines = 1, style = tight,
                    modifier = at(0, 4))
                Row(at(0, 20), verticalAlignment = Alignment.Bottom) {
                    Text(displayFreq, color = Seg, fontFamily = MatrixFont, fontSize = (64 * sy).sp, maxLines = 1, style = tight)
                    Text(" KHZ", color = Seg, fontFamily = MatrixFont, fontSize = (26 * sy).sp, style = tight,
                        modifier = Modifier.padding(bottom = (6 * sy).dp))
                }
                Text(sub, color = Seg, fontFamily = MatrixFont, fontSize = (16 * sy).sp, maxLines = 1, style = tight,
                    modifier = at(0, 90))
                Box(meter(496, 0, 32, 16)) {
                    SigBars(((signalDb + 120f) / 100f).coerceIn(0f, 1f), bars = 4, gap = 2, sx = sx)
                }
                Box(meter(0, 118, 528, 14)) {
                    PeakBar(peakLevel, segs = 19, gap = 2, sx = sx)
                }
            }
        }
    }
}

/** Ascending SSB signal staircase; bars fill (dark) up to the level, ghost ramp behind. */
@Composable
private fun SigBars(level: Float, bars: Int, gap: Int, sx: Float) {
    val lit = (level * bars).roundToInt()
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy((gap * sx).dp)) {
        repeat(bars) { i ->
            val frac = 0.25f + i * (0.75f / (bars - 1).coerceAtLeast(1))
            Box(Modifier.weight(1f).fillMaxHeight(frac)
                .background(if (i < lit) Seg else SigGhost, RoundedCornerShape(1.dp)))
        }
    }
}

/** Full-width segment peak meter driven by the live audio peak level. */
@Composable
private fun PeakBar(level: Float, segs: Int, gap: Int, sx: Float) {
    val lit = (level.coerceIn(0f, 1f) * segs).roundToInt()
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy((gap * sx).dp)) {
        repeat(segs) { i ->
            Box(Modifier.weight(1f).fillMaxHeight()
                .background(if (i < lit) Seg else PeakGhost, RoundedCornerShape(1.dp)))
        }
    }
}

/** Receiver selector — sized to match the LCD height; opens the full picker. */
@Composable
fun ReceiverChip(station: Station, modifier: Modifier, onOpen: () -> Unit) {
    Row(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(listOf(KeyTop, KeyBot)))
            .border(1.dp, KeyEdge, RoundedCornerShape(6.dp))
            .clickable { onOpen() }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.size(16.dp)) {
            val r = size.minDimension / 2f
            drawCircle(Amber, r, center, style = Stroke(width = 2f))
            drawLine(Amber, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), strokeWidth = 2f)
        }
        Spacer(Modifier.width(10.dp))
        Text(station.name, color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
        Spacer(Modifier.weight(1f))
        Text("▸", color = Amber, fontSize = 15.sp)
    }
}

private fun nearestBand(freqText: String): String {
    val f = freqText.toDoubleOrNull() ?: return "--"
    return SW_BANDS.minByOrNull { kotlin.math.abs(it.centerKhz - f) }?.label?.uppercase() ?: "HF"
}
