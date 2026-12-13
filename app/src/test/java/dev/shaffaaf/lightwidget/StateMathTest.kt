package dev.shaffaaf.lightwidget

import dev.shaffaaf.lightwidget.util.StateMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StateMathTest {

    @Test
    fun brightnessStepsByTenAndClamps() {
        assertEquals(70, StateMath.stepBrightness(60, 10))
        assertEquals(50, StateMath.stepBrightness(60, -10))
        assertEquals(100, StateMath.stepBrightness(95, 10))
        assertEquals(1, StateMath.stepBrightness(5, -10))
        assertEquals(1, StateMath.stepBrightness(1, -10))
        assertEquals(100, StateMath.stepBrightness(100, 10))
    }

    @Test
    fun brightnessClampHandlesSliderValues() {
        assertEquals(1, StateMath.clampBrightness(0))
        assertEquals(100, StateMath.clampBrightness(101))
        assertEquals(42, StateMath.clampBrightness(42))
    }

    @Test
    fun temperatureStepsByFiveHundredAndClamps() {
        assertEquals(3700, StateMath.stepTemp(3200, 500))
        assertEquals(2700, StateMath.stepTemp(3200, -500))
        assertEquals(6500, StateMath.stepTemp(6300, 500))
        assertEquals(1700, StateMath.stepTemp(1900, -500))
        assertEquals(1700, StateMath.stepTemp(1700, -500))
        assertEquals(6500, StateMath.stepTemp(6500, 500))
    }

    @Test
    fun temperatureRoundsToNearestHundred() {
        assertEquals(3200, StateMath.roundTemp(3200))
        assertEquals(3200, StateMath.roundTemp(3249))
        assertEquals(3300, StateMath.roundTemp(3250))
        assertEquals(1800, StateMath.roundTemp(1750))
        assertEquals(1700, StateMath.roundTemp(1699))
        assertEquals(6500, StateMath.roundTemp(6549))
        assertEquals(6500, StateMath.roundTemp(9999))
    }

    @Test
    fun optimisticStepperSequenceStaysInBounds() {
        var bright = StateMath.DEFAULT_BRIGHT
        repeat(3) { bright = StateMath.stepBrightness(bright, 10) }
        assertEquals(90, bright)
        repeat(5) { bright = StateMath.stepBrightness(bright, 10) }
        assertEquals(100, bright)

        var temp = StateMath.DEFAULT_TEMP
        repeat(4) { temp = StateMath.stepTemp(temp, 500) }
        assertEquals(5200, temp)
        temp = StateMath.stepTemp(temp, 500)
        assertEquals(5700, temp)
        temp = StateMath.roundTemp(temp + 25)
        assertEquals(5700, temp)
    }

    @Test
    fun powerToggleFollowsStateAndDefaultsOn() {
        assertEquals("off", StateMath.togglePower("on"))
        assertEquals("on", StateMath.togglePower("off"))
        assertEquals("on", StateMath.togglePower("unknown"))
    }

    @Test
    fun validatesHosts() {
        assertTrue(StateMath.isValidHost("192.168.31.109"))
        assertTrue(StateMath.isValidHost("10.0.2.2"))
        assertTrue(StateMath.isValidHost("bulb.local"))
        assertFalse(StateMath.isValidHost(""))
        assertFalse(StateMath.isValidHost("   "))
        assertFalse(StateMath.isValidHost("bad host"))
        assertFalse(StateMath.isValidHost("-leading.dash"))
        assertFalse(StateMath.isValidHost("trailing-"))
    }

    @Test
    fun validatesPorts() {
        assertEquals(55443, StateMath.parsePort("55443"))
        assertEquals(55443, StateMath.parsePort(" 55443 "))
        assertNull(StateMath.parsePort("0"))
        assertNull(StateMath.parsePort("65536"))
        assertNull(StateMath.parsePort("abc"))
        assertTrue(StateMath.isValidPort(1))
        assertTrue(StateMath.isValidPort(65535))
        assertFalse(StateMath.isValidPort(0))
    }
}
