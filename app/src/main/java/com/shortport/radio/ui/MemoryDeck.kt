package com.shortport.radio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shortport.radio.MemorySlot
import com.shortport.radio.Station
import kotlin.math.abs

// ICF-2010 styling: warm beige key caps on a dark body, dark numerals, orange
// "MEM" legends, olive sub-LCD readout, amber active key. Beige pops against the
// dark chassis and the charcoal bottom keypad.
private val DeckBg = listOf(Color(0xFF1D1F21), Color(0xFF101113))
private val KeyFill = listOf(Color(0xFFFDF2F2), Color(0xFF918383))
private val KeyBorder = Color(0xFF2E2A22)
private val ActiveFace = listOf(Color(0xFFFFD98A), Amber, Color(0xFFDF7C12))
private val LabelBar = listOf(Color(0xFF1C1C1C), Color(0xFF141414))
private val LabelBorder = Color(0xFF262626)
private val LabelText = Color(0xFFFFAE00)
private val NumColor = Color(0xFF484747)
private val MemColor = Color(0xFFA86B00)

/**
 * Sony ICF-style memory deck: a station readout over a 5×2 bank of preset keys.
 * Tap an occupied key to recall its tuning; press-and-hold any key to write the
 * current tuning into it (the LCD flashes "SET").
 */
@Composable
fun MemoryDeck(
    station: Station,
    freqKhz: Double,
    memories: List<MemorySlot?>,
    powered: Boolean,
    modifier: Modifier,
    onRecall: (Int) -> Unit,
    onSave: (Int) -> Unit,
    onBrowse: () -> Unit,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.verticalGradient(DeckBg))
            .border(1.dp, KeyEdge, RoundedCornerShape(8.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // server label: receiver name (left) + location (right), amber on a dark bar.
        // Tap anywhere on the bar to open the full picker.
        Row(
            Modifier.fillMaxWidth().height(40.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Brush.verticalGradient(LabelBar))
                .border(1.dp, LabelBorder, RoundedCornerShape(4.dp))
                .clickable { onBrowse() }
                .padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (powered) station.name else "—",
                color = LabelText, fontFamily = FontFamily.Monospace, fontSize = 15.sp,
                fontWeight = FontWeight.W700, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (powered && station.location.isNotBlank()) {
                Spacer(Modifier.width(10.dp))
                Text(
                    station.location,
                    color = LabelText, fontFamily = FontFamily.Monospace, fontSize = 15.sp,
                    fontWeight = FontWeight.W500, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // 5×2 preset bank
        Column(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            repeat(2) { row ->
                Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    repeat(5) { col ->
                        val i = row * 5 + col
                        val slot = memories.getOrNull(i)
                        MemKey(
                            index = i,
                            occupied = slot != null,
                            active = powered && isActive(slot, station, freqKhz),
                            powered = powered,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                            onRecall = onRecall, onSave = onSave,
                        )
                    }
                }
            }
        }
    }
}

private fun isActive(slot: MemorySlot?, station: Station, freqKhz: Double): Boolean =
    slot != null && slot.host == station.host && abs(slot.freqKhz - freqKhz) < 0.05

@Composable
private fun MemKey(
    index: Int,
    occupied: Boolean,
    active: Boolean,
    powered: Boolean,
    modifier: Modifier,
    onRecall: (Int) -> Unit,
    onSave: (Int) -> Unit,
) {
    val numColor = when {
        active -> Color(0xFF231400)
        powered && occupied -> NumColor
        else -> NumColor.copy(alpha = 0.4f)
    }
    val legendColor = when {
        active -> Color(0xFF5A3300)
        powered && occupied -> MemColor
        else -> MemColor.copy(alpha = 0.4f)
    }
    // tight metrics so the centered numeral and bottom legend can't collide on short keys
    val tight = TextStyle(platformStyle = PlatformTextStyle(includeFontPadding = false))
    Box(
        modifier
            .clip(RoundedCornerShape(7.dp))   // matches the bottom keypad keys
            .background(Brush.verticalGradient(if (active) ActiveFace else KeyFill))
            .border(2.dp, if (active) Amber else KeyBorder, RoundedCornerShape(7.dp))
            .pointerInput(occupied, powered) {
                detectTapGestures(
                    onTap = { if (powered && occupied) onRecall(index) },
                    onLongPress = { if (powered) onSave(index) },
                )
            },
    ) {
        Text(
            "${index + 1}", color = numColor, fontWeight = FontWeight.W800, fontSize = 22.sp, style = tight,
            modifier = Modifier.align(Alignment.Center).offset(y = (-3).dp),
        )
        Text(
            "MEM", color = legendColor, fontWeight = FontWeight.Bold, fontSize = 9.sp, letterSpacing = 1.sp,
            style = tight, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp),
        )
    }
}
