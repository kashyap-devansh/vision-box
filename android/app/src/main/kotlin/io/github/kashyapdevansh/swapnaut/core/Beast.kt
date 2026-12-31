package io.github.kashyapdevansh.swapnaut.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max

/* An animal as docs/app/places/pack.mjs wrote it: its bones, its points (for the graphics chip, 28 bytes each) and its movements,
   24 pictures a second. It looks along +z, its feet stand at y = 0. */
class Beast(file: ByteBuffer) {
    private class Clip(val long: Double, val frames: Int, val at: FloatArray)
    private val parent: IntArray; private val home: FloatArray; private val clips = HashMap<String, Clip>()
    val bones: Int; val low = FloatArray(3); val size = FloatArray(3)
    val points: Int; val corners: Int; val pointData: ByteBuffer; val cornerData: ByteBuffer
    /** What a movement is mixed with, for each bone: its own turn after it (x, y, z, w). */
    val turns: Array<DoubleArray>
    private val q: Array<DoubleArray>; private val t: Array<DoubleArray>; private val a = DoubleArray(4); private val b = DoubleArray(4); private val m = DoubleArray(3); private val n = DoubleArray(3)

    init {
        val f = file.duplicate().order(ByteOrder.LITTLE_ENDIAN); require(f.int == 0x31545342) { "not an animal" }
        bones = f.int; parent = IntArray(bones); home = FloatArray(bones * 3); for (i in 0 until bones) { parent[i] = f.int; repeat(7) { f.float }; for (k in 0..2) home[i * 3 + k] = f.float }
        for (k in 0..2) low[k] = f.float; for (k in 0..2) size[k] = f.float - low[k]
        points = f.int; corners = f.int
        fun part(bytes: Int): ByteBuffer { val p = f.duplicate(); p.limit(f.position() + bytes); val s = p.slice().order(ByteOrder.LITTLE_ENDIAN); f.position(f.position() + bytes); return s }
        pointData = part(points * 28); cornerData = part(corners * 4)
        repeat(f.int) { val name = ByteArray(12).also { f.get(it) }.toString(Charsets.US_ASCII).trimEnd('\u0000'); val long = f.float.toDouble(); val n = f.int; val d = FloatArray(n * bones * 7) { f.float }; clips[name] = Clip(long, n, d) }
        turns = Array(bones) { Quat.identity() }; q = Array(bones) { Quat.identity() }; t = Array(bones) { DoubleArray(3) }
    }
    fun long(clip: String) = clips[clip]?.long ?: 1.0

    /** Between two of a clip's pictures. at: seconds; it begins again at its end. */
    private fun read(c: Clip, at: Double, bone: Int, place: DoubleArray, turn: DoubleArray) {
        val x = ((at / c.long) % 1.0 + 1.0) % 1.0 * (c.frames - 1); val i = x.toInt().coerceAtMost(c.frames - 2); val k = x - i; val p = (i * bones + bone) * 7; val o = p + bones * 7; var d = 0.0
        for (j in 0..2) place[j] = c.at[p + j] * (1 - k) + c.at[o + j] * k; for (j in 3..6) d += c.at[p + j] * c.at[o + j]; val s = if (d < 0) -k else k
        for (j in 0..3) turn[j] = c.at[p + 3 + j] * (1 - k) + c.at[o + 3 + j] * s; Quat.normalize(turn)
    }
    /** A leg that stands where it's told to: ball: where the ball of the foot is (the animal's own directions, metres of its model); heel:
     *  how steeply the foot goes up from there; way: which way the toes point; tip, roll: how the toes lie. firm: 1: it carries, and may not give way. */
    class Leg(val thigh: Int) { val ball = DoubleArray(3); var heel = .45; var way = 0.0; var tip = 0.0; var roll = 0.0; var firm = 0.0; /** How far the ball is from where it was to be. */ var off = 0.0; /** How far the hips would have to sink for it to reach. */ var sink = 0.0 }
    /** If set, the legs do as they're told, and not as the movement has it. */
    var legs: List<Leg>? = null
    /** The body as a whole, moved (metres of its model). */
    val shift = DoubleArray(3)
    fun home(bone: Int, k: Int) = home[bone * 3 + k].toDouble()
    fun apart(i: Int, j: Int): Double { val x = home(i, 0) - home(j, 0); val y = home(i, 1) - home(j, 1); val z = home(i, 2) - home(j, 2); return kotlin.math.sqrt(x * x + y * y + z * z) }
    private val d0 = DoubleArray(3); private val d1 = DoubleArray(3); private val w = DoubleArray(4)
    /** The turn that takes the bone's own direction (in the plane of the leg) to d, the knee's axis to n. */
    private fun aim(from: Int, to: Int, dx: Double, dy: Double, dz: Double, nx: Double, ny: Double, nz: Double, out: DoubleArray) {
        val by = home(to, 1) - home(from, 1); val bz = home(to, 2) - home(from, 2); val l = kotlin.math.hypot(by, bz); val cy = by / l; val cz = bz / l
        // columns: X -> n, (0, cy, cz) -> d, the third across both
        val ex = ny * dz - nz * dy; val ey = nz * dx - nx * dz; val ez = nx * dy - ny * dx
        val m00 = nx; val m10 = ny; val m20 = nz; val m01 = dx * cy - ex * cz; val m11 = dy * cy - ey * cz; val m21 = dz * cy - ez * cz; val m02 = dx * cz + ex * cy; val m12 = dy * cz + ey * cy; val m22 = dz * cz + ez * cy
        val tr = m00 + m11 + m22
        if (tr > 0) { val s = kotlin.math.sqrt(tr + 1) * 2; out[3] = s / 4; out[0] = (m21 - m12) / s; out[1] = (m02 - m20) / s; out[2] = (m10 - m01) / s }
        else if (m00 > m11 && m00 > m22) { val s = kotlin.math.sqrt(1 + m00 - m11 - m22) * 2; out[3] = (m21 - m12) / s; out[0] = s / 4; out[1] = (m01 + m10) / s; out[2] = (m02 + m20) / s }
        else if (m11 > m22) { val s = kotlin.math.sqrt(1 + m11 - m00 - m22) * 2; out[3] = (m02 - m20) / s; out[0] = (m01 + m10) / s; out[1] = s / 4; out[2] = (m12 + m21) / s }
        else { val s = kotlin.math.sqrt(1 + m22 - m00 - m11) * 2; out[3] = (m10 - m01) / s; out[0] = (m02 + m20) / s; out[1] = (m12 + m21) / s; out[2] = s / 4 }
        Quat.normalize(out)
    }
    /** From where the hip is to where the foot is to be: the knee bends forward. */
    private fun stand(g: Leg) {
        val h = g.thigh; val hip = t[h]; val l1 = apart(h, h + 1); val l2 = apart(h + 1, h + 2); val l3 = apart(h + 2, h + 3); val far = (l1 + l2) * .995; val fx = kotlin.math.sin(g.way); val fz = kotlin.math.cos(g.way); var a = g.heel
        fun ankle() { val c = kotlin.math.cos(a) * l3; d0[0] = g.ball[0] - fx * c; d0[1] = g.ball[1] + kotlin.math.sin(a) * l3; d0[2] = g.ball[2] - fz * c; for (j in 0..2) d1[j] = d0[j] - hip[j] }
        fun len() = kotlin.math.sqrt(d1[0] * d1[0] + d1[1] * d1[1] + d1[2] * d1[2])
        ankle(); var l = len(); while (l > far && a < 1.5) { a += .02; ankle(); l = len() }
        g.sink = if (l > far) -d1[1] - kotlin.math.sqrt(max(0.0, far * far - d1[0] * d1[0] - d1[2] * d1[2])) else 0.0; val k = if (l > far) far / l else 1.0; for (j in 0..2) d1[j] *= k; l *= k; for (j in 0..2) d0[j] = hip[j] + d1[j]
        val x = d1[0] / l; val y = d1[1] / l; val z = d1[2] / l; var nx: Double; var ny: Double; var nz: Double
        // (forward across the leg: the knee's own axis)
        nx = 0.0 * z - fz * y; ny = fz * x - fx * z; nz = fx * y - 0.0 * x; val nl = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-9); nx /= nl; ny /= nl; nz /= nl
        val kx = y * nz - z * ny; val ky = z * nx - x * nz; val kz = x * ny - y * nx; val c = ((l1 * l1 + l * l - l2 * l2) / (2 * l1 * l)).coerceIn(-1.0, 1.0); val s = kotlin.math.sqrt(1 - c * c)
        val ax = x * c + kx * s; val ay = y * c + ky * s; val az = z * c + kz * s; aim(h, h + 1, ax, ay, az, nx, ny, nz, q[h]); val knee = t[h + 1]; knee[0] = hip[0] + ax * l1; knee[1] = hip[1] + ay * l1; knee[2] = hip[2] + az * l1
        aim(h + 1, h + 2, (d0[0] - knee[0]) / l2, (d0[1] - knee[1]) / l2, (d0[2] - knee[2]) / l2, nx, ny, nz, q[h + 1]); d0.copyInto(t[h + 2])
        val bx = g.ball[0] - d0[0]; val by = g.ball[1] - d0[1]; val bz = g.ball[2] - d0[2]; val bl = kotlin.math.sqrt(bx * bx + by * by + bz * bz); aim(h + 2, h + 3, bx / bl, by / bl, bz / bl, fz, 0.0, -fx, q[h + 2])
        for (j in 0..2) t[h + 3][j] = d0[j] + (g.ball[j] - d0[j]) * l3 / bl; g.off = kotlin.math.abs(bl - l3)
        Quat.axis(0.0, 1.0, 0.0, g.way, q[h + 3]); Quat.axis(1.0, 0.0, 0.0, g.tip, w); Quat.mul(q[h + 3], w, q[h + 3]); Quat.axis(0.0, 0.0, 1.0, g.roll, w); Quat.mul(q[h + 3], w, q[h + 3])
    }
    /** Each bone's three rows, for the graphics chip. two, mix: how far it's on its way into another movement. */
    fun pose(one: String, at: Double, two: String, at2: Double, mix: Double, out: FloatArray) {
        val c = clips[one] ?: clips.values.first(); val e = clips[two] ?: c
        for (i in 0 until bones) {
            val leg = legs?.firstOrNull { i in it.thigh..it.thigh + 3 }; if (leg != null && i > leg.thigh) continue
            read(c, at, i, t[i], a); if (mix > 0.001) { read(e, at2, i, n, b); for (j in 0..2) t[i][j] += (n[j] - t[i][j]) * mix; if (abs(a[0] * b[0] + a[1] * b[1] + a[2] * b[2] + a[3] * b[3]) > .99999) b.copyInto(a) else Quat.slerp(a, b, mix, a) }
            Quat.mul(a, turns[i], a); val p = parent[i]
            if (p < 0) { a.copyInto(q[i]); for (j in 0..2) t[i][j] += shift[j] } else { Quat.rotate(q[p], t[i][0], t[i][1], t[i][2], m); for (j in 0..2) t[i][j] = m[j] + t[p][j]; Quat.mul(q[p], a, q[i]) }
            if (leg != null) stand(leg)
        }
        for (i in 0 until bones) {
            for (col in 0..2) { Quat.rotate(q[i], if (col == 0) 1.0 else 0.0, if (col == 1) 1.0 else 0.0, if (col == 2) 1.0 else 0.0, m); for (row in 0..2) out[(i * 3 + row) * 4 + col] = m[row].toFloat() }
            Quat.rotate(q[i], home[i * 3].toDouble(), home[i * 3 + 1].toDouble(), home[i * 3 + 2].toDouble(), m); for (row in 0..2) out[(i * 3 + row) * 4 + 3] = (t[i][row] - m[row]).toFloat()
        }
    }
    /** Where a place on the animal (as it stands in the file) is after pose(), from its feet. */
    fun find(bone: Int, x: Double, y: Double, z: Double, out: DoubleArray) { Quat.rotate(q[bone], x - home[bone * 3], y - home[bone * 3 + 1], z - home[bone * 3 + 2], out); for (j in 0..2) out[j] += t[bone][j] }
}
