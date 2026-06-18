package com.shortport.radio.ui

/**
 * Shortest signed angular difference (degrees) between two pointer angles,
 * handling the ±180° wraparound. Used by the rotary tuning knob to turn a
 * drag into a frequency delta.
 */
fun angleDelta(prev: Float, curr: Float): Float {
    var d = curr - prev
    if (d > 180f) d -= 360f
    if (d < -180f) d += 360f
    return d
}
