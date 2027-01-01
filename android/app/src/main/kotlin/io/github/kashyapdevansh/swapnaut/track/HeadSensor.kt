package io.github.kashyapdevansh.swapnaut.track

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import io.github.kashyapdevansh.swapnaut.core.Clock
import io.github.kashyapdevansh.swapnaut.core.Drift
import io.github.kashyapdevansh.swapnaut.core.Fusion
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Quat
import kotlin.math.sqrt

/** Fills a HeadTrack from the phone's motion sensors: gyroscope and accelerometer, no compass, so no jumps. Why not the phone's ready-made direction: see Fusion. */
class HeadSensor(context: Context, private val track: HeadTrack) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val gravity: Sensor? = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    /** Only for the numbers: the phone's own idea, which slides. */
    private val turn: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val gyro: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var thread: HandlerThread? = null
    private val q = Quat.identity(); private val phone = Quat.identity(); private val fusion = Fusion(); @Volatile private var slid = 0.0
    private val drift = Drift(); @Volatile private var said = 0.0
    /** For the numbers: where the sensor says you look, how much of it was creep, and how fast it creeps (degrees). */
    fun report() = "yaw %.2f phone %.2f creep %.2f at %.3f/s tremble %.4f%s".format(java.util.Locale.ROOT, Math.toDegrees(said), Math.toDegrees(slid), Math.toDegrees(drift.taken), Math.toDegrees(drift.rate), drift.tremble, if (drift.resting) " rests" else "")
    private val raw = FloatArray(4)
    private val upright = doubleArrayOf(-sqrt(0.5), 0.0, 0.0, sqrt(0.5))   // the sensors' world has z up, ours y

    /** Turned so far to the left, because the camera says so (radians). */
    fun nudge(a: Double) { synchronized(this) { nudged += a } }
    private var nudged = 0.0

    val available get() = gravity != null && gyro != null

    fun start() {
        if (thread != null || !available) return
        val t = HandlerThread("head").also { it.start(); thread = it }
        val h = Handler(t.looper)
        manager.registerListener(this, gravity, SensorManager.SENSOR_DELAY_GAME, h)
        turn?.let { manager.registerListener(this, it, SensorManager.SENSOR_DELAY_UI, h) }
        manager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_FASTEST, h)
    }

    /** For tests on a table: as if somebody held it upright, still. */
    fun hold(turned: Int) { Quat.axis(0.0, 0.0, 1.0, turned * Math.PI / 180, q); track.add(SystemClock.elapsedRealtimeNanos(), q) }

    fun stop() {
        manager.unregisterListener(this)
        thread?.quitSafely(); thread = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        val t = Clock.toReal(e.timestamp, SystemClock.elapsedRealtimeNanos(), System.nanoTime())
        val x = e.values[0].toDouble(); val y = e.values[1].toDouble(); val z = e.values[2].toDouble()
        when (e.sensor.type) {
            Sensor.TYPE_ACCELEROMETER -> fusion.gravity(t, x, y, z)
            Sensor.TYPE_GYROSCOPE -> {
                drift.gyro(t, x, y, z); fusion.gyro(t, x, y, z); track.gyro(t, x, y, z)
                if (fusion.ready) { fusion.q.copyInto(q); said = Quat.yaw(q); synchronized(this) { drift.nudge(nudged); nudged = 0.0 }; drift.correct(t, q); track.add(t, q) }
            }
            else -> {
                SensorManager.getQuaternionFromVector(raw, e.values)   // w first
                phone[0] = raw[1].toDouble(); phone[1] = raw[2].toDouble(); phone[2] = raw[3].toDouble(); phone[3] = raw[0].toDouble()
                Quat.mul(upright, phone, phone); slid = Quat.yaw(phone)
            }
        }
    }

    override fun onAccuracyChanged(s: Sensor, accuracy: Int) = Unit
}
