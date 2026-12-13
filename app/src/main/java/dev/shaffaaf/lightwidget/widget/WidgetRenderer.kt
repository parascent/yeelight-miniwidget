package dev.shaffaaf.lightwidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.RemoteViews
import dev.shaffaaf.lightwidget.MainActivity
import dev.shaffaaf.lightwidget.R
import dev.shaffaaf.lightwidget.data.LightPrefs
import dev.shaffaaf.lightwidget.util.StateMath
import dev.shaffaaf.lightwidget.util.StatusText

/**
 * Builds RemoteViews for every widget instance from the cached SharedPreferences
 * state. The layout mirrors the control screen card: floating rounded card, a
 * full-width power button, labelled slider-style rows and a refresh footer.
 */
object WidgetRenderer {

    private val TEMP_MAX_PROGRESS = (StateMath.MAX_TEMP - StateMath.MIN_TEMP) / StateMath.TEMP_ROUND

    fun renderAll(context: Context) {
        val manager = AppWidgetManager.getInstance(context)
        val component = ComponentName(context, LightWidgetProvider::class.java)
        val ids = manager.getAppWidgetIds(component)
        for (id in ids) {
            manager.updateAppWidget(id, buildViews(context, id))
        }
    }

    fun buildViews(context: Context, appWidgetId: Int): RemoteViews {
        val state = LightPrefs.read(context)
        val views = RemoteViews(context.packageName, R.layout.widget_light)
        val configured = state.configured
        val powerOn = configured && state.power == StateMath.POWER_ON

        val powerLabel = when {
            !configured -> context.getString(R.string.widget_power_unconfigured)
            powerOn -> context.getString(R.string.power_on_button)
            else -> context.getString(R.string.power_off_button)
        }
        views.setTextViewText(R.id.widget_power, powerLabel)
        views.setInt(
            R.id.widget_power,
            "setBackgroundResource",
            if (powerOn) R.drawable.widget_power_on else R.drawable.widget_power_off
        )
        views.setTextColor(
            R.id.widget_power,
            context.getColor(if (powerOn) R.color.on_amber else R.color.text_primary)
        )
        views.setContentDescription(
            R.id.widget_power,
            context.getString(
                when {
                    !configured -> R.string.widget_configure
                    powerOn -> R.string.widget_turn_off
                    else -> R.string.widget_turn_on
                }
            )
        )

        views.setTextViewText(R.id.widget_bright, StateMath.formatBrightness(state.bright))
        views.setProgressBar(R.id.widget_bright_bar, 100, state.bright, false)
        views.setTextViewText(R.id.widget_temp, StateMath.formatTemp(state.temp))
        val tempProgress =
            ((state.temp - StateMath.MIN_TEMP) / StateMath.TEMP_ROUND).coerceIn(0, TEMP_MAX_PROGRESS)
        views.setProgressBar(R.id.widget_temp_bar, TEMP_MAX_PROGRESS, tempProgress, false)

        val status = StatusText.forState(context, state)
        views.setTextViewText(R.id.widget_status, status)
        views.setTextColor(
            R.id.widget_status,
            context.getColor(
                when {
                    !configured -> R.color.amber
                    state.lastError.isNotEmpty() -> R.color.error
                    else -> R.color.text_muted
                }
            )
        )
        views.setContentDescription(R.id.widget_status, status)

        // Dim the controls the sync engine will refuse while unconfigured.
        val controlAlpha = if (configured) 1f else 0.38f
        listOf(
            R.id.widget_bright_minus,
            R.id.widget_bright_plus,
            R.id.widget_temp_minus,
            R.id.widget_temp_plus,
            R.id.widget_refresh
        ).forEach { id -> views.setFloat(id, "setAlpha", controlAlpha) }
        views.setFloat(R.id.widget_bright_bar, "setAlpha", if (configured) 1f else 0.5f)
        views.setFloat(R.id.widget_temp_bar, "setAlpha", if (configured) 1f else 0.5f)

        val openApp = activityIntent(context, appWidgetId)
        views.setOnClickPendingIntent(R.id.widget_card, openApp)
        views.setContentDescription(R.id.widget_card, context.getString(R.string.widget_open_app))
        // Unconfigured: the power button doubles as the path back to the app.
        views.setOnClickPendingIntent(
            R.id.widget_power,
            if (configured) broadcast(context, appWidgetId, LightWidgetProvider.ACTION_POWER_TOGGLE) else openApp
        )
        views.setOnClickPendingIntent(
            R.id.widget_bright_minus,
            broadcast(context, appWidgetId, LightWidgetProvider.ACTION_BRIGHT_DOWN)
        )
        views.setOnClickPendingIntent(
            R.id.widget_bright_plus,
            broadcast(context, appWidgetId, LightWidgetProvider.ACTION_BRIGHT_UP)
        )
        views.setOnClickPendingIntent(
            R.id.widget_temp_minus,
            broadcast(context, appWidgetId, LightWidgetProvider.ACTION_TEMP_DOWN)
        )
        views.setOnClickPendingIntent(
            R.id.widget_temp_plus,
            broadcast(context, appWidgetId, LightWidgetProvider.ACTION_TEMP_UP)
        )
        views.setOnClickPendingIntent(
            R.id.widget_refresh,
            broadcast(context, appWidgetId, LightWidgetProvider.ACTION_REFRESH)
        )
        return views
    }

    private fun activityIntent(context: Context, appWidgetId: Int): PendingIntent =
        PendingIntent.getActivity(
            context,
            appWidgetId * 100 + 99,
            Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun broadcast(context: Context, appWidgetId: Int, action: String): PendingIntent {
        val intent = Intent(context, LightWidgetProvider::class.java).apply {
            this.action = action
            data = Uri.parse("lightwidget://widget/$appWidgetId/$action")
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
        val requestCode = appWidgetId * 10 + actionIndex(action)
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun actionIndex(action: String): Int = when (action) {
        LightWidgetProvider.ACTION_POWER_TOGGLE -> 1
        LightWidgetProvider.ACTION_BRIGHT_DOWN -> 2
        LightWidgetProvider.ACTION_BRIGHT_UP -> 3
        LightWidgetProvider.ACTION_TEMP_DOWN -> 4
        LightWidgetProvider.ACTION_TEMP_UP -> 5
        LightWidgetProvider.ACTION_REFRESH -> 6
        else -> 7
    }
}
