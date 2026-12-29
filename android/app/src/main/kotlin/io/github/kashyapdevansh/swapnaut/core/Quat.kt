package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/* Turns, as quaternions in a DoubleArray: x, y, z, w. Results go into an array you hand in, so the frame loop makes no
   garbage. `out` may be the same array as an input. World: x right, y up, z towards you. */
object Quat {
    fun identity() = doubleArrayOf(0.0, 0.0, 0.0, 1.0)

    /** out = a * b: first b, then a. */
    fun mul(a: DoubleArray, b: DoubleArray, out: DoubleArray) {
        val x = a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1]
        val y = a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0]
        val z = a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3]
        val w = a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
        out[0] = x; out[1] = y; out[2] = z; out[3] = w
    }

    /** out = the way from a to b, seen from a: a⁻¹ * b. */
    fun between(a: DoubleArray, b: DoubleArray, out: DoubleArray) {
        val x = a[3] * b[0] - a[0] * b[3] - a[1] * b[2] + a[2] * b[1]
        val y = a[3] * b[1] + a[0] * b[2] - a[1] * b[3] - a[2] * b[0]
        val z = a[3] * b[2] - a[0] * b[1] + a[1] * b[0] - a[2] * b[3]
        val w = a[3] * b[3] + a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        out[0] = x; out[1] = y; out[2] = z; out[3] = w
    }

    /** Around the axis (x, y, z), which needn't have length 1. */
    fun axis(x: Double, y: Double, z: Double, angle: Double, out: DoubleArray) {
        val l = sqrt(x * x + y * y + z * z)
        val s = if (l < 1e-12) 0.0 else sin(angle / 2) / l
        out[0] = x * s; out[1] = y * s; out[2] = z * s; out[3] = if (l < 1e-12) 1.0 else cos(angle / 2)
    }

    fun normalize(q: DoubleArray) {
        val l = sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3])
        if (l < 1e-12) { q[0] = 0.0; q[1] = 0.0; q[2] = 0.0; q[3] = 1.0 } else for (i in 0..3) q[i] /= l
    }

    /** How far apart two turns are, in radians. (By the sine: exact for tiny angles too.) */
    fun angle(a: DoubleArray, b: DoubleArray): Double {
        val x = a[3] * b[0] - a[0] * b[3] - a[1] * b[2] + a[2] * b[1]
        val y = a[3] * b[1] + a[0] * b[2] - a[1] * b[3] - a[2] * b[0]
        val z = a[3] * b[2] - a[0] * b[1] + a[1] * b[0] - a[2] * b[3]
        val w = a[3] * b[3] + a[0] * b[0] + a[1] * b[1] + a[2] * b[2]
        return 2 * atan2(sqrt(x * x + y * y + z * z), abs(w))
    }

    /** Between a (k = 0) and b (k = 1), the short way round. */
    fun slerp(a: DoubleArray, b: DoubleArray, k: Double, out: DoubleArray) {
        var d = a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]
        val sign = if (d < 0) -1.0 else 1.0
        d = min(1.0, abs(d))
        val th = 2 * asin(min(1.0, sqrt((1 - d) / 2)))
        val s = sin(th)
        val ka = if (s < 1e-6) 1 - k else sin((1 - k) * th) / s
        val kb = sign * if (s < 1e-6) k else sin(k * th) / s
        for (i in 0..3) out[i] = a[i] * ka + b[i] * kb
        normalize(out)
    }

    /** v turned by q, into out (3 numbers). */
    fun rotate(q: DoubleArray, x: Double, y: Double, z: Double, out: DoubleArray) {
        val tx = 2 * (q[1] * z - q[2] * y); val ty = 2 * (q[2] * x - q[0] * z); val tz = 2 * (q[0] * y - q[1] * x)
        out[0] = x + q[3] * tx + q[1] * tz - q[2] * ty
        out[1] = y + q[3] * ty + q[2] * tx - q[0] * tz
        out[2] = z + q[3] * tz + q[0] * ty - q[1] * tx
    }

    /** Which way round you face (0 = -z, more = to the left), also when looking straight up or down: there the top of
     *  your head says it. */
    fun yaw(q: DoubleArray): Double {
        val fx = -2 * (q[0] * q[2] + q[3] * q[1]); val fy = -2 * (q[1] * q[2] - q[3] * q[0]); val fz = -(1 - 2 * (q[0] * q[0] + q[1] * q[1]))
        val ux = 2 * (q[0] * q[1] - q[3] * q[2]); val uz = 2 * (q[1] * q[2] + q[3] * q[0])
        // forward counts by how level it is; looking down the top of the head points forward, looking up it points back
        val x = fx * hypot(fx, fz) - ux * fy; val z = fz * hypot(fx, fz) - uz * fy
        return atan2(-x, -z)
    }

    /** How far up you look, in radians (down: below 0). */
    fun pitch(q: DoubleArray) = asin((-2 * (q[1] * q[2] - q[3] * q[0])).coerceIn(-1.0, 1.0))
}
