package io.github.kashyapdevansh.swapnaut.render

import android.content.res.AssetManager
import android.opengl.GLES30.*
import android.util.Log
import io.github.kashyapdevansh.swapnaut.core.Beast
import io.github.kashyapdevansh.swapnaut.core.Dinosaurs
import io.github.kashyapdevansh.swapnaut.core.Projection
import io.github.kashyapdevansh.swapnaut.core.Quat
import io.github.kashyapdevansh.swapnaut.core.Stage
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The dinosaur world: its files (read beside the drawing), and one eye's picture of it. All else on the drawing thread. */
class PlaceDrawing(private val files: AssetManager, private val square: Mesh) {
    private class Skin(val color: ByteBuffer, val bump: ByteBuffer)
    private class Loaded(val ground: List<ByteBuffer>, val scales: ByteBuffer, val pano: ByteBuffer, val dist: ByteBuffer, val beasts: List<Beast>, val skins: List<Skin>)
    private val came = AtomicReference<Loaded?>(); @Volatile var failed = false; private set
    private var loaded: Loaded? = null; private val jobs = ArrayDeque<() -> Unit>()
    private var pano = 0; private var dist = 0; private var scales = 0; private val color = IntArray(3); private val bump = IntArray(3); private val shape = IntArray(3); private val buffers = IntArray(6)
    private val ground = IntArray(8); private var forms = IntArray(0); private var formBuffers = IntArray(0); private var formCorners = IntArray(0); private var formTimes = IntArray(0); private val none = IntArray(1); private val shade = IntArray(1); private var shadeMap = 0; private val lines = IntArray(1); private val lineData = IntArray(1)
    /** The way, the feet's places, how fast: drawn over it all (a test). */
    var debug = false
    /** A test of what costs what: parts left out (1 trunks, 2 ground, 4 ferns, 8 rain, 16 what's far off, 32 animals, 64 shadows). */
    var without = 0
    /** Everything is on the graphics chip. */
    val ready get() = loaded != null && jobs.isEmpty()
    var stage: Stage? = null; private set
    val shapes get() = loaded!!.beasts
    private val look = Program(FLAT, PlaceLook.PLACE); private val beast = Program(PlaceLook.BEAST_V, PlaceLook.BEAST); private val first = Program(PlaceLook.BEAST_V, PlaceLook.BEAST_FIRST); private val floor = Program(PlaceLook.SOLID_V, PlaceLook.GROUND); private val bark = Program(PlaceLook.SOLID_V, PlaceLook.BARK); private val fern = Program(PlaceLook.FERN_V, PlaceLook.FERN); private val rain = Program(PlaceLook.RAIN_V, PlaceLook.RAIN); private val bits = Program(PlaceLook.BITS_V, PlaceLook.BITS); private val line = Program(PlaceLook.LINE_V, PlaceLook.LINE)
    private val feet = FloatArray(8); private val prints = FloatArray(32); private val deep = FloatArray(16); private val ys = FloatArray(8); private val wet = FloatArray(8); private val waves = FloatArray(16); private val press = FloatArray(24); private val drool = FloatArray(12); private val sun = FloatArray(16); private val sunHalf = FloatArray(16); private val at = DoubleArray(3); private val put = FloatArray(16); private val to = FloatArray(9); private val tmp = DoubleArray(3); private val rel = Quat.identity(); private val eye = DoubleArray(3); private val m = FloatArray(16)

    init {
        Thread({
            try {
                fun all(n: String): ByteBuffer = files.open("places/$n").use { s -> val a = s.readBytes(); ByteBuffer.allocateDirect(a.size).order(ByteOrder.LITTLE_ENDIAN).also { it.put(a); it.rewind() } }
                val d = all("forest.dist"); stage = Stage(all("stage.bin"))
                came.set(Loaded(GROUND.map { all("$it.astm") }, all("scales.astm"), all("forest.astm"), d, NAMES.map { Beast(all("$it.bin")) }, NAMES.map { Skin(all("${it}_c.astm"), all("${it}_n.astm")) }))
            } catch (e: IOException) { Log.w("Swapnaut", "Place", e); failed = true } catch (e: OutOfMemoryError) { Log.w("Swapnaut", "Place", e); failed = true }
        }, "place").start()
    }
    /** Every frame while it's wanted: a little of what came goes to the graphics chip, so nothing stands still. */
    fun prepare() {
        came.getAndSet(null)?.let { l -> loaded = l
            jobs.add { dist = newTexture(GL_TEXTURE_2D); wrap(); glPixelStorei(GL_UNPACK_ALIGNMENT, 1); glTexImage2D(GL_TEXTURE_2D, 0, GL_R8, 2048, 1024, 0, GL_RED, GL_UNSIGNED_BYTE, l.dist); glPixelStorei(GL_UNPACK_ALIGNMENT, 4) }
            scales = texture(l.scales); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT); glTexParameterf(GL_TEXTURE_2D, 0x84FE, 4f)      // (seen at a slant too)
            pano = texture(l.pano); for (i in 0..2) { color[i] = texture(l.skins[i].color); bump[i] = texture(l.skins[i].bump); jobs.add { mesh(i, l.beasts[i]) } }
            l.ground.forEachIndexed { i, b -> ground[i] = texture(b); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_REPEAT); if (i < 4) glTexParameterf(GL_TEXTURE_2D, 0x84FE, 2f) }; val st = stage!!; val n = st.shapes.size; forms = IntArray(n); formBuffers = IntArray(n * 3); formCorners = IntArray(n); formTimes = IntArray(n); for (i in 0 until n) jobs.add { form(st, i) }; jobs.add { dark() }
        }
        jobs.removeFirstOrNull()?.invoke()
    }
    private fun wrap() = glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_REPEAT)
    private fun texture(b: ByteBuffer): Int {
        b.position(4); val x = b.int; b.int; val n = b.int; val kind = if (x == 6) 0x93B4 else 0x93B2; val t = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); wrap(); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAX_LEVEL, n - 1); val w = b.int; val h = b.int; b.position(b.position() - 8); glTexStorage2D(GL_TEXTURE_2D, n, kind, w, h)
        for (i in 0 until n) { val lw = b.int; val lh = b.int; val size = b.int; val d = b.duplicate(); d.limit(b.position() + size); val part = d.slice(); b.position(b.position() + size); jobs.add { glBindTexture(GL_TEXTURE_2D, t); glCompressedTexSubImage2D(GL_TEXTURE_2D, i, 0, 0, lw, lh, kind, size, part) } }
        return t
    }
    private fun mesh(i: Int, b: Beast) {
        glGenVertexArrays(1, shape, i); glGenBuffers(2, buffers, i * 2); glBindVertexArray(shape[i]); glBindBuffer(GL_ARRAY_BUFFER, buffers[i * 2]); glBufferData(GL_ARRAY_BUFFER, b.pointData.capacity(), b.pointData, GL_STATIC_DRAW); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[i * 2 + 1]); glBufferData(GL_ELEMENT_ARRAY_BUFFER, b.cornerData.capacity(), b.cornerData, GL_STATIC_DRAW)
        fun part(n: Int, k: Int, kind: Int, at: Int) { glEnableVertexAttribArray(n); glVertexAttribPointer(n, k, kind, true, 28, at) }
        part(0, 3, GL_UNSIGNED_SHORT, 0); part(1, 3, GL_BYTE, 8); part(2, 2, GL_UNSIGNED_SHORT, 12); glEnableVertexAttribArray(3); glVertexAttribIPointer(3, 4, GL_UNSIGNED_BYTE, 28, 16); part(4, 4, GL_UNSIGNED_BYTE, 20); part(5, 4, GL_UNSIGNED_BYTE, 24)
        glBindVertexArray(0); glBindBuffer(GL_ARRAY_BUFFER, 0)
    }

    /** The ground, the trunks, and each kind of fern with all its places. */
    private fun form(st: Stage, i: Int) {
        val s = st.shapes[i]; glGenVertexArrays(1, forms, i); glGenBuffers(3, formBuffers, i * 3); glBindVertexArray(forms[i]); glBindBuffer(GL_ARRAY_BUFFER, formBuffers[i * 3]); glBufferData(GL_ARRAY_BUFFER, s.points.capacity(), s.points, GL_STATIC_DRAW); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, formBuffers[i * 3 + 1]); glBufferData(GL_ELEMENT_ARRAY_BUFFER, s.corners.capacity(), s.corners, GL_STATIC_DRAW); formCorners[i] = s.count
        fun part(n: Int, k: Int, kind: Int, even: Boolean, at: Int) { glEnableVertexAttribArray(n); glVertexAttribPointer(n, k, kind, even, 24, at) }
        part(0, 3, GL_FLOAT, false, 0); part(1, 3, GL_BYTE, true, 12); part(2, 2, GL_SHORT, false, 16); part(3, 4, GL_UNSIGNED_BYTE, true, 20)
        if (i > 1) {
            val a = (0 until st.ferns.size / 6).filter { st.ferns[it * 6 + 5].toInt() == i - 2 }; val b = ByteBuffer.allocateDirect(a.size * 24).order(ByteOrder.nativeOrder()); val f = b.asFloatBuffer(); for (k in a) f.put(st.ferns, k * 6, 6); formTimes[i] = a.size
            glBindBuffer(GL_ARRAY_BUFFER, formBuffers[i * 3 + 2]); glBufferData(GL_ARRAY_BUFFER, a.size * 24, b, GL_STATIC_DRAW); part(4, 4, GL_FLOAT, false, 0); part(5, 2, GL_FLOAT, false, 16); glVertexAttribDivisor(4, 1); glVertexAttribDivisor(5, 1)
        }
        glBindVertexArray(0); glBindBuffer(GL_ARRAY_BUFFER, 0)
    }
    /** What the moon sees of the T. rex: how far its light gets. */
    private fun dark() {
        glGenVertexArrays(1, none, 0); glGenVertexArrays(1, lines, 0); glGenBuffers(1, lineData, 0); shadeMap = newTexture(GL_TEXTURE_2D); glTexStorage2D(GL_TEXTURE_2D, 1, GL_DEPTH_COMPONENT16, SHADE, SHADE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL)
        val was = IntArray(1); glGetIntegerv(GL_FRAMEBUFFER_BINDING, was, 0); glGenFramebuffers(1, shade, 0); glBindFramebuffer(GL_FRAMEBUFFER, shade[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, shadeMap, 0); glBindFramebuffer(GL_FRAMEBUFFER, was[0])
    }
    private fun common(p: Program, w: Dinosaurs, show: Float) {
        glUseProgram(p.id); glUniform1i(p["pano"], 0); glUniform1i(p["dark"], 1); glUniform1i(p["mud"], 2); glUniform1i(p["mudN"], 3); glUniform1i(p["floor_"], 5); glUniform1i(p["floorN"], 6); glUniform1i(p["dist"], 7); glUniform1f(p["time"], (w.time % 3600).toFloat()); glUniform1f(p["flash"], w.flash.toFloat()); glUniform3f(p["bolt"], sin(w.bolt).toFloat(), 0f, -kotlin.math.cos(w.bolt).toFloat())
        glUniform3f(p["eye"], eye[0].toFloat(), eye[1].toFloat(), eye[2].toFloat()); glUniform1f(p["show"], show); glUniformMatrix4fv(p["m"], 1, false, m, 0); glUniformMatrix4fv(p["sun"], 1, false, sunHalf, 0); glUniform4fv(p["feet[0]"], 2, feet, 0); glUniform4fv(p["prints[0]"], 8, prints, 0); glUniform2fv(p["deep[0]"], 8, deep, 0); glUniform4fv(p["waves[0]"], 4, waves, 0); glUniform4fv(p["press[0]"], 6, press, 0)
    }
    private fun bind(unit: Int, t: Int) { glActiveTexture(GL_TEXTURE0 + unit); glBindTexture(GL_TEXTURE_2D, t) }
    private fun body(p: Program, w: Dinosaurs, x: Dinosaurs.Animal, full: Boolean) {
        val k = x.kind.ordinal; val s = loaded!!.beasts[k]; val z = x.k.toFloat(); val cos = kotlin.math.cos(x.turn).toFloat(); val sin = sin(x.turn).toFloat(); put.fill(0f); put[0] = cos * z; put[2] = -sin * z; put[5] = z; put[8] = sin * z; put[10] = cos * z; put[12] = x.x.toFloat(); put[13] = x.y.toFloat(); put[14] = x.z.toFloat(); put[15] = 1f
        glUniformMatrix4fv(p["put"], 1, false, put, 0); glUniform4fv(p["bone[0]"], 72, x.bones, 0); glUniform3f(p["lo"], s.low[0], s.low[1], s.low[2]); glUniform3f(p["size"], s.size[0], s.size[1], s.size[2]); glUniform4f(p["life"], w.air.toFloat(), w.nose.toFloat(), w.throat.toFloat(), if (k == 0) 1f else 0f)
        if (full) { glUniform1f(p["grain"], GRAIN[k]); glUniform1f(p["wide"], if (k == 0) 1.3f else 1f); glUniform4f(p["eyes"], .34f, 5.42f, 4.78f, if (k == 0) .095f else 0f); glUniform3f(p["look"], w.legs.eye.toFloat(), 0f, w.lid.toFloat()); bind(2, color[k]); bind(3, bump[k]) }
        glBindVertexArray(shape[k]); glDrawElements(GL_TRIANGLES, s.corners, GL_UNSIGNED_INT, 0)
    }
    /** Before the eyes: how everybody stands now. */
    fun pose(w: Dinosaurs) {
        if (!ready) return; val st = stage!!; val here = w.rex.here; feet.fill(0f); prints.fill(0f); deep.fill(0f); ys.fill(-99f); wet.fill(0f); waves.fill(0f); press.fill(0f); drool.fill(0f); feet[1] = 99f; feet[3] = 1f; feet[5] = 99f; feet[7] = 1f
        w.prints.toList().takeLast(8).forEachIndexed { i, q -> prints[i * 4] = q.x.toFloat(); prints[i * 4 + 1] = q.z.toFloat(); prints[i * 4 + 2] = q.way.toFloat(); prints[i * 4 + 3] = (w.time - q.at).toFloat(); deep[i * 2] = (min(1.3, q.hard) * (if (q.on == 1) .55 else 1.0)).toFloat(); deep[i * 2 + 1] = q.large.toFloat(); ys[i] = q.y.toFloat(); wet[i] = if (q.on == 2) 1f else 0f }
        w.prints.filter { it.large > 1.28 }.takeLast(4).forEachIndexed { i, q -> waves[i * 4] = q.x.toFloat(); waves[i * 4 + 1] = q.z.toFloat(); waves[i * 4 + 2] = (w.time - q.at).toFloat(); waves[i * 4 + 3] = (min(1.2, q.hard) * exp(-hypot(q.x, q.z) / 16) + (if (q.on == 2) .6 else 0.0)).toFloat() }
        if (here) w.legs.feet.forEachIndexed { i, q -> val h = (q.y - st.height(q.x, q.z)).toFloat(); feet[i * 4] = q.x.toFloat(); feet[i * 4 + 1] = h; feet[i * 4 + 2] = q.z.toFloat(); feet[i * 4 + 3] = Dinosaurs.BIG.toFloat(); press[i * 4] = q.x.toFloat(); press[i * 4 + 1] = q.z.toFloat(); press[i * 4 + 2] = 1.5f; press[i * 4 + 3] = max(0f, 1 - h * 1.1f) }
        w.raptors.filter { it.here }.forEachIndexed { i, r -> press[8 + i * 4] = r.x.toFloat(); press[9 + i * 4] = r.z.toFloat(); press[10 + i * 4] = .6f; press[11 + i * 4] = .7f }
        if (here) for (i in 0..2) { w.legs.find(4, TEETH[i * 2], 4.42, TEETH[i * 2 + 1], at); val t = (w.time * .23 + i * .37) % 1; for (j in 0..2) drool[i * 4 + j] = at[j].toFloat(); drool[i * 4 + 3] = if (t < .7) (.30 * t * t + .03).toFloat() else 0f }
        // The light's own picture of the T. rex: 26 m wide about it
        val r = w.rex; val cx = r.x + sin(r.turn) * 1.2; val cy = if (here) r.y + 3.4 else -99.0; val cz = r.z + kotlin.math.cos(r.turn) * 1.2; val hl = hypot(L[0], L[2]); val rx = L[2] / hl; val rz = -L[0] / hl; val rows = arrayOf(doubleArrayOf(rx, 0.0, rz), doubleArrayOf(L[1] * rz, L[2] * rx - L[0] * rz, -L[1] * rx), L)
        sun.fill(0f); for (i in 0..2) { val k = if (i == 2) -1 / 22.0 else 1 / 13.0; for (c in 0..2) sun[c * 4 + i] = (rows[i][c] * k).toFloat(); sun[12 + i] = (-(rows[i][0] * cx + rows[i][1] * cy + rows[i][2] * cz) * k).toFloat() }; sun[15] = 1f; for (c in 0..3) { for (i in 0..2) sunHalf[c * 4 + i] = sun[c * 4 + i] * .5f + (if (c == 3) .5f else 0f); sunHalf[c * 4 + 3] = sun[c * 4 + 3] }
        val was = IntArray(1); glGetIntegerv(GL_FRAMEBUFFER_BINDING, was, 0); glBindFramebuffer(GL_FRAMEBUFFER, shade[0]); glViewport(0, 0, SHADE, SHADE); glEnable(GL_DEPTH_TEST); glDepthMask(true); glDepthFunc(GL_LEQUAL); glDisable(GL_BLEND); glClear(GL_DEPTH_BUFFER_BIT)
        if (here && without and 64 == 0) { glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(1.5f, 3f); common(first, w, 1f); glUniformMatrix4fv(first["m"], 1, false, sun, 0); glUniform1f(first["sunny"], 1f); body(first, w, r, false); glDisable(GL_POLYGON_OFFSET_FILL) }
        glBindVertexArray(0); glDisable(GL_DEPTH_TEST); glDepthFunc(GL_LESS); glBindFramebuffer(GL_FRAMEBUFFER, was[0])
    }
    /** land: how the place is turned in your room; now: the head; from: this eye, from the middle (m). A depth buffer is needed. */
    fun draw(w: Dinosaurs, land: DoubleArray, now: DoubleArray, from: DoubleArray, tanX: Double, tanY: Double, show: Double, fine: Float) {
        if (!ready || show < .003) return; val k = show.toFloat()
        Quat.between(land, now, rel); Projection.turn(rel, tmp, to); rel[0] = -land[0]; rel[1] = -land[1]; rel[2] = -land[2]; rel[3] = land[3]; Quat.rotate(rel, from[0], from[1], from[2], eye)
        Quat.between(now, land, rel); val back = Quat.identity(); back[0] = -now[0]; back[1] = -now[1]; back[2] = -now[2]; back[3] = now[3]; Quat.rotate(back, -from[0], -from[1], -from[2], tmp); val a = tmp[0]; val b = tmp[1]; val c = tmp[2]; Projection.space(tanX, tanY, rel, a, b, c, tmp, m)
        glEnable(GL_DEPTH_TEST); glDepthMask(true); glDepthFunc(GL_LEQUAL); glClear(GL_DEPTH_BUFFER_BIT); if (k > .995f) glDisable(GL_BLEND) else glEnable(GL_BLEND)
        bind(0, pano); bind(1, shadeMap); bind(4, scales); bind(5, ground[2]); bind(6, ground[3]); bind(7, dist)
        // First only where the animals are, then their skin, the trunks, the ground, the ferns, and last what's far off: nothing is worked out that's hidden
        val any = without and 32 == 0 && w.all.any { it.here }
        if (any) {
            glColorMask(false, false, false, false); common(first, w, k); glUniform1f(first["sunny"], 0f); for (x in w.all) if (x.here) body(first, w, x, false); glColorMask(true, true, true, true)
            common(beast, w, k); glUniform1f(beast["sunny"], 0f); glUniform1i(beast["skin"], 2); glUniform1i(beast["bump"], 3); glUniform1i(beast["scales"], 4); for (x in w.all) if (x.here) body(beast, w, x, true)
        }
        if (without and 1 == 0) { common(bark, w, k); bind(2, ground[4]); bind(3, ground[5]); form(1) }
        if (without and 4 == 0) { common(fern, w, k); bind(2, ground[6]); bind(3, ground[7]); for (i in 2 until forms.size) form(i) }
        if (without and 2 == 0) { common(floor, w, k); bind(2, ground[0]); bind(3, ground[1]); form(0) }
        glBindVertexArray(0); common(look, w, k); glUniformMatrix3fv(look["to"], 1, false, to, 0); glUniform2f(look["reach"], tanX.toFloat(), tanY.toFloat()); glUniform1f(look["fine"], fine); if (without and 16 == 0) square.draw()
        // What falls, flies and drips
        glEnable(GL_BLEND); glDepthMask(false); glBindVertexArray(none[0]); common(rain, w, k); if (without and 8 == 0) glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, 1100)
        common(bits, w, k); glUniform1fv(bits["ys[0]"], 8, ys, 0); glUniform1fv(bits["wet[0]"], 8, wet, 0); val q = w.mouth; val t = w.chest; val l = max(.01, sqrt((q[0] - t[0]) * (q[0] - t[0]) + (q[1] - t[1]) * (q[1] - t[1]) + (q[2] - t[2]) * (q[2] - t[2]))); glUniform3f(bits["mouth"], q[0].toFloat(), q[1].toFloat(), q[2].toFloat()); glUniform3f(bits["blow"], ((q[0] - t[0]) / l).toFloat(), ((q[1] - t[1]) / l).toFloat(), ((q[2] - t[2]) / l).toFloat()); glUniform2f(bits["puff"], (w.time - w.puff).toFloat(), w.puffed.toFloat()); glUniform4fv(bits["drool[0]"], 3, drool, 0)
        if (w.prints.isNotEmpty() && w.time - w.prints.last().at < 1) { glUniform1i(bits["kind"], 0); glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, 176) }; if (w.rex.here) for ((i, n) in listOf(1 to 7, 2 to 3)) { glUniform1i(bits["kind"], i); glDrawArraysInstanced(GL_TRIANGLE_STRIP, 0, 4, n) }
        glDisable(GL_DEPTH_TEST); if (debug) lines(w)
        glBindVertexArray(0); glActiveTexture(GL_TEXTURE0); glDepthFunc(GL_LESS); glDepthMask(true); glEnable(GL_BLEND)
    }
    private fun form(i: Int) { glBindVertexArray(forms[i]); if (i > 1) glDrawElementsInstanced(GL_TRIANGLES, formCorners[i], GL_UNSIGNED_INT, 0, formTimes[i]) else glDrawElements(GL_TRIANGLES, formCorners[i], GL_UNSIGNED_INT, 0) }
    /** A test: its ways (red: coming, blue: going), each foot (green: stands, yellow: in the air; white: where it came down), how fast it goes, and where steps were heard. */
    private fun lines(w: Dinosaurs) {
        val st = stage!!; val d = ArrayList<Float>(); fun to(ax: Double, ay: Double, az: Double, bx: Double, by: Double, bz: Double, r: Float, g: Float, b: Float) { for (v in listOf(ax, ay, az)) d.add(v.toFloat()); d.add(r); d.add(g); d.add(b); for (v in listOf(bx, by, bz)) d.add(v.toFloat()); d.add(r); d.add(g); d.add(b) }
        for ((i, p) in listOf(st.come, st.go).withIndex()) { var s = 0.0; while (s < p.long - .6) { val x = p.x(s); val z = p.z(s); val u = p.x(s + .6); val v = p.z(s + .6); to(x, st.height(x, z) + .06, z, u, st.height(u, v) + .06, v, if (i == 0) 1f else .2f, .4f, if (i == 0) .2f else 1f); s += .6 } }
        if (w.rex.here) { for (f in w.legs.feet) { val y = st.height(f.x, f.z) + .05; val r = if (f.down) .1f else 1f; to(f.x - .5, y, f.z, f.x + .5, y, f.z, r, 1f, .1f); to(f.x, y, f.z - .5, f.x, y, f.z + .5, r, 1f, .1f); to(f.x, y, f.z, f.x, f.y + 1.6, f.z, r, 1f, .1f); to(f.atX, y, f.atZ, f.atX, y + .9, f.atZ, 1f, 1f, 1f) }; val l = w.legs; to(l.x, l.y + 4, l.z, l.x + sin(l.turn) * l.v, l.y + 4, l.z + kotlin.math.cos(l.turn) * l.v, 1f, .2f, 1f) }
        for (q in w.prints) to(q.x, q.y, q.z, q.x, q.y + .5 * q.hard, q.z, 0f, .8f, 1f)
        val b = ByteBuffer.allocateDirect(d.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer(); for (v in d) b.put(v); b.rewind(); common(line, w, 1f); glBindVertexArray(lines[0]); glBindBuffer(GL_ARRAY_BUFFER, lineData[0]); glBufferData(GL_ARRAY_BUFFER, d.size * 4, b, GL_STREAM_DRAW); glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 24, 0); glEnableVertexAttribArray(1); glVertexAttribPointer(1, 3, GL_FLOAT, false, 24, 12); glDrawArrays(GL_LINES, 0, d.size / 6); glBindBuffer(GL_ARRAY_BUFFER, 0)
    }
    fun close() {
        glDeleteTextures(18, intArrayOf(pano, dist, scales, shadeMap) + color + bump + ground, 0); glDeleteVertexArrays(3, shape, 0); glDeleteBuffers(6, buffers, 0); if (forms.isNotEmpty()) { glDeleteVertexArrays(forms.size, forms, 0); glDeleteBuffers(formBuffers.size, formBuffers, 0) }; glDeleteVertexArrays(1, none, 0); glDeleteVertexArrays(1, lines, 0); glDeleteBuffers(1, lineData, 0); glDeleteFramebuffers(1, shade, 0)
        for (p in listOf(look, beast, first, floor, bark, fern, rain, bits, line)) glDeleteProgram(p.id); loaded = null; jobs.clear()
    }

    companion object {
        /** In the order of Dinosaurs.Kind. */
        private val NAMES = listOf("rex", "raptor", "brachio"); private val GROUND = listOf("mud_c", "mud_n", "litter_c", "litter_n", "bark_c", "bark_n", "fern_c", "fern_n"); private const val SHADE = 1024
        /** Where the moon is (as PlaceLook.LIGHT has it); teeth that drip (x, z). */
        private val L = doubleArrayOf(-.5497, .6996, .4567); private val TEETH = doubleArrayOf(.42, 5.2, -.36, 5.5, .20, 5.9)
        /** How fine their scales are. */
        private val GRAIN = floatArrayOf(1f, 3.2f, .7f)
        private const val FLAT = "#version 300 es\nlayout(location = 0) in vec2 a; out vec2 v; void main() { v = a * .5 + .5; gl_Position = vec4(a, 1., 1.); }"
        fun possible() = glGetString(GL_EXTENSIONS)?.contains("texture_compression_astc_ldr") == true
    }
}
