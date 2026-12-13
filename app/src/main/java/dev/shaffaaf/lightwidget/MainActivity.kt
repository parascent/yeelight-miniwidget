package dev.shaffaaf.lightwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import dev.shaffaaf.lightwidget.data.LightPrefs
import dev.shaffaaf.lightwidget.sync.SyncEngine
import dev.shaffaaf.lightwidget.util.StateMath
import dev.shaffaaf.lightwidget.util.StatusText
import dev.shaffaaf.lightwidget.widget.LightWidgetProvider

/** Control screen with fine sliders, power, status and widget pinning. */
class MainActivity : AppCompatActivity() {

    private lateinit var powerButton: MaterialButton
    private lateinit var brightnessSeek: SeekBar
    private lateinit var brightnessValue: TextView
    private lateinit var tempSeek: SeekBar
    private lateinit var tempValue: TextView
    private lateinit var statusText: TextView
    private lateinit var addressText: TextView

    private var draggingBrightness = false
    private var draggingTemp = false

    private val stateListener: () -> Unit = { runOnUiThread { render() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        SyncEngine.init(this)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        applySystemBarInsets(findViewById(R.id.mainRoot))

        powerButton = findViewById(R.id.powerButton)
        brightnessSeek = findViewById(R.id.brightnessSeek)
        brightnessValue = findViewById(R.id.brightnessValue)
        tempSeek = findViewById(R.id.tempSeek)
        tempValue = findViewById(R.id.tempValue)
        statusText = findViewById(R.id.statusText)
        addressText = findViewById(R.id.addressText)

        powerButton.setOnClickListener {
            SyncEngine.togglePower(this)
        }

        brightnessSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                brightnessValue.text = StateMath.formatBrightness(progress + 1)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                draggingBrightness = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                draggingBrightness = false
                SyncEngine.setBrightness(this@MainActivity, (seekBar?.progress ?: 0) + 1)
            }
        })

        tempSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                tempValue.text = StateMath.formatTemp(StateMath.MIN_TEMP + progress * StateMath.TEMP_ROUND)
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {
                draggingTemp = true
            }

            override fun onStopTrackingTouch(seekBar: SeekBar?) {
                draggingTemp = false
                val kelvin = StateMath.MIN_TEMP + (seekBar?.progress ?: 0) * StateMath.TEMP_ROUND
                SyncEngine.setTemperature(this@MainActivity, kelvin)
            }
        })

        findViewById<MaterialButton>(R.id.refreshButton).setOnClickListener {
            SyncEngine.refresh(this)
        }
        findViewById<MaterialButton>(R.id.addWidgetButton).setOnClickListener {
            pinWidget()
        }
        findViewById<MaterialButton>(R.id.connectionButton).setOnClickListener {
            showConnectionDialog()
        }

        render()
    }

    override fun onStart() {
        super.onStart()
        SyncEngine.addListener(stateListener)
    }

    override fun onStop() {
        SyncEngine.removeListener(stateListener)
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        render()
        SyncEngine.refresh(this)
    }

    private fun applySystemBarInsets(root: View) {
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(view.paddingLeft, bars.top, view.paddingRight, bars.bottom)
            insets
        }
    }

    private fun render() {
        val state = LightPrefs.read(this)

        if (!state.configured) {
            powerButton.text = getString(R.string.power_not_configured)
            powerButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.card))
            powerButton.setTextColor(getColor(R.color.text_muted))
        } else {
            when (state.power) {
                StateMath.POWER_ON -> {
                    powerButton.text = getString(R.string.power_on_button)
                    powerButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.amber))
                    powerButton.setTextColor(getColor(R.color.on_amber))
                }
                StateMath.POWER_OFF -> {
                    powerButton.text = getString(R.string.power_off_button)
                    powerButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.card))
                    powerButton.setTextColor(getColor(R.color.text_primary))
                }
                else -> {
                    powerButton.text = getString(R.string.power_unknown_button)
                    powerButton.backgroundTintList = ColorStateList.valueOf(getColor(R.color.card))
                    powerButton.setTextColor(getColor(R.color.text_muted))
                }
            }
        }
        powerButton.isEnabled = state.configured
        brightnessSeek.isEnabled = state.configured
        tempSeek.isEnabled = state.configured

        addressText.text = getString(R.string.address_format, state.host, state.port)

        if (!draggingBrightness) {
            brightnessSeek.progress = state.bright - 1
            brightnessValue.text = StateMath.formatBrightness(state.bright)
        }
        if (!draggingTemp) {
            tempSeek.progress = (state.temp - StateMath.MIN_TEMP) / StateMath.TEMP_ROUND
            tempValue.text = StateMath.formatTemp(state.temp)
        }

        statusText.text = StatusText.forState(this, state)
        statusText.setTextColor(
            getColor(
                when {
                    !state.configured -> R.color.amber
                    state.lastError.isNotEmpty() -> R.color.error
                    else -> R.color.text_muted
                }
            )
        )
    }

    private fun pinWidget() {
        val manager = AppWidgetManager.getInstance(this)
        if (!manager.isRequestPinAppWidgetSupported) {
            Toast.makeText(this, R.string.widget_pin_unavailable, Toast.LENGTH_SHORT).show()
            return
        }
        val success = PendingIntent.getBroadcast(
            this,
            1_001,
            Intent(this, LightWidgetProvider::class.java).setAction(LightWidgetProvider.ACTION_PINNED),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val requested = manager.requestPinAppWidget(
            ComponentName(this, LightWidgetProvider::class.java),
            null,
            success
        )
        if (!requested) {
            Toast.makeText(this, R.string.widget_pin_unavailable, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showConnectionDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_connection, null)
        val hostLayout = view.findViewById<TextInputLayout>(R.id.hostLayout)
        val portLayout = view.findViewById<TextInputLayout>(R.id.portLayout)
        val hostInput = view.findViewById<TextInputEditText>(R.id.hostInput)
        val portInput = view.findViewById<TextInputEditText>(R.id.portInput)
        val testButton = view.findViewById<MaterialButton>(R.id.testButton)
        val testResult = view.findViewById<TextView>(R.id.testResult)

        val state = LightPrefs.read(this)
        hostInput.setText(state.host)
        portInput.setText(state.port.toString())

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.connection_title)
            .setView(view)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)
            .create()

        // The dialog has exactly one Test path: the inline button in its body.
        testButton.setOnClickListener {
            val target = validateAddress(
                hostInput.text?.toString().orEmpty(),
                portInput.text?.toString().orEmpty(),
                hostLayout,
                portLayout
            ) ?: return@setOnClickListener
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

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val target = validateAddress(
                    hostInput.text?.toString().orEmpty(),
                    portInput.text?.toString().orEmpty(),
                    hostLayout,
                    portLayout
                ) ?: return@setOnClickListener
                LightPrefs.setConnection(this, target.first, target.second)
                SyncEngine.onConnectionChanged(this)
                render()
                dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun validateAddress(
        host: String,
        portText: String,
        hostLayout: TextInputLayout,
        portLayout: TextInputLayout
    ): Pair<String, Int>? {
        hostLayout.error = null
        portLayout.error = null
        val trimmedHost = host.trim()
        if (!StateMath.isValidHost(trimmedHost)) {
            hostLayout.error = getString(R.string.error_host)
            return null
        }
        val port = StateMath.parsePort(portText)
        if (port == null) {
            portLayout.error = getString(R.string.error_port)
            return null
        }
        return trimmedHost to port
    }
}
