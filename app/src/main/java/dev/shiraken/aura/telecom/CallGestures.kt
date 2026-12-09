package dev.shiraken.aura.telecom

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlin.math.abs

/**
 * Motion shortcuts while a call rings:
 *  - Flip to silence: turn the phone face down and the ringing stops (the call keeps ringing for
 *    the caller, so you can still answer).
 *  - Raise to answer: lift the phone to your ear and the call is answered. Only after the sensor
 *    has seen the phone uncovered during this ring, so a phone ringing in a pocket never answers.
 */
object CallGestures {
    var flipToSilence = true
    var raiseToAnswer = false
    /** What to do when a number reported as spam calls (kept here: read on the main thread while ringing). */
    var spamAction = dev.shiraken.aura.data.SpamAction.WARN

    /** Reported spam that should ring quietly (silenced or declined). */
    fun quietSpam(number: String): Boolean =
        spamAction != dev.shiraken.aura.data.SpamAction.WARN && dev.shiraken.aura.data.SpamList.isSpam(number)

    private var sensors: SensorManager? = null
    private var ringingId: Int? = null
    private var canAnswer = false

    // Orientation, from gravity: z is +9.8 face up, -9.8 face down, near 0 upright.
    private var z = 9.8f
    private var seenFaceUp = false
    private var faceDownSince = 0L

    // Proximity: near = something within a few cm of the earpiece.
    private var hasProximity = false
    private var seenFar = false
    private var near = false
    private var nearUprightSince = 0L

    private const val FACE_DOWN_MS = 350L
    private const val RAISE_MS = 450L

    /** Called whenever calls change. [canAnswer] is false while another call is in progress. */
    fun onRinging(context: Context, id: Int?, canAnswer: Boolean) {
        this.canAnswer = canAnswer
        if (id == ringingId) return
        stop()
        if (id == null || (!flipToSilence && !raiseToAnswer)) return
        ringingId = id
        val sm = context.getSystemService(SensorManager::class.java) ?: return
        sensors = sm
        seenFaceUp = false; faceDownSince = 0L
        seenFar = false; near = false; nearUprightSince = 0L
        val gravity = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        gravity?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
        val prox = if (raiseToAnswer) sm.getDefaultSensor(Sensor.TYPE_PROXIMITY) else null
        hasProximity = prox != null
        prox?.let { sm.registerListener(listener, it, SensorManager.SENSOR_DELAY_UI) }
    }

    fun stop() {
        sensors?.unregisterListener(listener)
        sensors = null
        ringingId = null
    }

    private val listener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val id = ringingId ?: return
            val now = SystemClock.elapsedRealtime()
            when (e.sensor.type) {
                Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                    // Smooth the raw accelerometer a little so a shake doesn't count.
                    z = if (e.sensor.type == Sensor.TYPE_GRAVITY) e.values[2] else z * 0.8f + e.values[2] * 0.2f
                    if (flipToSilence) checkFlip(id, now)
                }
                Sensor.TYPE_PROXIMITY -> {
                    near = e.values[0] < minOf(5f, e.sensor.maximumRange)
                    if (!near) { seenFar = true; nearUprightSince = 0L }
                }
            }
            if (raiseToAnswer && hasProximity) checkRaise(id, now)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun checkFlip(id: Int, now: Long) {
        if (z > 6f) { seenFaceUp = true; faceDownSince = 0L; return }
        if (z > -8f) { faceDownSince = 0L; return }
        // Face down. Only a turn counts: a phone that was already lying face down keeps ringing.
        if (!seenFaceUp) return
        if (faceDownSince == 0L) { faceDownSince = now; return }
        if (now - faceDownSince >= FACE_DOWN_MS) {
            CallManager.silence(id)
            flipToSilenceDone()
        }
    }

    private fun checkRaise(id: Int, now: Long) {
        // At your ear the phone is upright-ish (not lying flat) and the earpiece is covered.
        val upright = abs(z) < 7f
        if (!canAnswer || !seenFar || !near || !upright) { nearUprightSince = 0L; return }
        if (nearUprightSince == 0L) { nearUprightSince = now; return }
        if (now - nearUprightSince >= RAISE_MS) {
            stop()
            CallManager.answer(id)
        }
    }

    private fun flipToSilenceDone() {
        // Silenced: nothing more to watch for unless raise to answer is on.
        if (!raiseToAnswer) { sensors?.unregisterListener(listener); sensors = null }
    }
}
