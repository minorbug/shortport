package com.shortport.radio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shortport.radio.Mode
import com.shortport.radio.RadioEngine
import kotlin.math.pow

private val LampLit = listOf(Color(0xFFFFD98A), Amber, Color(0xFFDF7C12))
private val KeyFace = listOf(KeyTop, KeyBot)
private val DarkFace = listOf(Color(0xFF2A2C2F), Color(0xFF191B1D))

/** 4 vertical lit-lamp mode buttons (AM/LSB/USB/FM). */
@Composable
fun ModeColumn(current: Mode, powered: Boolean, modifier: Modifier, onSelect: (Mode) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        PANEL_MODES.forEach { (label, mode) ->
            val lit = powered && mode == current
            Box(
                Modifier.fillMaxWidth().weight(1f)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.verticalGradient(if (lit) LampLit else DarkFace))
                    .border(1.dp, KeyEdge, RoundedCornerShape(5.dp))
                    .clickable { onSelect(mode) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (lit) Color(0xFF3A1E00) else Color(0xFF6B6F6C),
                    fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
            }
        }
    }
}

/** 3×4 numeric keypad: 1-9, '.', 0, '⌫'. onKey emits "0".."9", "." or "DEL". */
@Composable
fun KeypadGrid(modifier: Modifier, onKey: (String) -> Unit) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(".", "0", "DEL"))
    Column(modifier, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        rows.forEach { r ->
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                r.forEach { k -> PadKey(k, Modifier.weight(1f).fillMaxHeight()) { onKey(k) } }
            }
        }
    }
}

@Composable
private fun PadKey(label: String, modifier: Modifier, onClick: () -> Unit) {
    val del = label == "DEL"
    Box(
        modifier.clip(RoundedCornerShape(7.dp))
            .background(Brush.verticalGradient(KeyFace))
            .border(1.dp, KeyEdge, RoundedCornerShape(7.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(if (del) "⌫" else label, color = if (del) Amber else Ink,
            fontSize = if (del) 22.sp else 26.sp, fontWeight = FontWeight.SemiBold)   // normal font, not LCD
    }
}

/** Band ▲/▼ pair inside a screenprinted "BND" border. */
@Composable
fun BndGroup(modifier: Modifier, onUp: () -> Unit, onDown: () -> Unit) {
    Box(modifier) {
        Column(
            Modifier.fillMaxSize()
                .border(1.5.dp, Color(0xFF585C59), RoundedCornerShape(9.dp))
                .padding(top = 16.dp, start = 9.dp, end = 9.dp, bottom = 9.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ArrowKey("▲", Modifier.fillMaxWidth().weight(1f), onUp)
            ArrowKey("▼", Modifier.fillMaxWidth().weight(1f), onDown)
        }
        // legend straddling the top border; tight metrics keep its mask off the button below
        Text("BAND", color = Color(0xFF9A9E98), fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold,
            style = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false)),
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-6).dp)
                .background(Graphite2).padding(horizontal = 8.dp))
    }
}

@Composable
private fun ArrowKey(glyph: String, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(KeyFace))
            .border(1.dp, KeyEdge, RoundedCornerShape(6.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, color = Amber, fontSize = 20.sp) }
}

@Composable
fun EnterKey(modifier: Modifier, onEnter: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFF3A3D22), Color(0xFF23260F))))
            .border(1.dp, KeyEdge, RoundedCornerShape(8.dp))
            .clickable { onEnter() },
        contentAlignment = Alignment.Center,
    ) { Text("ENTER", color = Amber, fontSize = 18.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp) }
}

/** Big knurled vertical tuning knob. Drag up = tune higher (spectrum scrolls left). */
@Composable
fun TuneKnob(engine: RadioEngine, powered: Boolean, modifier: Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.clip(RoundedCornerShape(9.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF36393D), Color(0xFF141517))))
            .border(1.dp, KeyEdge, RoundedCornerShape(9.dp))
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dy ->
                    change.consume()
                    val st = engine.state.value
                    if (!st.powered) return@detectVerticalDragGestures   // inert in standby
                    phase += dy
                    // sensitivity tracks the visible span: each zoom step halves kHz/px,
                    // so the knob scrolls the band at a constant visual speed (slow when zoomed in)
                    val khzPerPx = 0.25 * 2.0.pow(9 - st.wfZoom)
                    engine.tune(st.freqKhz - dy * khzPerPx)   // up → higher freq
                }
            },
    ) {
        Roller(phase, centerDetent = true, level = 0.5f, powered = powered, Modifier.fillMaxSize().padding(7.dp))
        Text("TUNE", color = InkDim, fontSize = 10.sp, letterSpacing = 2.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp))
    }
}

/** Vertical ribbed volume thumbwheel. Drag up = louder. */
@Composable
fun VolumeWheel(engine: RadioEngine, volume: Float, powered: Boolean, modifier: Modifier) {
    var phase by remember { mutableFloatStateOf(0f) }
    Box(
        modifier.clip(RoundedCornerShape(9.dp))
            .background(Brush.horizontalGradient(listOf(Color(0xFF36393D), Color(0xFF141517))))
            .border(1.dp, KeyEdge, RoundedCornerShape(9.dp))
            .pointerInput(Unit) {
                detectVerticalDragGestures { change, dy ->
                    change.consume()
                    if (!engine.state.value.powered) return@detectVerticalDragGestures   // inert in standby
                    phase += dy
                    engine.setVolume((engine.state.value.volume - dy / size.height).coerceIn(0f, 1f))
                }
            },
    ) {
        Roller(phase, centerDetent = false, level = volume, powered = powered, Modifier.fillMaxSize().padding(7.dp))
        Text("VOL", color = InkDim, fontSize = 9.sp, letterSpacing = 2.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp))
    }
}

/** Shared cylinder roller: vertical shading + horizontal ribs rolling with phase + an amber notch. */
@Composable
private fun Roller(phase: Float, centerDetent: Boolean, level: Float, powered: Boolean, modifier: Modifier) {
    Canvas(modifier) {
        drawRoundRect(
            Brush.verticalGradient(listOf(Color(0xFF0A0B0C), Color(0xFF565A60), Color(0xFF0A0B0C))),
            cornerRadius = CornerRadius(5f, 5f),
        )
        val spacing = 10f
        var y = phase % spacing
        if (y < 0) y += spacing
        while (y < size.height) {
            drawLine(Color(0x66000000), Offset(0f, y), Offset(size.width, y), strokeWidth = 2f)
            drawLine(Color(0x18FFFFFF), Offset(0f, y + 2f), Offset(size.width, y + 2f), strokeWidth = 1f)
            y += spacing
        }
        if (powered) {
            val ny = if (centerDetent) size.height / 2f else size.height * (1f - level)
            drawLine(Amber, Offset(0f, ny), Offset(size.width, ny), strokeWidth = 3f)
        }
    }
}

/** Whole-button power lamp: warm red glow when on, dark when off. */
@Composable
fun PowerButton(powered: Boolean, modifier: Modifier, onToggle: () -> Unit) {
    val bg = if (powered) listOf(LampRedHi, LampRed, LampRedLo) else DarkFace
    Box(
        modifier.clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(bg))
            .border(1.dp, KeyEdge, RoundedCornerShape(8.dp))
            .clickable { onToggle() },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (powered) Color.White else Color(0xFF5A5E5B)
        Canvas(Modifier.size(24.dp)) {
            val sw = 2.6f; val inset = sw + 2f
            drawArc(tint, -62f, 304f, false, topLeft = Offset(inset, inset),
                size = Size(size.width - 2 * inset, size.height - 2 * inset), style = Stroke(width = sw, cap = StrokeCap.Round))
            drawLine(tint, Offset(size.width / 2f, size.height * 0.06f), Offset(size.width / 2f, size.height * 0.46f),
                strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

private val BW_STEPS = listOf(1000, 1800, 2400, 3000, 4000, 6000, 9000, 12000)
private val tightLabel = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))

/** Filter/DSP cluster: bandwidth −/+ stepper over an olive readout, plus NB/NR/NOTCH toggles. */
@Composable
fun FilterCluster(
    bandwidthHz: Int, nb: Boolean, nr: Boolean, notch: Boolean, powered: Boolean, modifier: Modifier,
    onBw: (Int) -> Unit, onNb: (Boolean) -> Unit, onNr: (Boolean) -> Unit, onNotch: (Boolean) -> Unit,
) {
    Box(modifier) {
        Column(
            Modifier.fillMaxSize()
                .border(1.5.dp, Color(0xFF585C59), RoundedCornerShape(9.dp))
                .padding(top = 16.dp, start = 10.dp, end = 10.dp, bottom = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StepKey("−", powered, Modifier.width(74.dp).fillMaxHeight()) {
                    onBw(BW_STEPS.lastOrNull { it < bandwidthHz } ?: BW_STEPS.first())
                }
                BwReadout(bandwidthHz, powered, Modifier.weight(1f).fillMaxHeight())
                StepKey("+", powered, Modifier.width(74.dp).fillMaxHeight()) {
                    onBw(BW_STEPS.firstOrNull { it > bandwidthHz } ?: BW_STEPS.last())
                }
            }
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                ToggleKey("NB", powered && nb, Modifier.weight(1f).fillMaxHeight()) { onNb(!nb) }
                ToggleKey("NR", powered && nr, Modifier.weight(1f).fillMaxHeight()) { onNr(!nr) }
                ToggleKey("NOTCH", powered && notch, Modifier.weight(1f).fillMaxHeight()) { onNotch(!notch) }
            }
        }
        Text(
            "FILTER", color = Color(0xFF9A9E98), fontSize = 11.sp, letterSpacing = 3.sp, fontWeight = FontWeight.Bold,
            style = tightLabel,
            modifier = Modifier.align(Alignment.TopCenter).offset(y = (-6).dp)
                .background(Graphite2).padding(horizontal = 8.dp),
        )
    }
}

@Composable
private fun StepKey(glyph: String, powered: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(7.dp))
            .background(Brush.verticalGradient(KeyFace))
            .border(1.dp, KeyEdge, RoundedCornerShape(7.dp))
            .clickable { if (powered) onClick() },
        contentAlignment = Alignment.Center,
    ) { Text(glyph, color = if (powered) Amber else InkDim, fontSize = 30.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun BwReadout(hz: Int, powered: Boolean, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(listOf(Color(0xFFB1B69B), Color(0xFF9BA081))))
            .border(1.dp, Color(0xFF2B2F22), RoundedCornerShape(6.dp))
            .padding(horizontal = 14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("BANDWIDTH", color = Color(0x802F331C), fontFamily = MatrixFont, fontSize = 10.sp,
            letterSpacing = 2.sp, style = tightLabel)
        Text(if (powered) "%.1f kHz".format(hz / 1000.0) else "—", color = Color(0xFF2F331C),
            fontFamily = MatrixFont, fontSize = 22.sp, style = tightLabel)
    }
}

@Composable
private fun ToggleKey(label: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(6.dp))
            .background(Brush.verticalGradient(if (on) LampLit else DarkFace))
            .border(1.dp, KeyEdge, RoundedCornerShape(6.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (on) Color(0xFF3A1E00) else Color(0xFF6B6F6C),
            fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.sp)
    }
}
