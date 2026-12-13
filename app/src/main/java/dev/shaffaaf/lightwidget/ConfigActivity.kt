package dev.shaffaaf.lightwidget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dev.shaffaaf.lightwidget.data.LightPrefs
import dev.shaffaaf.lightwidget.sync.SyncEngine
import dev.shaffaaf.lightwidget.util.StateMath
import dev.shaffaaf.lightwidget.widget.WidgetRenderer

/**
 * Widget configuration launched by the launcher on placement. Implements the
 * standard appWidgetId result contract; the connection is global, so every
 * widget instance shares the saved bulb address.
 */
class ConfigActivity : AppCompatActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    private lateinit var hostLayout: TextInputLayout
    private lateinit var portLayout: TextInputLayout
    private lateinit var hostInput: TextInputEditText
    private lateinit var portInput: TextInputEditText
    private lateinit var testButton: MaterialButton
    private lateinit var testResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appWidgetId = intent?.getIntExtra(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setResult(RESULT_CANCELED, resultIntent())

        SyncEngine.init(this)
        setContentView(R.layout.activity_config)
        applySystemBarInsets(findViewById(R.id.configRoot))

        hostLayout = findViewById(R.id.hostLayout)
        portLayout = findViewById(R.id.portLayout)
        hostInput = findViewById(R.id.hostInput)
        portInput = findViewById(R.id.portInput)
        testButton = findViewById(R.id.testButton)
        testResult = findViewById(R.id.testResult)

        val state = LightPrefs.read(this)
        hostInput.setText(state.host)
        portInput.setText(state.port.toString())

        testButton.setOnClickListener { runTest() }
        findViewById<MaterialButton>(R.id.saveButton).setOnClickListener { save() }
        findViewById<MaterialButton>(R.id.cancelButton).setOnClickListener {
            finishWith(RESULT_CANCELED)
        }
    }

    private fun applySystemBarInsets(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, bars.bottom)
            insets
        }
    }

    private fun runTest() {
        val target = readForm() ?: return
        testButton.isEnabled = false
        testResult.setTextColor(getColor(R.color.text_muted))
        testResult.text = getString(R.string.testing)
        SyncEngine.testConnection(this, target.first, target.second) { success, message ->
            if (isFinishing || isDestroyed) return@testConnection
            testButton.isEnabled = true
            testResult.text = message
            testResult.setTextColor(getColor(if (success) R.color.amber else R.color.error))
        }
    }

    private fun save() {
        val target = readForm() ?: return
        LightPrefs.setConnection(this, target.first, target.second)
        SyncEngine.onConnectionChanged(this)
        WidgetRenderer.renderAll(this)
        finishWith(RESULT_OK)
    }

    private fun readForm(): Pair<String, Int>? {
        hostLayout.error = null
        portLayout.error = null
        val host = hostInput.text?.toString().orEmpty().trim()
        if (!StateMath.isValidHost(host)) {
            hostLayout.error = getString(R.string.error_host)
            return null
        }
        val port = StateMath.parsePort(portInput.text?.toString().orEmpty())
        if (port == null) {
            portLayout.error = getString(R.string.error_port)
            return null
        }
        return host to port
    }

    private fun finishWith(result: Int) {
        setResult(result, resultIntent())
        finish()
    }

    private fun resultIntent(): Intent =
        Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        finishWith(RESULT_CANCELED)
    }
}
