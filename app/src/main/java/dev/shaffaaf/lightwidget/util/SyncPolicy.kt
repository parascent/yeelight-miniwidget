package dev.shaffaaf.lightwidget.util

/**
 * Pure policy decisions for the sync engine, kept Android-free so the JVM
 * tests can cover the configuration gate and the no-op-change skips.
 */
object SyncPolicy {

    /**
     * Every automatic socket entry point (refresh, stepper/slider commands,
     * power toggle) must consult this gate. The only intentional exception is
     * the config dialog's explicit "Test connection" action, which receives
     * the address from the user.
     */
    fun shouldContactBulb(configured: Boolean): Boolean = configured

    /** Returns the clamped brightness to send, or null when nothing changed. */
    fun brightnessToSend(current: Int, requested: Int): Int? =
        StateMath.clampBrightness(requested).takeIf { it != current }

    /** Returns the rounded temperature to send, or null when nothing changed. */
    fun temperatureToSend(current: Int, requested: Int): Int? =
        StateMath.roundTemp(requested).takeIf { it != current }
}
