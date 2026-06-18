package com.shortport.radio.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shortport.radio.RadioEngine
import com.shortport.radio.SW_BANDS

@Composable
fun RadioScreen(engine: RadioEngine) {
    val state by engine.state.collectAsState()
    val stations by engine.stations.collectAsState()
    var showModal by remember { mutableStateOf(false) }
    var entry by remember { mutableStateOf<String?>(null) }   // keypad frequency entry buffer
    val lit = state.powered
    val displayFreq = entry ?: "%.2f".format(state.freqKhz)

    fun onKey(k: String) {
        if (!lit) return
        when (k) {
            "DEL" -> entry = entry?.dropLast(1)?.ifEmpty { null }
            "." -> if (entry?.contains('.') != true) entry = (entry ?: "") + "."
            else -> if ((entry ?: "").length < 9) entry = (entry ?: "") + k
        }
    }
    fun commitEntry() { if (!lit) return; entry?.toDoubleOrNull()?.let { engine.tune(it) }; entry = null }
    fun stepBand(up: Boolean) {
        if (!lit) return
        val c = SW_BANDS.map { it.centerKhz }
        val cur = state.freqKhz
        engine.tune(if (up) c.firstOrNull { it > cur + 1 } ?: c.last() else c.lastOrNull { it < cur - 1 } ?: c.first())
        entry = null
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Graphite0, Graphite1, Graphite2, Graphite3)))) {
        Row(Modifier.fillMaxSize().padding(start = 26.dp, end = 26.dp, bottom = 34.dp).padding(top = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {

            // ---- main column ----
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(13.dp)) {
                Row(Modifier.fillMaxWidth().height(160.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Lcd(displayFreq, state.mode, state.signalDb, state.peakLevel, state.bandwidthHz, state.wfZoom,
                        lit, state.buffering, state.savedSlot != null, Modifier.weight(552f).fillMaxHeight())
                    MemoryDeck(
                        state.station, state.freqKhz, state.memories, lit,
                        Modifier.weight(520f).fillMaxHeight(),
                        onRecall = { engine.recallMemory(it) },
                        onSave = { engine.saveMemory(it) },
                        onBrowse = { if (lit) showModal = true },
                    )
                }

                WaterfallView(engine, Modifier.fillMaxWidth().weight(1f).border(1.dp, AmberDim, RoundedCornerShape(8.dp)))

                // ---- bottom bay: modes · keypad · BAND/ENTER · filter ----
                Row(Modifier.fillMaxWidth().height(220.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ModeColumn(state.mode, lit, Modifier.weight(128f).fillMaxHeight()) { if (lit) engine.setMode(it) }
                    KeypadGrid(Modifier.weight(368f).fillMaxHeight(), ::onKey)
                    Column(Modifier.weight(120f).fillMaxHeight()) {
                        BndGroup(Modifier.fillMaxWidth().weight(120f), onUp = { stepBand(true) }, onDown = { stepBand(false) })
                        Spacer(Modifier.height(16.dp))
                        EnterKey(Modifier.fillMaxWidth().weight(84f)) { commitEntry() }
                    }
                    FilterCluster(
                        state.bandwidthHz, state.nb, state.nr, state.notch, lit,
                        Modifier.weight(392f).fillMaxHeight(),
                        onBw = { if (lit) engine.setBandwidth(it) },
                        onNb = { if (lit) engine.setNb(it) },
                        onNr = { if (lit) engine.setNr(it) },
                        onNotch = { if (lit) engine.setNotch(it) },
                    )
                }
            }

            // ---- right rail ----
            Column(Modifier.width(80.dp).fillMaxHeight()) {
                VolumeWheel(engine, state.volume, lit, Modifier.fillMaxWidth().height(116.dp))
                Spacer(Modifier.height(13.dp))
                TuneKnob(engine, lit, Modifier.fillMaxWidth().height(232.dp))
                Spacer(Modifier.weight(1f))
                PowerButton(lit, Modifier.fillMaxWidth().height(58.dp)) { engine.setPower(!state.powered) }
            }
        }

        // ---- chassis hardware ----
        Screw(Modifier.align(Alignment.TopStart).padding(start = 8.dp, top = 14.dp))
        Screw(Modifier.align(Alignment.TopEnd).padding(end = 8.dp, top = 14.dp))
        Screw(Modifier.align(Alignment.BottomStart).padding(start = 8.dp, bottom = 8.dp))
        Screw(Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp))

        if (showModal) {
            ReceiverModal(
                stations = stations, current = state.station,
                onSelect = { engine.connect(it); showModal = false },
                onClose = { showModal = false },
            )
        }
    }
}

@Composable
private fun Screw(modifier: Modifier) {
    Canvas(modifier.size(16.dp)) {
        drawCircle(Color(0xFF3A3D41), size.minDimension / 2f, center)
        drawLine(Color(0xFF0B0C0D), Offset(center.x - 5f, center.y - 3f), Offset(center.x + 5f, center.y + 3f), strokeWidth = 1.6f)
    }
}
