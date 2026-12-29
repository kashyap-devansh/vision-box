package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/* A turning globe made of small screens. They fly in from all around you; then it bursts open: a few of them grow into real
   windows, the others shoot past you. Places in metres from your eyes, times in seconds. */
class Globe(private val radius: Double, private val far: Double) {
    val at = DoubleArray(N * 3); val turn = Array(N) { Quat.identity() }
    /** Half as wide, half as high, how much of it is to be seen, and how much it's a window already (its corners, its light). */
    val halfW = DoubleArray(N); val halfH = DoubleArray(N); val show = DoubleArray(N); val grown = DoubleArray(N)
    /** Which picture: 0 to 2 the films' own, 3 to 14 others. */
    val picture = IntArray(N)
    /** From the farthest to the nearest: there's no depth buffer. */
    val order = IntArray(N) { it }
    val middle = DoubleArray(3)
    private val unit = DoubleArray(N * 3); private val away = DoubleArray(N)
    /** Those that become windows: the one before you, one to its right, one to its left. */
    val chosen = IntArray(3)
    private var yaw = 0.0; private var pitch = 0.0
    private val q = Quat.identity(); private val v = DoubleArray(3); private val n = DoubleArray(3)

    init {
        for (i in 0 until N) { val y = 0.93 - 1.86 * (i + 0.5) / N; val r = sqrt(1 - y * y); val a = i * 2.399963; unit[i * 3] = cos(a) * r; unit[i * 3 + 1] = y; unit[i * 3 + 2] = sin(a) * r; picture[i] = 3 + i * 5 % 12 }
        // Known beforehand, so that they wear the right picture all along
        for ((k, x) in doubleArrayOf(0.0, 0.62, -0.62).withIndex()) {
            var best = -9.0
            for (i in 0 until N) if (i !in chosen.take(k)) { normal(i, spin(OPEN)); val s = n[2] - 1.4 * abs(n[0] - x) - 0.8 * abs(n[1]); if (s > best) { best = s; chosen[k] = i } }
        }
        for (k in 0..2) picture[chosen[k]] = k
    }

    fun place(yaw: Double, pitch: Double) { this.yaw = yaw; this.pitch = pitch; val c = cos(pitch); middle[0] = -sin(yaw) * c * far; middle[1] = sin(pitch) * far; middle[2] = -cos(yaw) * c * far }
    /** How far it has turned: quick at first, then calmly on. */
    private fun spin(t: Double) = 0.42 * t + 1.9 * (1 - Math.exp(-t * 0.9))
    /** Which way a screen faces when the globe has turned by a, its axis leaning a little; z is towards you. */
    private fun normal(i: Int, a: Double) {
        val x = unit[i * 3]; val y = unit[i * 3 + 1]; val z = unit[i * 3 + 2]; val c = cos(a); val s = sin(a); val x1 = x * c + z * s; val z1 = z * c - x * s
        n[0] = x1 * LC - y * LS; n[1] = x1 * LS + y * LC; n[2] = z1
    }

    /** t: since the screens came; u: since it burst (under 0: not yet); windows: what the chosen ones become. */
    fun frame(t: Double, u: Double, windows: (Int) -> WebWindow?) {
        val a = spin(if (u >= 0) t - u + 0.35 * (1 - Math.exp(-u * 3)) else t); val cy = cos(yaw); val sy = sin(yaw)
        for (i in 0 until N) {
            normal(i, a); val x = n[0] * cy + n[2] * sy; val z = n[2] * cy - n[0] * sy; val y = n[1]; val o = i * 3
            // Here: from all around, one after the other, on a curve
            val late = 0.15 + (i * 0.618034) % 1.0 * 1.1; val k = ease((t - late) / 1.7); val r = radius * (1 + 7.5 * (1 - k)); val turnIn = (1 - k) * 1.3; val ct = cos(turnIn); val st = sin(turnIn)
            val x2 = x * ct + z * st; val z2 = z * ct - x * st
            at[o] = middle[0] + x2 * r; at[o + 1] = middle[1] + y * r; at[o + 2] = middle[2] + z2 * r
            Quat.axis(0.0, 1.0, 0.0, atan2(x2, z2), turn[i]); Quat.axis(1.0, 0.0, 0.0, -asin(y.coerceIn(-1.0, 1.0)), q); Quat.mul(turn[i], q, turn[i])
            halfW[i] = radius * WIDE; halfH[i] = halfW[i] * 9 / 16; show[i] = k; grown[i] = 0.0
            if (u >= 0) {
                val c = chosen.indexOf(i); val w = if (c >= 0) windows(c) else null
                if (w != null) {
                    val e = ease((u - 0.12 * c) / FLY); val up = sin(e * PI) * 0.12
                    for (m in 0..2) at[o + m] += (w.middle[m] * 0.995 - at[o + m]) * e
                    at[o + 1] += up; Quat.slerp(turn[i], w.turn, e, q); q.copyInto(turn[i])
                    // (a window is bent around you, the screen is flat: so it has to be a little wider to cover it)
                    val full = w.scale * WebWindow.W / 2; val high = halfH[i]; halfW[i] += (w.far * tan(full / w.far) - halfW[i]) * e; halfH[i] = high + (full * 9 / 16 - high) * e; grown[i] = e; show[i] = k * (1 - ease((u - 0.12 * c - FLY - 0.1) / 0.4))
                } else {
                    val e = u * u * 2.6 + u * 0.5; val f = 1 + (i * 0.37) % 1.0 * 0.8
                    // (outwards, and towards you: past your ears, never into your eyes)
                    val side = maxOf(0.45, sqrt(n[0] * n[0] + n[1] * n[1])); val m = sqrt(middle[0] * middle[0] + middle[1] * middle[1] + middle[2] * middle[2])
                    at[o] += (x / side * 1.1 - middle[0] / m * 0.9) * e * f; at[o + 1] += y / side * 0.9 * e * f; at[o + 2] += (z / side * 0.35 - middle[2] / m * 0.9) * e * f
                    show[i] = k * (1 - ease(u / 1.35))
                }
            }
            away[i] = at[o] * at[o] + at[o + 1] * at[o + 1] + at[o + 2] * at[o + 2]
        }
        for (i in 1 until N) { val o = order[i]; var j = i - 1; while (j >= 0 && away[order[j]] < away[o]) { order[j + 1] = order[j]; j-- }; order[j + 1] = o }
    }
    /** How much of the window itself is there: only once its screen has arrived, or one would see both. */
    fun window(c: Int, u: Double) = if (u < 0) 0.0 else ease((u - 0.12 * c - FLY + 0.1) / 0.3)

    companion object {
        const val N = 46; const val WIDE = 0.27; const val OPEN = 5.2; const val FLY = 1.25
        private val LC = cos(0.32); private val LS = sin(0.32)
        fun ease(x: Double): Double { val k = x.coerceIn(0.0, 1.0); return k * k * k * (k * (6 * k - 15) + 10) }
    }
}
