package com.shortport.radio.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import com.shortport.radio.Mode
import com.shortport.radio.R

/** Dot-matrix LCD face used for the frequency readout, indicators and band labels. */
val MatrixFont = FontFamily(Font(R.font.matrix_display))

/** Front-panel mode labels: only AM / LSB / USB / FM are exposed (FM == NBFM). */
val PANEL_MODES = listOf(
    "AM" to Mode.AM,
    "LSB" to Mode.LSB,
    "USB" to Mode.USB,
    "FM" to Mode.NBFM,
)

fun modeLabel(mode: Mode): String = when (mode) {
    Mode.NBFM -> "FM"
    else -> mode.name
}
