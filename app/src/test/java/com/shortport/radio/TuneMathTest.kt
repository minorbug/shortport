package com.shortport.radio

import com.shortport.radio.ui.angleDelta
import org.junit.Assert.assertEquals
import org.junit.Test

class TuneMathTest {
    @Test fun smallStep() = assertEquals(5f, angleDelta(10f, 15f), 1e-4f)
    @Test fun wrapForward() = assertEquals(20f, angleDelta(170f, -170f), 1e-4f)   // crossed +180
    @Test fun wrapBackward() = assertEquals(-20f, angleDelta(-170f, 170f), 1e-4f) // crossed -180
    @Test fun noJumpOnHalfTurn() {
        // a near-half-turn resolves to the short way, never a 360 spike
        assertEquals(true, kotlin.math.abs(angleDelta(0f, 179f)) <= 180f)
    }
}
