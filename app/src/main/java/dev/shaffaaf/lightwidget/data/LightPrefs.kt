package dev.shaffaaf.lightwidget.data

import android.content.Context
import android.content.SharedPreferences
import dev.shaffaaf.lightwidget.net.YeelightProtocol.BulbProps
import dev.shaffaaf.lightwidget.util.StateMath

/**
 * SharedPreferences-backed global state. Widgets, the control screen and the
 * sync worker all read and write this single source of truth.
 */
object LightPrefs {

    const val DEFAULT_HOST = "192.168.31.109"
    const val DEFAULT_PORT = 55443

    private const val FILE = "light_widget"
    private const val KEY_HOST = "host"
    private const val KEY_PORT = "port"
    private const val KEY_POWER = "power"
    private const val KEY_BRIGHT = "bright"
    private const val KEY_TEMP = "temp"
    private const val KEY_LAST_ERROR = "last_error"
    private const val KEY_LAST_SYNC = "last_sync"
    private const val KEY_CONFIGURED = "configured"

    data class State(
        val configured: Boolean,
        val host: String,
        val port: Int,
        val power: String,
        val bright: Int,
        val temp: Int,
        val lastError: String,
        val lastSync: Long
    )

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun read(context: Context): State {
        val p = prefs(context)
        val host = p.getString(KEY_HOST, DEFAULT_HOST)?.trim().takeUnless { it.isNullOrEmpty() } ?: DEFAULT_HOST
        val port = p.getInt(KEY_PORT, DEFAULT_PORT).takeIf { StateMath.isValidPort(it) } ?: DEFAULT_PORT
        val power = p.getString(KEY_POWER, StateMath.POWER_UNKNOWN)
            ?.takeIf { it == StateMath.POWER_ON || it == StateMath.POWER_OFF }
            ?: StateMath.POWER_UNKNOWN
        return State(
            configured = p.getBoolean(KEY_CONFIGURED, false),
            host = host,
            port = port,
            power = power,
            bright = StateMath.clampBrightness(p.getInt(KEY_BRIGHT, StateMath.DEFAULT_BRIGHT)),
            temp = StateMath.roundTemp(p.getInt(KEY_TEMP, StateMath.DEFAULT_TEMP)),
            lastError = p.getString(KEY_LAST_ERROR, "").orEmpty(),
            lastSync = p.getLong(KEY_LAST_SYNC, 0L)
        )
    }

    /**
     * Explicit user Save. Also flips the persisted [KEY_CONFIGURED] gate so
     * that no sync entry point can open a socket before the user has chosen
     * an address (the 192.168.31.109 default is only a field prefill).
     */
    fun setConnection(context: Context, host: String, port: Int) {
        prefs(context).edit()
            .putString(KEY_HOST, host.trim())
            .putInt(KEY_PORT, port)
            .putBoolean(KEY_CONFIGURED, true)
            .apply()
    }

    fun setPower(context: Context, power: String) {
        prefs(context).edit().putString(KEY_POWER, power).apply()
    }

    /** Optimistic scene change: set_scene "ct" also switches the bulb on. */
    fun setSceneValues(context: Context, bright: Int, temp: Int) {
        prefs(context).edit()
            .putInt(KEY_BRIGHT, StateMath.clampBrightness(bright))
            .putInt(KEY_TEMP, StateMath.roundTemp(temp))
            .putString(KEY_POWER, StateMath.POWER_ON)
            .apply()
    }

    fun applyProps(context: Context, props: BulbProps) {
        prefs(context).edit()
            .putString(KEY_POWER, props.power)
            .putInt(KEY_BRIGHT, StateMath.clampBrightness(props.bright))
            .putInt(KEY_TEMP, StateMath.roundTemp(props.ct))
            .putString(KEY_LAST_ERROR, "")
            .putLong(KEY_LAST_SYNC, System.currentTimeMillis())
            .apply()
    }

    fun setError(context: Context, message: String) {
        prefs(context).edit().putString(KEY_LAST_ERROR, message.take(120)).apply()
    }

    fun clearError(context: Context) {
        prefs(context).edit().putString(KEY_LAST_ERROR, "").apply()
    }
}
