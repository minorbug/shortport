package com.shortport.radio.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Retro-modern palette: warm tube-set browns + amber dial glow, VFD teal accent.
val Charcoal = Color(0xFF14100C)
val Panel = Color(0xFF211A13)
val PanelHi = Color(0xFF2E2419)
val Amber = Color(0xFFFFB24D)
val AmberGlow = Color(0xFFFFC978)
val AmberDim = Color(0xFF8A5E2A)
val Teal = Color(0xFF4FD8C4)
val Cream = Color(0xFFEAD9BE)

// Braun/80s-Sony skeuomorphic chassis palette (dark graphite + amber + warm red)
val Graphite0 = Color(0xFF2E3033)
val Graphite1 = Color(0xFF26282B)
val Graphite2 = Color(0xFF1B1D1F)
val Graphite3 = Color(0xFF131416)
val KeyTop = Color(0xFF34373B)
val KeyBot = Color(0xFF202225)
val KeyEdge = Color(0xFF0C0D0E)
val Ink = Color(0xFFCDD0CF)
val InkDim = Color(0xFF80857F)
val LampRed = Color(0xFFFF3B2F)
val LampRedHi = Color(0xFFFF6F62)
val LampRedLo = Color(0xFFA8201A)
val LedGreen = Color(0xFF34D058)
val Ivory1 = Color(0xFFF5F0E3)
val Ivory2 = Color(0xFFDDD6C4)
val Ivory3 = Color(0xFFA39D8B)
val VfdBg = Color(0xFF0A0C10)
val WellBg = Color(0xFF08090B)

private val ShortportColors = darkColorScheme(
    primary = Amber,
    onPrimary = Charcoal,
    secondary = Teal,
    background = Charcoal,
    onBackground = Cream,
    surface = Panel,
    onSurface = Cream,
    surfaceVariant = PanelHi,
)

@Composable
fun ShortportTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = ShortportColors, content = content)
