package dev.shaffaaf.lightwidget.sync

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import dev.shaffaaf.lightwidget.data.LightPrefs
import dev.shaffaaf.lightwidget.net.YeelightClient
import dev.shaffaaf.lightwidget.net.YeelightProtocol
import dev.shaffaaf.lightwidget.util.StateMath
import dev.shaffaaf.lightwidget.util.SyncPolicy
import dev.shaffaaf.lightwidget.widget.WidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Process-wide serialized command worker.
 *
 * At most one sync cycle and one TCP command run at a time. Taps only mutate
 * SharedPreferences (optimistic UI) and mark the engine dirty; the cycle reads
 * the latest desired values, sends at most one command per changed control,
 * repeats while taps keep arriving, then does one get_prop reconcile. This
 * coalesces rapid stepper taps instead of queueing one connection per tap.
 *
 * All network work runs on [Dispatchers.IO]; listeners are notified on the
 * main thread.
 */
object SyncEngine {

    private const val TAG = "SyncEngine"

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))
    private val lock = Any()
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    private var appContext: Context? = null
    private var running = false
    private var sendRequested = false
    private var sceneRequested = false
    private var toggleRequested = false
    private var forceRefresh = false
    private val pendingCallbacks = mutableListOf<() -> Unit>()

    // Last values we successfully sent/observed; null means "not yet known".
    private var lastPower: String? = null
    private var lastBright: Int? = null
    private var lastTemp: Int? = null

    fun init(context: Context) {
        if (appContext == null) {
            synchronized(lock) {
                if (appContext == null) appContext = context.applicationContext
            }
        }
    }

    private fun context(): Context = checkNotNull(appContext) { "SyncEngine.init() not called" }

    fun addListener(listener: () -> Unit) {
        listeners.addIfAbsent(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    /** Requests a get_prop reconcile (manual refresh, widget update, screen open). */
    fun refresh(context: Context, onDone: (() -> Unit)? = null) {
        init(context)
        if (!passesConfiguredGate(context, onDone)) return
        enqueue(onDone) { forceRefresh = true }
    }

    fun setBrightness(context: Context, value: Int, onDone: (() -> Unit)? = null) {
        init(context)
        if (!passesConfiguredGate(context, onDone)) return
        val state = LightPrefs.read(context)
        val bright = SyncPolicy.brightnessToSend(state.bright, value) ?: run {
            onDone?.let { callback -> runCatching(callback) }
            return
        }
        LightPrefs.setSceneValues(context, bright, state.temp)
        LightPrefs.clearError(context)
        publish(context)
        enqueue(onDone) {
            sceneRequested = true
            sendRequested = true
        }
    }

    fun setTemperature(context: Context, value: Int, onDone: (() -> Unit)? = null) {
        init(context)
        if (!passesConfiguredGate(context, onDone)) return
        val state = LightPrefs.read(context)
        val temp = SyncPolicy.temperatureToSend(state.temp, value) ?: run {
            onDone?.let { callback -> runCatching(callback) }
            return
        }
        LightPrefs.setSceneValues(context, state.bright, temp)
        LightPrefs.clearError(context)
        publish(context)
        enqueue(onDone) {
            sceneRequested = true
            sendRequested = true
        }
    }

    /**
     * Optimistically flips the known power state, then asks the worker to send
     * set_power. When the state is unknown the worker probes with get_prop
     * first and defaults to "on" if the probe fails.
     */
    fun togglePower(context: Context, onDone: (() -> Unit)? = null) {
        init(context)
        if (!passesConfiguredGate(context, onDone)) return
        val state = LightPrefs.read(context)
        if (state.power != StateMath.POWER_UNKNOWN) {
            LightPrefs.setPower(context, StateMath.togglePower(state.power))
            LightPrefs.clearError(context)
            publish(context)
        }
        enqueue(onDone) { toggleRequested = true }
    }

    /** Called after the address changed; forgets per-bulb knowledge and re-syncs. */
    fun onConnectionChanged(context: Context) {
        init(context)
        synchronized(lock) {
            lastPower = null
            lastBright = null
            lastTemp = null
        }
        refresh(context)
    }

    /**
     * Runs get_prop against the given address without touching saved state.
     * This is the one deliberate network path allowed before Save: it only
     * runs from an explicit user "Test connection" tap with an address typed
     * into the form, never from automatic refresh/update code.
     */
    fun testConnection(
        context: Context,
        host: String,
        port: Int,
        onResult: (success: Boolean, message: String) -> Unit
    ) {
        init(context)
        scope.launch {
            val outcome = YeelightClient.getProps(host, port)
            val success: Boolean
            val message: String
            when (outcome) {
                is YeelightClient.Outcome.Success -> {
                    val props = YeelightProtocol.parseProps(outcome.result)
                    success = props != null
                    message = if (props != null) {
                        "Connected — ${props.power}, ${props.bright}%, ${props.ct} K"
                    } else {
                        "Connected — unexpected reply"
                    }
                }
                is YeelightClient.Outcome.Failure -> {
                    success = false
                    message = "Failed — ${outcome.message}"
                }
            }
            Handler(Looper.getMainLooper()).post { onResult(success, message) }
        }
    }

    /**
     * Configuration gate for every automatic socket entry point. With no
     * explicit Save yet (configured = false) this performs no network I/O,
     * publishes the cached state so widgets/status show the not-configured
     * message, and completes the caller's pending result.
     */
    private fun passesConfiguredGate(context: Context, onDone: (() -> Unit)?): Boolean {
        if (SyncPolicy.shouldContactBulb(LightPrefs.read(context).configured)) return true
        Log.i(TAG, "network blocked: not configured")
        publish(context)
        onDone?.let { callback -> runCatching(callback) }
        return false
    }

    private fun enqueue(onDone: (() -> Unit)?, mutation: () -> Unit) {
        var start = false
        synchronized(lock) {
            onDone?.let(pendingCallbacks::add)
            mutation()
            if (!running) {
                running = true
                start = true
            }
        }
        if (start) {
            scope.launch { runCycle() }
        }
    }

    private fun takeSend(): Boolean = synchronized(lock) {
        sendRequested.also { sendRequested = false }
    }

    private fun takeToggle(): Boolean = synchronized(lock) {
        toggleRequested.also { toggleRequested = false }
    }

    private fun takeForceRefresh(): Boolean = synchronized(lock) {
        forceRefresh.also { forceRefresh = false }
    }

    private suspend fun runCycle() {
        val context = context()
        try {
            while (true) {
                var didAnything = false

                if (takeToggle()) {
                    applyToggle(context)
                    didAnything = true
                }
                if (takeSend()) {
                    pushChanges(context)
                    didAnything = true
                }

                // Work that arrived while a command was in flight: repeat with
                // the latest desired values, never a per-tap backlog.
                while (takeToggle()) {
                    applyToggle(context)
                    didAnything = true
                }
                while (takeSend()) {
                    pushChanges(context)
                    didAnything = true
                }

                if (takeForceRefresh() || didAnything) {
                    reconcile(context)
                }
                publish(context)

                val callbacks = synchronized(lock) {
                    if (toggleRequested || sendRequested || forceRefresh) {
                        null
                    } else {
                        running = false
                        pendingCallbacks.toList().also { pendingCallbacks.clear() }
                    }
                } ?: continue

                callbacks.forEach { callback -> runCatching(callback) }
                return
            }
        } catch (t: Throwable) {
            Log.e(TAG, "sync cycle failed", t)
            runCatching { LightPrefs.setError(context, "Sync failed — try again") }
            runCatching { publish(context) }
            val callbacks = synchronized(lock) {
                running = false
                sendRequested = false
                sceneRequested = false
                toggleRequested = false
                forceRefresh = false
                pendingCallbacks.toList().also { pendingCallbacks.clear() }
            }
            callbacks.forEach { callback -> runCatching(callback) }
        }
    }

    private fun applyToggle(context: Context) {
        var state = LightPrefs.read(context)
        val target: String
        if (state.power == StateMath.POWER_UNKNOWN) {
            // Probe first, then choose the opposite of the observed state; if
            // the probe failed the unknown state defaults to "on".
            reconcile(context)
            state = LightPrefs.read(context)
            target = StateMath.togglePower(state.power)
            LightPrefs.setPower(context, target)
            LightPrefs.clearError(context)
            publish(context)
        } else {
            // The tap already flipped the cached state optimistically; send
            // that desired value once, do not flip it a second time here.
            target = state.power
        }
        when (val outcome = YeelightClient.command(
            state.host,
            state.port,
            YeelightProtocol.METHOD_SET_POWER,
            listOf(target, "smooth", YeelightProtocol.SMOOTH_MS)
        )) {
            is YeelightClient.Outcome.Success -> {
                lastPower = target
                LightPrefs.setPower(context, target)
                LightPrefs.clearError(context)
            }
            is YeelightClient.Outcome.Failure -> LightPrefs.setError(context, outcome.message)
        }
    }

    private fun pushChanges(context: Context) {
        var state = LightPrefs.read(context)

        // Power difference first: it must win over a scene command that would
        // otherwise switch the bulb back on.
        if (lastPower != null && state.power != StateMath.POWER_UNKNOWN && state.power != lastPower) {
            val outcome = YeelightClient.command(
                state.host,
                state.port,
                YeelightProtocol.METHOD_SET_POWER,
                listOf(state.power, "smooth", YeelightProtocol.SMOOTH_MS)
            )
            when (outcome) {
                is YeelightClient.Outcome.Success -> {
                    lastPower = state.power
                    LightPrefs.clearError(context)
                }
                is YeelightClient.Outcome.Failure -> LightPrefs.setError(context, outcome.message)
            }
            state = LightPrefs.read(context)
        }

        val forceScene = synchronized(lock) {
            sceneRequested.also { sceneRequested = false }
        }
        if (forceScene || state.bright != lastBright || state.temp != lastTemp) {
            val outcome = YeelightClient.command(
                state.host,
                state.port,
                YeelightProtocol.METHOD_SET_SCENE,
                listOf("ct", state.temp, state.bright)
            )
            when (outcome) {
                is YeelightClient.Outcome.Success -> {
                    lastPower = StateMath.POWER_ON
                    lastBright = state.bright
                    lastTemp = state.temp
                    LightPrefs.setPower(context, StateMath.POWER_ON)
                    LightPrefs.clearError(context)
                }
                is YeelightClient.Outcome.Failure -> LightPrefs.setError(context, outcome.message)
            }
        }
    }

    private fun reconcile(context: Context) {
        val state = LightPrefs.read(context)
        when (val outcome = YeelightClient.getProps(state.host, state.port)) {
            is YeelightClient.Outcome.Success -> {
                val props = YeelightProtocol.parseProps(outcome.result)
                if (props != null) {
                    LightPrefs.applyProps(context, props)
                    lastPower = props.power
                    lastBright = props.bright
                    lastTemp = props.ct
                } else {
                    LightPrefs.setError(context, "Unexpected reply from bulb")
                }
            }
            is YeelightClient.Outcome.Failure -> LightPrefs.setError(context, outcome.message)
        }
    }

    private fun publish(context: Context) {
        runCatching { WidgetRenderer.renderAll(context) }
        val snapshot = listeners.toList()
        if (snapshot.isNotEmpty()) {
            Handler(Looper.getMainLooper()).post {
                snapshot.forEach { listener -> runCatching(listener) }
            }
        }
    }
}
