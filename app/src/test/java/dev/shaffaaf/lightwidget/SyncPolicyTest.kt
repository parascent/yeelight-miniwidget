package dev.shaffaaf.lightwidget

import dev.shaffaaf.lightwidget.util.SyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPolicyTest {

    @Test
    fun networkGateBlocksUntilExplicitSave() {
        assertFalse(SyncPolicy.shouldContactBulb(configured = false))
        assertTrue(SyncPolicy.shouldContactBulb(configured = true))
    }

    @Test
    fun brightnessNoOpWhenClampedValueIsUnchanged() {
        assertNull(SyncPolicy.brightnessToSend(current = 100, requested = 140))
        assertNull(SyncPolicy.brightnessToSend(current = 100, requested = 100))
        assertNull(SyncPolicy.brightnessToSend(current = 1, requested = -5))
    }

    @Test
    fun brightnessSendsClampedChange() {
        assertEquals(70, SyncPolicy.brightnessToSend(current = 60, requested = 70)!!)
        assertEquals(100, SyncPolicy.brightnessToSend(current = 95, requested = 110)!!)
        assertEquals(1, SyncPolicy.brightnessToSend(current = 5, requested = 0)!!)
    }

    @Test
    fun temperatureNoOpWhenRoundedValueIsUnchanged() {
        assertNull(SyncPolicy.temperatureToSend(current = 3200, requested = 3249))
        assertNull(SyncPolicy.temperatureToSend(current = 6500, requested = 7000))
        assertNull(SyncPolicy.temperatureToSend(current = 1700, requested = 1600))
        assertNull(SyncPolicy.temperatureToSend(current = 3200, requested = 3200))
    }

    @Test
    fun temperatureSendsRoundedChange() {
        assertEquals(3300, SyncPolicy.temperatureToSend(current = 3200, requested = 3250)!!)
        assertEquals(3700, SyncPolicy.temperatureToSend(current = 3200, requested = 3700)!!)
        assertEquals(6500, SyncPolicy.temperatureToSend(current = 6400, requested = 6600)!!)
    }
}
