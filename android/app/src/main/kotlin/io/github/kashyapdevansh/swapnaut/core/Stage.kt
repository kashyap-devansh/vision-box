package io.github.kashyapdevansh.swapnaut.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/* The place you stand in, in metres from your eyes (x right, y up, z towards you), as docs/app/places/stage.py laid it out: the ground
   and how high it is anywhere, the ways the T. rex takes, trees, puddles, ferns, and all of it as shapes for the graphics chip. */
class Stage(file: ByteBuffer) {
    class Tree(val x: Double, val y: Double, val z: Double, val r: Double)
    class Puddle(val x: Double, val y: Double, val z: Double, val a: Double, val b: Double)
    /** For the graphics chip: points of 24 bytes, corners of 4. */
    class Shape(val points: ByteBuffer, val corners: ByteBuffer) { val count = corners.capacity() / 4 }
    private val n: Int; private val x0: Float; private val z0: Float; private val cell: Float; private val high: ShortArray
    val come: Path; val go: Path; /** So far along `come` it stops and looks for you. */ val stop: Double
    val trees: List<Tree>; val puddles: List<Puddle>; /** Six numbers each: x, y, z, turned, how large, which kind. */ val ferns: FloatArray; val shapes: List<Shape>

    init {
        val f = file.duplicate().order(ByteOrder.LITTLE_ENDIAN); require(f.int == 0x31475453) { "not a stage" }
        n = f.int; x0 = f.float; z0 = f.float; cell = f.float; high = ShortArray(n * n) { f.short }
        val ways = f.int; val at = f.int; val all = List(ways) { val k = f.int; Path(DoubleArray(k * 2) { f.float.toDouble() }) }; come = all[0]; go = all[1]; stop = come.long * at / (come.points - 1)
        trees = List(f.int) { Tree(f.float.toDouble(), f.float.toDouble(), f.float.toDouble(), f.float.toDouble()) }
        puddles = List(f.int) { Puddle(f.float.toDouble(), f.float.toDouble(), f.float.toDouble(), f.float.toDouble(), f.float.toDouble()) }
        ferns = FloatArray(f.int * 6) { f.float }
        fun part(bytes: Int): ByteBuffer { val p = f.duplicate(); p.limit(f.position() + bytes); val s = p.slice().order(ByteOrder.LITTLE_ENDIAN); f.position(f.position() + bytes); return s }
        shapes = List(f.int) { val v = f.int; val i = f.int; Shape(part(v * 24), part(i * 4)) }
    }
    /** How high the ground is there. The same numbers the drawn ground is made of. */
    fun height(x: Double, z: Double): Double {
        val u = ((x - x0) / cell).coerceIn(0.0, n - 1.001); val v = ((z - z0) / cell).coerceIn(0.0, n - 1.001); val i = u.toInt(); val j = v.toInt(); val a = u - i; val b = v - j; val p = j * n + i
        return ((high[p] * (1 - a) + high[p + 1] * a) * (1 - b) + (high[p + n] * (1 - a) + high[p + n + 1] * a) * b) / 1000
    }
    /** How steep it goes up in a direction (radians, 0 towards +z), over so many metres. */
    fun slope(x: Double, z: Double, turn: Double, over: Double) = (height(x + sin(turn) * over, z + cos(turn) * over) - height(x - sin(turn) * over, z - cos(turn) * over)) / (2 * over)
    /** Which puddle one stands in there. */
    fun puddle(x: Double, z: Double) = puddles.firstOrNull { val a = (x - it.x) / it.a; val b = (z - it.z) / it.b; a * a + b * b < 1.1 && height(x, z) < it.y + .03 }
    /** Is a hill before it? */
    fun covered(x: Double, y: Double, z: Double): Boolean { var t = .05; while (t < .985) { if (height(x * t, z * t) > y * t) return true; t += .01 }; return false }
    /** How much stands between your eyes and there: 0 nothing, 1 a hill or a thicket. */
    fun hidden(x: Double, y: Double, z: Double): Double {
        val d = hypot(x, z); var k = 0.0; var t = .06; while (t < .97) { val over = height(x * t, z * t) - y * t; if (over > 0) k = max(k, (over / (.5 + .04 * d)).coerceAtMost(1.0)); t += .03 }
        var trunks = 0.0; for (a in trees) { val s = (a.x * x + a.z * z) / (d * d + 1e-9); if (s in .04.. .97 && hypot(a.x - x * s, a.z - z * s) < a.r + .25) trunks += .16 }
        return max(k, trunks.coerceAtMost(.6)).coerceIn(0.0, 1.0)
    }
}

/** A way over the ground: points evenly spaced; s: metres along it. */
class Path(private val p: DoubleArray) {
    val points = p.size / 2; private val step: Double; val long: Double
    init { var l = 0.0; for (i in 1 until points) l += hypot(p[2 * i] - p[2 * i - 2], p[2 * i + 1] - p[2 * i - 1]); long = l; step = l / (points - 1) }
    private fun on(s: Double, k: Int): Double { val u = s / step; val i = u.toInt().coerceIn(0, points - 2); val f = u - i; return p[2 * i + k] + (p[2 * i + 2 + k] - p[2 * i + k]) * f }
    fun x(s: Double) = on(s, 0); fun z(s: Double) = on(s, 1)
    /** Which way it goes there: 0 towards +z, more: towards +x. */
    fun turn(s: Double, over: Double = .8) = atan2(x(s + over) - x(s - over), z(s + over) - z(s - over))
    fun near(x: Double, z: Double): Double { var d = 1e9; for (i in 0 until points) d = minOf(d, hypot(p[2 * i] - x, p[2 * i + 1] - z)); return d }
    companion object {
        /** A smooth way through a few places. */
        fun through(vararg at: Double): Path {
            val n = at.size / 2; val o = ArrayList<Double>(); fun q(i: Int, k: Int): Double = when { i < 0 -> 2 * at[k] - at[2 + k]; i >= n -> 2 * at[2 * n - 2 + k] - at[2 * n - 4 + k]; else -> at[2 * i + k] }
            for (i in 0 until n - 1) for (j in 0 until 24) { val t = j / 24.0; for (k in 0..1) { val a = q(i - 1, k); val b = q(i, k); val c = q(i + 1, k); val d = q(i + 2, k); o.add(.5 * (2 * b + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t * t * t)) } }
            o.add(at[2 * n - 2]); o.add(at[2 * n - 1]); val m = o.size / 2; val l = DoubleArray(m); for (i in 1 until m) l[i] = l[i - 1] + hypot(o[2 * i] - o[2 * i - 2], o[2 * i + 1] - o[2 * i - 1])
            val k = max(2, (l[m - 1] / .25).toInt()); val r = DoubleArray(k * 2 + 2); var i = 1; for (j in 0..k) { val s = l[m - 1] * j / k; while (i < m - 1 && l[i] < s) i++; val f = (s - l[i - 1]) / max(1e-9, l[i] - l[i - 1]); for (c in 0..1) r[2 * j + c] = o[2 * i - 2 + c] + (o[2 * i + c] - o[2 * i - 2 + c]) * f }; return Path(r)
        }
    }
}

/** A place in space, for sums. */
internal fun long(x: Double, y: Double, z: Double) = sqrt(x * x + y * y + z * z)
