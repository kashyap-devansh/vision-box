package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FusionTest {
    private val deg = PI / 180; private val ms = 1_000_000L

    /** Looks (yaw, pitch, roll in degrees) for so many seconds; sway: how hard it's shaken (m/s²). Gives how far left or right is off at the end, and the worst of up and down. */
    private fun live(seconds: Int, sway: Double, look: (Double) -> DoubleArray): Pair<Double, Double> {
        val f = Fusion(); val r = Random(3); val a = Quat.identity(); val b = Quat.identity(); val p = Quat.identity(); val d = Quat.identity(); val v = DoubleArray(3); var tilt = 0.0; var first = Double.NaN; var end = 0.0
        fun real(s: Double, out: DoubleArray) { val l = look(s); Quat.axis(0.0, 1.0, 0.0, l[0] * deg, out); Quat.axis(1.0, 0.0, 0.0, l[1] * deg, p); Quat.mul(out, p, out); Quat.axis(0.0, 0.0, 1.0, l[2] * deg, p); Quat.mul(out, p, out) }
        fun n(x: Double) = r.nextDouble(-x, x)
        for (i in 0..seconds * 200) {
            val s = i * 0.005; val t = (i + 1) * 5 * ms; real(s, b)
            if (i > 0) { Quat.between(a, b, d); val g = if (d[3] < 0) -1 else 1; val k = 2 * g / 0.005; f.gyro(t, asin(d[0]) * k + n(.02), asin(d[1]) * k + n(.02), asin(d[2]) * k + n(.02)) }
            b.copyInto(a)
            // the accelerometer feels gravity and the shaking, in the phone's axes
            d[0] = -b[0]; d[1] = -b[1]; d[2] = -b[2]; d[3] = b[3]
            Quat.rotate(d, sway * sin(s * 9), 9.81 + sway * sin(s * 7), sway * sin(s * 8), v); f.gravity(t, v[0] + n(.1), v[1] + n(.1), v[2] + n(.1))
            val e = Math.toDegrees(Quat.yaw(f.q) - Quat.yaw(b)).let { it - 360 * Math.round(it / 360) }
            if (s >= 10) { if (first.isNaN()) first = e; end = abs(e - first); Quat.rotate(b, v[0], v[1], v[2], v); Quat.rotate(d, 0.0, 1.0, 0.0, v); Quat.rotate(f.q, v[0], v[1], v[2], v); tilt = maxOf(tilt, asin(kotlin.math.hypot(v[0], v[2]).coerceAtMost(1.0)) / deg) }
        }
        return end to tilt
    }

    @Test fun lookingAroundAndBackIsTheSamePlace() {
        val (side, tilt) = live(120, 0.6) { s -> doubleArrayOf(60 * sin(s * PI / 4), -10 + 20 * sin(s * 1.3), 90 + 5 * sin(s)) }
        assertTrue("$side° to the side, $tilt° up or down", side < 1.0 && tilt < 1.5)
    }

    @Test fun gravityNeverTurnsYouToTheSide() {
        val f = Fusion(); f.gravity(ms, 0.0, 9.81, 0.0); Quat.axis(0.0, 1.0, 0.0, 0.7, f.q)
        for (i in 1..2000) f.gravity((1 + i * 5) * ms, 9.81 * sin(0.2), 9.7, 0.3)
        assertEquals(0.7, Quat.yaw(f.q), 0.05)
    }

    @Test fun startsUprightHoweverItsHeld() {
        val v = DoubleArray(3)
        for (g in listOf(doubleArrayOf(9.81, 0.0, 0.0), doubleArrayOf(-9.81, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 9.81), doubleArrayOf(0.0, -9.81, 0.0), doubleArrayOf(5.0, -3.0, 7.0))) {
            val f = Fusion(); f.gravity(ms, g[0], g[1], g[2]); assertTrue(f.ready); val l = kotlin.math.sqrt(g.sumOf { it * it }); Quat.rotate(f.q, g[0] / l, g[1] / l, g[2] / l, v); assertEquals(1.0, v[1], 1e-6)
        }
    }
}
