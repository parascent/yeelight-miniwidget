package dev.shaffaaf.lightwidget.util

/** Clamping, stepping and validation rules shared by the widget, screen and tests. */
object StateMath {

    const val MIN_BRIGHT = 1
    const val MAX_BRIGHT = 100
    const val BRIGHT_STEP = 10

    const val MIN_TEMP = 1700
    const val MAX_TEMP = 6500
    const val TEMP_STEP = 500
    const val TEMP_ROUND = 100

    const val DEFAULT_BRIGHT = 60
    const val DEFAULT_TEMP = 3200

    const val POWER_UNKNOWN = "unknown"
    const val POWER_ON = "on"
    const val POWER_OFF = "off"

    fun clampBrightness(value: Int): Int = value.coerceIn(MIN_BRIGHT, MAX_BRIGHT)

    fun stepBrightness(current: Int, delta: Int): Int = clampBrightness(current + delta)

    fun clampTemp(value: Int): Int = value.coerceIn(MIN_TEMP, MAX_TEMP)

    /** Rounds to the nearest 100 K (1700 -> 1700, 1750 -> 1800) then clamps. */
    fun roundTemp(value: Int): Int {
        val rounded = ((value + TEMP_ROUND / 2) / TEMP_ROUND) * TEMP_ROUND
        return clampTemp(rounded)
    }

    fun stepTemp(current: Int, delta: Int): Int = roundTemp(clampTemp(current + delta))

    /**
     * Next desired power state. From an unknown state the widget starts the
     * bulb, matching the "default to on" rule after a failed probe.
     */
    fun togglePower(current: String): String = if (current == POWER_ON) POWER_OFF else POWER_ON

    fun isValidHost(raw: String): Boolean {
        val host = raw.trim()
        if (host.isEmpty() || host.length > 253) return false
        if (host.any { it.isWhitespace() }) return false
        return host.matches(Regex("^[A-Za-z0-9]([A-Za-z0-9.-]*[A-Za-z0-9])?$"))
    }

    fun isValidPort(port: Int): Boolean = port in 1..65535

    fun parsePort(raw: String): Int? = raw.trim().toIntOrNull()?.takeIf { isValidPort(it) }

    fun formatTemp(kelvin: Int): String = "$kelvin K"

    fun formatBrightness(percent: Int): String = "$percent%"
}
