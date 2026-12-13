package dev.shaffaaf.lightwidget.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.Toast
import dev.shaffaaf.lightwidget.R
import dev.shaffaaf.lightwidget.data.LightPrefs
import dev.shaffaaf.lightwidget.sync.SyncEngine
import dev.shaffaaf.lightwidget.util.StateMath

/**
 * Widget entry point. Custom action broadcasts are handled with goAsync() so
 * the network-backed sync cycle never blocks the main thread; the pending
 * result is finished when the cycle that includes the tap completes.
 */
class LightWidgetProvider : AppWidgetProvider() {

    companion object {
        const val ACTION_POWER_TOGGLE = "dev.shaffaaf.lightwidget.action.POWER_TOGGLE"
        const val ACTION_BRIGHT_DOWN = "dev.shaffaaf.lightwidget.action.BRIGHT_DOWN"
        const val ACTION_BRIGHT_UP = "dev.shaffaaf.lightwidget.action.BRIGHT_UP"
        const val ACTION_TEMP_DOWN = "dev.shaffaaf.lightwidget.action.TEMP_DOWN"
        const val ACTION_TEMP_UP = "dev.shaffaaf.lightwidget.action.TEMP_UP"
        const val ACTION_REFRESH = "dev.shaffaaf.lightwidget.action.REFRESH"
        const val ACTION_PINNED = "dev.shaffaaf.lightwidget.action.PINNED"
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        SyncEngine.init(context)
        WidgetRenderer.renderAll(context)
        if (LightPrefs.read(context).power == StateMath.POWER_UNKNOWN) {
            SyncEngine.refresh(context)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == null || action == AppWidgetManager.ACTION_APPWIDGET_UPDATE) {
            super.onReceive(context, intent)
            return
        }
        super.onReceive(context, intent)
        SyncEngine.init(context)
        when (action) {
            ACTION_POWER_TOGGLE -> finishWhenDone { done -> SyncEngine.togglePower(context, done) }
            ACTION_BRIGHT_DOWN -> adjustBrightness(context, -StateMath.BRIGHT_STEP)
            ACTION_BRIGHT_UP -> adjustBrightness(context, StateMath.BRIGHT_STEP)
            ACTION_TEMP_DOWN -> adjustTemp(context, -StateMath.TEMP_STEP)
            ACTION_TEMP_UP -> adjustTemp(context, StateMath.TEMP_STEP)
            ACTION_REFRESH -> finishWhenDone { done -> SyncEngine.refresh(context, done) }
            ACTION_PINNED -> {
                WidgetRenderer.renderAll(context)
                SyncEngine.refresh(context)
                Toast.makeText(context, R.string.widget_added, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun adjustBrightness(context: Context, delta: Int) {
        val state = LightPrefs.read(context)
        val target = StateMath.stepBrightness(state.bright, delta)
        finishWhenDone { done -> SyncEngine.setBrightness(context, target, done) }
    }

    private fun adjustTemp(context: Context, delta: Int) {
        val state = LightPrefs.read(context)
        val target = StateMath.stepTemp(state.temp, delta)
        finishWhenDone { done -> SyncEngine.setTemperature(context, target, done) }
    }

    private fun finishWhenDone(start: (() -> Unit) -> Unit) {
        val pendingResult = goAsync()
        try {
            start {
                runCatching { pendingResult.finish() }
            }
        } catch (_: Throwable) {
            runCatching { pendingResult.finish() }
        }
    }
}
