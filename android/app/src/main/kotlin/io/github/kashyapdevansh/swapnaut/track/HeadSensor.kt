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
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Quat
import kotlin.math.sqrt

/** Fills a HeadTrack from the phone's motion sensors: gyroscope and accelerometer, no compass, so no jumps. */
class HeadSensor(context: Context, private val track: HeadTrack) : SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val turn: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
    private val gyro: Sensor? = manager.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private var thread: HandlerThread? = null
    private val q = Quat.identity()
    private val raw = FloatArray(4)
    private val upright = doubleArrayOf(-sqrt(0.5), 0.0, 0.0, sqrt(0.5))   // the sensors' world has z up, ours y

    val available get() = turn != null && gyro != null

    fun start() {
        if (thread != null || !available) return
        val t = HandlerThread("head").also { it.start(); thread = it }
        val h = Handler(t.looper)
        manager.registerListener(this, turn, SensorManager.SENSOR_DELAY_FASTEST, h)
        manager.registerListener(this, gyro, SensorManager.SENSOR_DELAY_FASTEST, h)
    }

    fun stop() {
        manager.unregisterListener(this)
        thread?.quitSafely(); thread = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        val t = Clock.toReal(e.timestamp, SystemClock.elapsedRealtimeNanos(), System.nanoTime())
        if (e.sensor.type == Sensor.TYPE_GYROSCOPE) {
            track.gyro(t, e.values[0].toDouble(), e.values[1].toDouble(), e.values[2].toDouble())
        } else {
            SensorManager.getQuaternionFromVector(raw, e.values)   // w first
            q[0] = raw[1].toDouble(); q[1] = raw[2].toDouble(); q[2] = raw[3].toDouble(); q[3] = raw[0].toDouble()
            Quat.mul(upright, q, q); Quat.normalize(q)
            track.add(t, q)
        }
    }

    override fun onAccuracyChanged(s: Sensor, accuracy: Int) = Unit
}
