package dev.shaffaaf.lightwidget.util

import android.content.Context
import dev.shaffaaf.lightwidget.R
import dev.shaffaaf.lightwidget.data.LightPrefs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One status line shared by the widget and the control screen. */
object StatusText {

    fun forState(context: Context, state: LightPrefs.State): String = when {
        !state.configured -> context.getString(R.string.status_not_configured)
        state.lastError.isNotEmpty() -> state.lastError
        state.power == StateMath.POWER_UNKNOWN -> context.getString(R.string.status_unknown)
        state.lastSync > 0 -> context.getString(
            R.string.status_synced_at,
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(state.lastSync))
        )
        else -> context.getString(R.string.status_not_synced)
    }
}
