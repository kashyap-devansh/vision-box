package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.min
import kotlin.math.sqrt

/* Which way the phone points, worked out here: the gyroscope's turning added up, and gravity to keep up and down right.
   The phone's own ready-made direction (game rotation vector) isn't used: on the OPPO K13 Turbo it slid 25 degrees to the
   side in a minute of use, looking at the same door, while this sum came back to the same place. Times in ns. */
class Fusion {
    /** Turns the phone's axes into the room's (y up). */
    val q = Quat.identity()
    var ready = false; private set
    private val by = Quat.identity(); private val v = DoubleArray(3)
    private var gyroAt = 0L; private var accAt = 0L; private var since = 0.0

    /** Turning around the phone's own axes (rad/s). */
    fun gyro(t: Long, x: Double, y: Double, z: Double) {
        val dt = (t - gyroAt) / 1e9; gyroAt = t
        if (!ready || dt <= 0 || dt > GAP) return
        Quat.axis(x, y, z, sqrt(x * x + y * y + z * z) * dt, by); Quat.mul(q, by, q); Quat.normalize(q)
    }

    /** What the accelerometer feels (m/s²): held still, that's straight up. */
    fun gravity(t: Long, x: Double, y: Double, z: Double) {
        val dt = (t - accAt) / 1e9; accAt = t
        val g = sqrt(x * x + y * y + z * z); if (g < 1e-3) return
        Quat.rotate(q, x / g, y / g, z / g, v)
        val off = acos(v[1].coerceIn(-1.0, 1.0)); if (off < 1e-9) { ready = true; return }
        // Shaken or swung round it isn't only gravity: then the gyroscope alone is better
        val k = if (!ready || dt > GAP) 1.0 else if (g < G - SHAKE || g > G + SHAKE) return else { since += dt; min(1.0, dt / (if (since < SOON) QUICK else SLOW)) }
        // The shortest way up is around a level axis, so it never turns you left or right
        val level = sqrt(v[0] * v[0] + v[2] * v[2])
        if (level < 1e-9) Quat.axis(1.0, 0.0, 0.0, PI * k, by) else Quat.axis(-v[2], 0.0, v[0], off * k, by)
        Quat.mul(by, q, q); Quat.normalize(q); ready = true
    }

    private companion object {
        const val GAP = 0.25; const val G = 9.81; const val SHAKE = 1.0
        const val SOON = 1.0; const val QUICK = 0.2; const val SLOW = 3.0      // seconds
    }
}
