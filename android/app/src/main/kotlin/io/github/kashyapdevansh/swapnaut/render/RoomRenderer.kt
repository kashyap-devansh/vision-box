package io.github.kashyapdevansh.swapnaut.render

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import android.os.SystemClock
import io.github.kashyapdevansh.swapnaut.core.Stroll
import io.github.kashyapdevansh.swapnaut.track.RoomTrack
import io.github.kashyapdevansh.swapnaut.core.App
import io.github.kashyapdevansh.swapnaut.core.Booth
import io.github.kashyapdevansh.swapnaut.core.CameraAngle
import io.github.kashyapdevansh.swapnaut.core.Cinema
import io.github.kashyapdevansh.swapnaut.core.Choice
import io.github.kashyapdevansh.swapnaut.core.Clock
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.Globe
import io.github.kashyapdevansh.swapnaut.core.Fit
import io.github.kashyapdevansh.swapnaut.core.Hand
import io.github.kashyapdevansh.swapnaut.core.HandLook
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.Cut
import io.github.kashyapdevansh.swapnaut.core.Lens
import io.github.kashyapdevansh.swapnaut.core.Dialer
import io.github.kashyapdevansh.swapnaut.core.Dinosaurs
import io.github.kashyapdevansh.swapnaut.core.Menu
import io.github.kashyapdevansh.swapnaut.core.Panel
import io.github.kashyapdevansh.swapnaut.core.Projection
import io.github.kashyapdevansh.swapnaut.core.Rest
import io.github.kashyapdevansh.swapnaut.core.Hall
import io.github.kashyapdevansh.swapnaut.core.Quat
import io.github.kashyapdevansh.swapnaut.core.Spring
import io.github.kashyapdevansh.swapnaut.core.ViewSetup
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import io.github.kashyapdevansh.swapnaut.core.Welcome
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/* Draws one frame: the scene for each eye into a texture, then both onto the screen, bent for the lenses and turned by how
   far the head went on in the meantime. All on the drawing thread; makes no new objects. */
class RoomRenderer(private val view: ViewSetup, private val angle: CameraAngle?, private val head: HeadTrack, private val desk: Desk, private val w: Int, private val h: Int, private val pattern: Boolean) {
    /** The camera writes into this. */
    val camera: SurfaceTexture
    private val cameraTexture = newTexture(GL_TEXTURE_EXTERNAL_OES)
    /** A window's website: it draws into `page`; from there it goes into an ordinary texture, with smaller copies. */
    inner class Layer {
        private val raw = newTexture(GL_TEXTURE_EXTERNAL_OES)
        val page = SurfaceTexture(raw).also { it.setDefaultBufferSize(WebWindow.W, WebWindow.H) }
        val texture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); val bar = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
        private val frame = IntArray(1)
        /** The website drew something new (set from outside). */
        val fresh = AtomicBoolean(false)
        var pages = 0L; private set
        var busy = true
        var barState = 0
        /** Half as wide as the glass a warning stands on (the thin style), 0: none. */
        var pill = 0f

        init {
            glBindTexture(GL_TEXTURE_2D, texture); glTexStorage2D(GL_TEXTURE_2D, 11, GL_RGBA8, WebWindow.W, WebWindow.H)
            glGenFramebuffers(1, frame, 0); glBindFramebuffer(GL_FRAMEBUFFER, frame[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
            glClearColor(.06f, .07f, .11f, 1f); glClear(GL_COLOR_BUFFER_BIT); glClearColor(0f, 0f, 0f, 1f); glGenerateMipmap(GL_TEXTURE_2D)
        }

        fun setBar(b: android.graphics.Bitmap) = upload(bar, b)

        /** Smaller copies too, so its letters don't flicker. */
        fun take() {
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_EXTERNAL_OES, raw); page.updateTexImage(); page.getTransformMatrix(uv2)
            glBindFramebuffer(GL_FRAMEBUFFER, frame[0]); glViewport(0, 0, WebWindow.W, WebWindow.H)
            // (once a page was made see-through, always: its next picture after a change of style comes a little later)
            if (thin) glassy = true; val copy = if (glassy) keyed else copy
            glUseProgram(copy.id); glUniform1i(copy["t"], 0); glUniformMatrix4fv(copy["m"], 1, false, same, 0); glUniformMatrix4fv(copy["uv"], 1, false, uv2, 0); if (glassy) glUniform2f(copy["dot_"], 1f / WebWindow.W, 1f / WebWindow.H); square.draw()
            glBindTexture(GL_TEXTURE_2D, texture); glGenerateMipmap(GL_TEXTURE_2D)
            pages++; allPages++
        }

        /** What it shows now, a quarter as wide: for the menu's big card. (Upside down, as OpenGL keeps it; it goes back in the same way.) Null: nothing yet. */
        fun still(): android.graphics.Bitmap? {
            if (pages == 0L) return null
            val w = WebWindow.W / 4; val h = WebWindow.H / 4; val f = IntArray(1); val b = java.nio.ByteBuffer.allocateDirect(w * h * 4)
            glGenFramebuffers(1, f, 0); glBindFramebuffer(GL_FRAMEBUFFER, f[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 2)
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, b); glBindFramebuffer(GL_FRAMEBUFFER, 0); glDeleteFramebuffers(1, f, 0)
            return android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888).also { it.copyPixelsFromBuffer(b) }
        }

        fun close() { page.release(); glDeleteTextures(3, intArrayOf(raw, texture, bar), 0); glDeleteFramebuffers(1, frame, 0) }
    }
    val layers = HashMap<Int, Layer>()
    /** A video straight from its player (see WindowLook.REELED). */
    inner class Moving {
        val raw = newTexture(GL_TEXTURE_EXTERNAL_OES); val page = SurfaceTexture(raw); val fresh = AtomicBoolean(false); val uv = FloatArray(16); var there = false; private set
        fun take() { glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_EXTERNAL_OES, raw); page.updateTexImage(); page.getTransformMatrix(uv); there = true }
        fun close() { page.release(); glDeleteTextures(1, intArrayOf(raw), 0) }
    }
    var moving: Moving? = null
    private val reelLook = Program(WindowLook.SHEET, WindowLook.REEL); private val join = Program(FLAT, WindowLook.JOIN); private val dome = Program(FLAT, WindowLook.DOME)
    /** The place all round you, while there is one; what goes on in it. */
    var place: PlaceDrawing? = null; var life: Dinosaurs? = null
    private val placed get() = if (place?.ready == true && life != null) (desk.place.x.coerceIn(0.0, 1.0) * (1 - desk.peek.x.coerceIn(0.0, 1.0))) else 0.0
    private fun drawPlace(fine: Float) { val p = place ?: return; val l = life ?: return; val k = placed * (1 - round); if (k < .003 || covered || dark > .999) return; p.draw(l, desk.land, now, eye, view.tanX, view.tanY, k, fine); glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, DEEP, 0) }
    private var joined = 0; private val joinFrame = IntArray(1); private val part = FloatArray(4); private val to = FloatArray(9)
    /** How much of the hall is there, and of a video all round you: neither while you look at your room. */
    private val dark get() = desk.cinema.dark * (1 - desk.peek.x.coerceIn(0.0, 1.0)); private val round get() = (desk.reel?.show?.x ?: 0.0).coerceIn(0.0, 1.0) * (1 - desk.peek.x.coerceIn(0.0, 1.0))
    /** What this window shows, as a picture: with a 3D video in it, as the left eye sees it. */
    private fun pageOf(w: WebWindow?): Int { val l = layers[w?.id ?: return nothing] ?: return nothing; return if (joined != 0 && desk.reel?.id == w.id && moving?.there == true) joined else l.texture }
    private fun reeled(with: Program, m: Moving, cut: Cut, right: Boolean, page: Int, film: Boolean) {
        glUniform1i(with["t"], 0); glUniform1i(with["film"], 1); glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_EXTERNAL_OES, m.raw); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, page)
        cut.part(right, part); glUniform4fv(with["part"], 1, part, 0); glUniformMatrix4fv(with["uv"], 1, false, m.uv, 0)
        val a = desk.reel?.wide ?: (16.0 / 9); val b = WebWindow.W.toDouble() / WebWindow.H; if (film) glUniform2f(with["fit"], minOf(1.0, a / b).toFloat(), minOf(1.0, b / a).toFloat()) else glUniform2f(with["fit"], 0f, 0f)
    }
    /** Every frame, before the eyes: the newest picture; and in the cinema one for its walls. */
    private fun reel() {
        val m = moving ?: return; val r = desk.reel; if (r == null) { m.close(); moving = null; return }
        val new = m.fresh.getAndSet(false); if (new) m.take(); if (!m.there || !desk.cinema.on || r.cut.around) return
        if (joined == 0) { joined = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); glBindTexture(GL_TEXTURE_2D, joined); glTexStorage2D(GL_TEXTURE_2D, 11, GL_RGBA8, WebWindow.W, WebWindow.H); glGenFramebuffers(1, joinFrame, 0); glBindFramebuffer(GL_FRAMEBUFFER, joinFrame[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, joined, 0) } else if (!new) return
        glBindFramebuffer(GL_FRAMEBUFFER, joinFrame[0]); glViewport(0, 0, WebWindow.W, WebWindow.H); glUseProgram(join.id); glUniformMatrix4fv(join["m"], 1, false, same, 0); reeled(join, m, r.cut, false, layers[r.id]?.texture ?: nothing, true); square.draw()
        glBindTexture(GL_TEXTURE_2D, joined); glGenerateMipmap(GL_TEXTURE_2D)
    }
    /** For the frosted glass: only its colours. */
    private fun drawPlaceFar() { if (placed < .003) return; darken(placed * .9) }
    private fun drawDome(right: Boolean) {
        val r = desk.reel ?: return; val m = moving ?: return; val k = round; if (k < .002 || covered) return; glEnable(GL_BLEND); if (!m.there) { darken(k); glDisable(GL_BLEND); return }
        glUseProgram(dome.id); glUniformMatrix4fv(dome["m"], 1, false, same, 0); reeled(dome, m, r.cut, right, nothing, true); Quat.between(r.turn, now, rel); Projection.turn(rel, tmp, to); glUniformMatrix3fv(dome["to"], 1, false, to, 0)
        glUniform2f(dome["reach"], view.tanX.toFloat(), view.tanY.toFloat()); glUniform1f(dome["halfway"], if (r.cut.shape == Cut.Shape.HALF) 1f else 0f); glUniform1f(dome["show"], k.toFloat()); square.draw(); glDisable(GL_BLEND)
    }
    /** The room once more, tiny: what shows through the frosted glass. */
    private val backTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val backFrame = IntArray(1); private val bh: Int
    private val sheet = strip(48)
    internal val square = Mesh(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f), shortArrayOf(0, 1, 2, 2, 1, 3), 2)
    private var screens = List(view.eyes) { view.mesh(it).let { m -> Mesh(m.vertices, m.indices, 2, 2) } }
    private val room = Program(FLAT, if (pattern) PATTERN else if (view.vr) ROOM_NEAR else ROOM)
    private val glow = Program(WindowLook.SHEET, WindowLook.GLOW); private val glass = Program(WindowLook.SHEET, WindowLook.GLASS)
    private val paper = Program(WindowLook.SHEET, WindowLook.PAGE); private val ring = Program(WindowLook.SHEET, WindowLook.RING)
    private val cardLook = Program(WindowLook.SHEET, WindowLook.CARD); private val ink = Program(WindowLook.SHEET, WindowLook.INK); private val dim = Program(FLAT, DIM)
    private val menuInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val stillTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private var haveStill = false
    fun setMenu(b: android.graphics.Bitmap) = upload(menuInk, b)
    /** An app's icon and name, by its id. */
    private val tiles = HashMap<String, Int>()
    fun forgetTiles() { val old = tiles.filterKeys { it.startsWith(App.OWN) }; tiles.keys.removeAll(old.keys); glDeleteTextures(old.size, old.values.toIntArray(), 0) }
    fun hasTile(id: String) = id in tiles
    fun setTile(id: String, b: android.graphics.Bitmap) = upload(tiles.getOrPut(id) { newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR) }, b)
    private val panelInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val restInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setPanel(b: android.graphics.Bitmap) = upload(panelInk, b)
    fun setRest(b: android.graphics.Bitmap) = upload(restInk, b)
    private val callInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setCall(b: android.graphics.Bitmap) = upload(callInk, b)
    private val dialInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setDial(b: android.graphics.Bitmap) = upload(dialInk, b)
    // (the thin style, see Settings.thin)
    private val keyed = Program(FLAT, WindowLook.KEYED); private var glassy = false; private val soften = Program(FLAT, WindowLook.SOFTEN); private val softTextures = IntArray(2) { newTexture(GL_TEXTURE_2D) }; private val softFrames = IntArray(2)
    private val blurred get() = if (thin) softTextures[1] else backTexture
    private val slim = Program(WindowLook.SHEET, WindowLook.SLIM); private val slab = Program(WindowLook.SHEET, WindowLook.SLAB); private val slate = Program(WindowLook.SHEET, WindowLook.SLATE); private val thin get() = chosen.thin
    private val board = Program(WindowLook.SHEET, WindowLook.BOARD); private val keysInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val topInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val hotInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setKeys(b: android.graphics.Bitmap) = upload(keysInk, b)
    fun setTop(b: android.graphics.Bitmap) = upload(topInk, b)
    fun setHot(b: android.graphics.Bitmap) = upload(hotInk, b)
    /** The last video, as still() gave it. */
    fun setStill(b: android.graphics.Bitmap) { upload(stillTexture, b); haveStill = true }
    private val copy = Program(FLAT, COPY)
    private val hallLook = Program(WindowLook.HALL_V, WindowLook.HALL); private val halo = Program(WindowLook.SHEET, WindowLook.HALO); private val swarm = Program(WindowLook.SWARM_V, WindowLook.SWARM); private val origin = DoubleArray(3)
    private val hallLight = IntArray(6) { newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR) }; private val waves = FloatArray(10); private val tops = FloatArray(8); private var hall: Mesh? = null
    /** The cinema's hall: its light (by its lamps; by the film's upper and lower half; its colours; how far everything is, point by point; what it's made of), and the same coarsely, for its shape (mm, HALL_W + 1 a row). Null: no more needed. */
    /** False: it's not all there, or didn't fit. What was there before stays if nothing was wrong with the new one's measure only. */
    fun setHall(light: List<android.graphics.Bitmap>, far: ShortArray?, flip: Boolean = false): Boolean {
        if (far != null && (light.size < hallLight.size || far.size != (HALL_W + 1) * (HALL_H + 1))) return false
        hall?.close(); hall = null; mirrored = flip; val side = if (flip) -1 else 1
        if (light.size < hallLight.size || far == null) { for (t in hallLight) { glBindTexture(GL_TEXTURE_2D, t); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, null) }; return true }
        while (glGetError() != GL_NO_ERROR) Unit; for (i in hallLight.indices) upload(hallLight[i], light[i])
        if (glGetError() != GL_NO_ERROR) return false
        val row = HALL_W + 1; val v = FloatArray(row * (HALL_H + 1) * 5); val i = IntArray(HALL_W * HALL_H * 6); var n = 0
        for (y in 0..HALL_H) for (x in 0..HALL_W) {
            // (finer in front, where you look: as in bake2.cpp)
            val s = 2.0 * x / HALL_W - 1; val t = 1 - 2.0 * y / HALL_H; val az = PI * (.55 * s + .45 * s * s * s); val el = PI / 2 * (.6 * t + .4 * t * t * t); val d = (far[y * row + x].toInt() and 0xffff) / 1000.0; val k = (y * row + x) * 5
            v[k] = (side * sin(az) * cos(el) * d).toFloat(); v[k + 1] = (sin(el) * d).toFloat(); v[k + 2] = (-cos(az) * cos(el) * d).toFloat(); v[k + 3] = x.toFloat() / HALL_W; v[k + 4] = y.toFloat() / HALL_H
        }
        for (y in 0 until HALL_H) for (x in 0 until HALL_W) { val a = y * row + x; for (c in intArrayOf(a, a + 1, a + row, a + row, a + 1, a + row + 1)) i[n++] = c }
        hall = Mesh(v, i, 3, 2); return true
    }
    private var mirrored = false
    /** The small halls in the cinema's controls: black, the way out, giant, biggest, red. Their light (from above, lamps, film, marks: those there are) and shape. */
    private class Small(val light: IntArray, val shape: Mesh, val rough: Mesh)
    private val small = arrayOfNulls<Small>(5)
    private fun small(h: Hall) = small[if (h === Hall.BLACK) 0 else if (h === Hall.RED) 4 else h.number]
    private fun measures(h: Hall) { glUniform3f(little["size"], h.small.toFloat(), h.chairX.toFloat(), h.chairZ.toFloat()); glUniform1f(little["pale"], if (h.number > 1) 1f else 0f) }
    private val little = Program(WindowLook.LITTLE_V, WindowLook.LITTLE); private val rim = Program(WindowLook.SHEET, WindowLook.RIM)
    private val nothing = newTexture(GL_TEXTURE_2D).also { glBindTexture(GL_TEXTURE_2D, it); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, java.nio.ByteBuffer.allocateDirect(4)) }
    fun setSmall(n: Int, light: List<android.graphics.Bitmap>, far: ShortArray?) {
        small[n]?.let { it.shape.close(); it.rough.close(); glDeleteTextures(it.light.size, it.light, 0) }; small[n] = null; if (far == null) return
        val row = SMALL_W + 1; val v = FloatArray(row * (SMALL_H + 1) * 5); var k = 0
        for (y in 0..SMALL_H) for (x in 0..SMALL_W) {
            val d = (far[y * row + x].toInt() and 0xffff) / 10000.0; val s = x.toDouble() / SMALL_W; val t = y.toDouble() / SMALL_H; val i = 2 * s - 1; val j = 1 - 2 * t
            // (the doors were seen from close by, finer in the middle: as in little.cpp)
            if (n == 1) { v[k++] = ((.35 * i + .65 * i * i * i) * 2.75 * Booth.STAND * d).toFloat(); v[k++] = (Booth.EYES + (.5 * j + .5 * j * j * j) * 1.55 * Booth.STAND * d).toFloat(); v[k++] = (Booth.STAND * (d - 1)).toFloat() }
            else { v[k++] = (i * .465 * d).toFloat(); v[k++] = (Booth.DEEP + (j * .275 - Booth.DEEP) * d).toFloat(); v[k++] = (Booth.FAR * (d - 1)).toFloat() }
             v[k++] = s.toFloat(); v[k++] = t.toFloat()
        }
        // (rough: every other point, for the four side by side)
        fun net(s: Int): ShortArray { val i = ShortArray(SMALL_W / s * (SMALL_H / s) * 6); var j = 0; for (y in 0 until SMALL_H step s) for (x in 0 until SMALL_W step s) { val a = y * row + x; for (c in intArrayOf(a, a + s, a + s * row, a + s * row, a + s, a + s * row + s)) i[j++] = c.toShort() }; return i }
        small[n] = Small(IntArray(light.size) { j -> newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR).also { upload(it, light[j]) } }, Mesh(v, net(1), 3, 2), Mesh(v, net(2), 3, 2))
    }
    private val names = IntArray(2) { newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR) }; private val lines = IntArray(2) { newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR) }; private val upper = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setNames(n: Int, b: android.graphics.Bitmap) = upload(names[n], b)
    fun setLine(n: Int, b: android.graphics.Bitmap) = upload(lines[n], b)
    fun setUpper(b: android.graphics.Bitmap) = upload(upper, b)
    private val seats = FloatArray(4 * 9); private val inside = DoubleArray(3); private val back = Quat.identity()

    /** The cinema's controls: windows into the small hall. */
    private fun drawBooth() {
        val b = desk.booth; val most = maxOf(b.main.sheet.shown.x, b.side.sheet.shown.x); if (most <= 0.01) return
        darken(most * 0.45)
        for (n in 1 downTo 0) {
            val s = b.stands[n]; val w = s.sheet; if (w.shown.x <= 0.01) continue; val near = s.near.x.coerceIn(0.0, 1.0); val mid = Booth.WINDOW_Y
            if (s.tab == Booth.Tab.HALLS) for (k in 0..3) {
                val x = if (k % 2 == 0) -.222 else .222; val y = if (k < 2) .133 else -.133; val z = .455; val px = x * 2000; val py = mid - y * 2000; val which = Hall.ALL[k]; val here = which === b.hall; val hot = b.hot?.kind == Booth.Kind.HALL && b.hot?.n == k
                frame(w, 0, px, py, z, 1.0, 0.0); behind(s, x, y, z); measures(which); hall(small(which), if (here || hot) 0.75 else 0.5, if (here) b.lamps.x else 0.5, if (here) 1.0 else 0.0, true); if (here) screen(0.9)
                frame(w, 1, px, py, z, 0.62, (1 - near) * 0.45); if (here || hot) card(w, px, py, Booth.W / 2 * z + 7, Booth.H / 2 * z + 7, 90 * z + 7, if (here) 0xffc890 else 0xffffff, if (hot) 1.0 else 0.6, false, 0, false, 0.0, 0.0)
            } else {
                frame(w, 0, 0.0, mid, 1.0, 1.0, 0.0); behind(s, 0.0, 0.0, 1.0); measures(b.hall); val mine = small(b.hall); val level = b.lamps.x.coerceIn(0.0, 1.0); val spill = b.spill.x.coerceIn(0.0, 1.0) * Booth.MOST_SPILL; val loud = b.sound.x.coerceIn(0.0, 1.0)
                when (s.tab) {
                    Booth.Tab.SEAT -> { seats(b); hall(mine, 0.95, level, 0.8); screen(0.9) }
                    Booth.Tab.LIGHTS -> { hall(mine, 0.05 + 0.30 * level, level, 0.8); screen(0.8) }
                    Booth.Tab.SOUND -> { glUniform3f(little["ring"], (0.03 + 0.56 * loud).toFloat(), if (loud > 0.004) (2.0 + 1.6 * loud).toFloat() else 0f, 0f); hall(mine, 0.34, level, 0.8); screen(0.9) }
                    Booth.Tab.FILM -> { glUniform1f(little["beam"], (0.3 + spill).toFloat() * .8f); hall(mine, 0.05, level * 0.5, spill * 7.0); screen(0.55 + 0.35 * spill) }
                    Booth.Tab.OPENING -> if (b.hall !== Hall.BLACK) { val l = b.lampsLeft; hall(mine, 0.04 + 0.4 * l, l, b.comes * 1.2); if (b.comes > 0.01) screen(b.comes * 0.8) } else { val f = b.burst; val dark = 1 - ((b.clock - 150) / 350.0).coerceIn(0.0, 1.0); glUniform3f(little["ring"], b.front.toFloat(), (b.strength * 6 * near).toFloat(), 1f); hall(mine, 0.04 + 0.3 * dark, level * dark, f * 1.6); if (f > 0) screen(f * 0.7) }
                    else -> Unit
                }
                frame(w, 1, 0.0, mid, 1.0, 0.76, (1 - near) * 0.45); if (s.tab == Booth.Tab.SEAT) arc(b)
            }
            // below: what you do here, and the row to choose from
            write(w, lines[n], 0.0, LINE_Y, Booth.W / 2, LINE_H, 0.4 + 0.6 * near); if (s.tab == Booth.Tab.HALLS) write(w, upper, 0.0, UPPER_Y, Booth.W / 2, LINE_H, 0.4 + 0.6 * near)
            card(w, 0.0, Booth.ROW_Y, s.half, Booth.ROW_H, Booth.ROW_H, 0, 0.0, false, 0, false); val h = b.hot; if (h != null && h.kind == Booth.Kind.TAB && h.tab in s.tabs && h.tab != s.tab) card(w, s.x(h.tab), Booth.ROW_Y, Booth.TAB_W / 2 - 4, Booth.ROW_H - 10, Booth.ROW_H - 10, 0xffffff, 0.0, false, 0, false, 0.14, 0.5)
            card(w, s.pill.x, Booth.ROW_Y, Booth.TAB_W / 2 - 4, Booth.ROW_H - 10, Booth.ROW_H - 10, 0xf3e6d6, 0.0, false, 0, false, 1.0, 0.35 + 0.65 * near); write(w, names[n], 0.0, Booth.ROW_Y, s.half, Booth.ROW_H, 0.4 + 0.6 * near)
        }
        glActiveTexture(GL_TEXTURE0)
    }
    private fun frame(w: WebWindow, kind: Int, x: Double, y: Double, z: Double, words: Double, dull: Double) {
        val hw = Booth.W / 2 * z; val hh = Booth.H / 2 * z; on(rim, w, x.toFloat(), y.toFloat(), hw.toFloat() + 110, hh.toFloat() + 120, w.shown.x); glUniform4f(rim["card"], x.toFloat(), y.toFloat(), hw.toFloat(), hh.toFloat())
        glUniform1f(rim["corner"], (90 * z).toFloat()); glUniform1i(rim["kind"], kind); glUniform1f(rim["words"], words.toFloat()); glUniform1f(rim["dull"], dull.toFloat()); sheet.draw()
    }
    /** What's drawn next is behind this window: in its hall's own measure. */
    private fun behind(s: Booth.Stand, x: Double, y: Double, z: Double) {
        val w = s.sheet; val unit = Booth.METRE * (0.86 + 0.14 * w.shown.x); glUseProgram(little.id)
        Quat.between(now, w.turn, face); toEye(w.middle, p); Projection.space(view.tanX, view.tanY, face, p[0], p[1], p[2], tmp, matrix); glUniformMatrix4fv(little["m"], 1, false, matrix, 0)
        for (i in 0..2) back[i] = -w.turn[i]; back[3] = w.turn[3]; Quat.rotate(back, eye[0] - w.middle[0], eye[1] - w.middle[1], eye[2] - w.middle[2], inside)
        glUniform3f(little["from"], ((inside[0] / unit - x) / z).toFloat(), ((inside[1] / unit + Booth.DEEP - y) / z).toFloat(), (-inside[2] / unit / z).toFloat()); glUniform3f(little["put"], x.toFloat(), y.toFloat(), z.toFloat()); glUniform1f(little["unit"], unit.toFloat())
        glUniform1f(little["corner"], .045f); glUniform1f(little["show"], w.shown.x.coerceIn(0.0, 1.0).toFloat()); glUniform1f(little["time"], (SystemClock.elapsedRealtime() % 1_000_000 / 1000.0).toFloat())
        seats.fill(0f); glUniform4fv(little["seats[0]"], 9, seats, 0); glUniform3f(little["ring"], 0f, 0f, 0f); glUniform1f(little["beam"], 0f); glUniform1f(little["away_"], 0f)
        glUniform1i(little["page"], 0); glUniform1i(little["base"], 1); glUniform1i(little["lamps"], 2); glUniform1i(little["spread"], 3); glUniform1i(little["marks"], 4)
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, pageOf(desk.cinema.film))
    }
    private fun hall(h: Small?, top: Double, level: Double, spill: Double, rough: Boolean = false) {
        if (h == null) return
        for (i in 0..3) { glActiveTexture(GL_TEXTURE1 + i); glBindTexture(GL_TEXTURE_2D, h.light.getOrElse(i) { nothing }) }; glActiveTexture(GL_TEXTURE0)
        glUniform1i(little["kind"], 0); glUniform1f(little["top"], top.toFloat()); glUniform1f(little["level"], if (level > 0.004) level.toFloat() else -1f); glUniform1f(little["lit"], (level * 1.5).toFloat()); glUniform1f(little["spill"], spill.toFloat()); (if (rough) h.rough else h.shape).draw()
    }
    /** The film runs in the small hall too. */
    private fun screen(film: Double) { glUniform1i(little["kind"], 1); glUniform1f(little["film"], film.toFloat()); sheet.draw() }
    /** The doors out, as large as life; and the light behind them. */
    private fun drawGate() {
        val b = desk.booth; val w = b.gate; val show = w.shown.x.coerceIn(0.0, 1.0)
        if (show > 0.01) {
            darken(show); val open = b.doors.x; val h = small[1] ?: return; glUseProgram(little.id); val unit = Booth.LIFE
            // (it comes the last bit towards you as it appears)
            Quat.rotate(w.turn, 0.0, (Booth.DEEP - Booth.EYES) * unit, -(Booth.STAND - b.walked + 0.05 * (1 - show)) * unit, inside); Quat.between(now, w.turn, face); toEye(inside, p)
            Projection.space(view.tanX, view.tanY, face, p[0], p[1], p[2], tmp, matrix); glUniformMatrix4fv(little["m"], 1, false, matrix, 0)
            glUniform3f(little["from"], 0f, 0f, -1f); glUniform3f(little["put"], 0f, 0f, 1f); glUniform1f(little["unit"], unit.toFloat()); glUniform1f(little["corner"], -.045f); glUniform1f(little["show"], show.toFloat())
            seats.fill(0f); glUniform4fv(little["seats[0]"], 9, seats, 0); glUniform3f(little["ring"], 0f, 0f, 0f); glUniform1f(little["beam"], 0f); glUniform1f(little["away_"], (0.01 + 0.11 * open).toFloat())
            glUniform1i(little["page"], 0); glUniform1i(little["base"], 1); glUniform1i(little["lamps"], 2); glUniform1i(little["spread"], 3); glUniform1i(little["marks"], 4); glBindTexture(GL_TEXTURE_2D, nothing)
            for (i in 0..3) { glActiveTexture(GL_TEXTURE1 + i); glBindTexture(GL_TEXTURE_2D, when (i) { 0, 1 -> h.light[i]; 3 -> h.light[2]; else -> nothing }) }; glActiveTexture(GL_TEXTURE0)
            glUniform1i(little["kind"], 0); glUniform1f(little["top"], (0.13 + 0.05 * open).toFloat()); glUniform1f(little["level"], 1.1f); glUniform1f(little["lit"], (0.02 + 0.28 * open).toFloat()); glUniform1f(little["spill"], 0f); h.shape.draw()
            glUniform1i(little["kind"], 2); for (side in -1..1 step 2) { glUniform3f(little["door"], side.toFloat(), (0.02 + 1.3 * open).toFloat(), 0f); square.draw() }
            drawTicket(b, show)
        }
        if (b.light > 0.004) { val k = b.light.toFloat(); glUseProgram(dim.id); glUniform3f(dim["c"], .20f * k, .15f * k, .10f * k); darken(b.light); glUseProgram(dim.id); glUniform3f(dim["c"], 0f, 0f, 0f) }
    }
    /** The doors out hide all the rest: it needn't be drawn. */
    private val covered get() = desk.booth.gate.shown.x > 0.995 && small[1] != null
    private val paperLook = Program(FLAT, WindowLook.PAPER); private val ticket = IntArray(3) { newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR) }; private val lean = Quat.identity(); private val roll = Quat.identity()
    /** 0: its shadow, 1: the ticket, 2: the end that comes off. */
    fun setTicket(n: Int, b: android.graphics.Bitmap) = upload(ticket[n], b)
    private fun drawTicket(b: Booth, show: Double) {
        val gone = b.since.coerceAtLeast(0) / 1000.0; val left = show * (1 - ((gone - 0.25) / 0.4)).coerceIn(0.0, 1.0); val end = show * (1 - ((gone - 0.2) / 0.45)).coerceIn(0.0, 1.0); if (left < 0.01 && end < 0.01) return
        // It hangs in the air, a little askew, and hardly moves
        val t = SystemClock.elapsedRealtime() % 1_000_000 / 1000.0; val m = Booth.TICKET_H / 2; val pad = BoothDrawing.PAD; val w = Booth.TICKET_W / 2
        Quat.axis(0.0, 1.0, 0.0, 0.10 + 0.018 * sin(t * 0.7), lean); Quat.axis(0.0, 0.0, 1.0, 0.022 + 0.006 * sin(t * 0.5 + 1), roll); Quat.mul(lean, roll, lean); val down = 160 * gone * gone; val off = b.tear.x + 420 * gone; val body = (Booth.TEAR_X + w) / 2; val stub = (w - Booth.TEAR_X) / 2
        glUseProgram(paperLook.id); glUniform1i(paperLook["t"], 0); paper(ticket[0], 0.0, -26 - down, w + 90, m + 90, 0.0, left * (1 - gone * 3).coerceAtLeast(0.0))
        paper(ticket[2], Booth.TEAR_X + stub + off, -b.tear.x * 0.12 - 700 * gone * gone, stub + pad, m + pad, -b.tear.x * 0.0016 - 1.5 * gone, end); paper(ticket[1], -w + body, -down, body + pad, m + pad, 0.0, left)
    }
    /** Middle and half size on the ticket's plane, y up; turned in it. */
    private fun paper(texture: Int, x: Double, y: Double, halfW: Double, halfH: Double, turned: Double, show: Double) {
        if (show < 0.01) return; val w = desk.booth.gate; val s = w.scale; glBindTexture(GL_TEXTURE_2D, texture)
        Quat.rotate(w.turn, 0.0, -Booth.TICKET_Y * s, 0.0, inside); Quat.mul(w.turn, lean, roll); Quat.rotate(roll, x * s, y * s, 0.0, tmp); for (i in 0..2) inside[i] += w.middle[i] + tmp[i]
        Quat.axis(0.0, 0.0, 1.0, turned, back); Quat.mul(roll, back, roll); Quat.between(now, roll, face); toEye(inside, p); Projection.flat(view.tanX, view.tanY, face, p[0], p[1], p[2], halfW * s, halfH * s, tmp, matrix)
        glUniformMatrix4fv(paperLook["m"], 1, false, matrix, 0); glUniform1f(paperLook["show"], show.toFloat()); square.draw()
    }
    /** Yours glows warm; those you can go to softly, the one you point at brightly. */
    private fun seats(b: Booth) {
        val mine = desk.cinema.seat
        for ((i, s) in b.hall.seats.withIndex()) { seats[4 * i] = s.x.toFloat(); seats[4 * i + 1] = s.y.toFloat(); seats[4 * i + 2] = s.z.toFloat(); seats[4 * i + 3] = (if (i == mine) -1.5 else 0.22 + (if (i == b.lit) 1.5 * b.finds.x.coerceIn(0.0, 1.0) else 0.0)).toFloat() }
        glUniform4fv(little["seats[0]"], 9, seats, 0)
    }
    /** Points of light from your seat to the one you point at. */
    private fun arc(b: Booth) {
        val k = b.finds.x.coerceIn(0.0, 1.0); if (k < 0.02 || b.lit == desk.cinema.seat) return
        val w = b.main.sheet; val from = b.hall.seats[desk.cinema.seat]; val to = b.hall.seats[b.lit]; glUseProgram(starLook.id)
        for (i in 1 until ARC) {
            val t = i.toDouble() / ARC; if (t > k * 1.05) break
            Booth.lean(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t + 0.035 + 0.22 * t * (1 - t), from.z + (to.z - from.z) * t, inside)
            Quat.rotate(w.turn, inside[0] * Booth.METRE, (inside[1] - Booth.DEEP) * Booth.METRE, -inside[2] * Booth.METRE, tmp)
            light(w.middle[0] + tmp[0] - middle[0], w.middle[1] + tmp[1] - middle[1], w.middle[2] + tmp[2] - middle[2], 0.011, 0.8 * k * w.shown.x, 0f, 0.3f)
        }
    }

    /** The biggest hall's opening: its lights and panes, all round you, worked out by the graphics chip (see SWARM_V). */
    private fun gather() {
        val c = desk.cinema; val w = c.film; val show = dark; if (covered || round > .01 || w == null || !w.seated || hall == null || show < 0.01 || c.gathering < 0) return; val glows = c.spark(inside)
        // (the picture is drawn view.zoom larger but the eyes as much closer together: right for a room to live in, but large and far. Here with the eyes as far apart as yours: as near as it looks large)
        for (i in 0..2) back[i] = eye[i]; for (i in 0..2) eye[i] = middle[i] + (eye[i] - middle[i]) * view.zoom
        Quat.between(now, w.turn, face); toEye(origin, p); for (i in 0..2) eye[i] = back[i]; Projection.space(view.tanX, view.tanY, face, p[0], p[1], p[2], tmp, matrix)
        fun s(at: Long) = (at - Cinema.SPARK) / 1000f
        glUseProgram(swarm.id); glUniformMatrix4fv(swarm["m"], 1, false, matrix, 0); glUniform1i(swarm["page"], 0); glBindTexture(GL_TEXTURE_2D, pageOf(w))
        val seat = c.hall.seats[c.seat].shift; glUniform3f(swarm["seat"], (-seat[0]).toFloat(), (-seat[1]).toFloat(), (-seat[2]).toFloat()); glUniform2f(swarm["flat_"], (1 / view.tanX).toFloat(), (1 / view.tanY).toFloat())
        glUniform3f(swarm["film"], c.hall.wide.toFloat() / 2, (c.hall.wide * WebWindow.H / WebWindow.W / 2).toFloat(), c.hall.far.toFloat()); glUniform1f(swarm["now"], c.gathering / 1000f)
        glUniform4f(swarm["when"], s(Cinema.BURSTS), s(Cinema.HOLDS), s(Cinema.LANDS), s(Cinema.GROWN)); glUniform4f(swarm["spark"], (inside[0] - seat[0]).toFloat(), (inside[1] - seat[1]).toFloat(), (inside[2] - seat[2]).toFloat(), glows.toFloat()); glUniform1f(swarm["show"], (show * (1 - c.veil)).toFloat())
        glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D, hallLight[4]); glActiveTexture(GL_TEXTURE0); glUniform1i(swarm["dist"], 5); glUniform1f(swarm["flip"], if (mirrored) -1f else 1f); glBindVertexArray(0)
        glEnable(GL_DEPTH_TEST); glDepthMask(true); glClear(GL_DEPTH_BUFFER_BIT)
        if (c.gathering < Cinema.GROWN - Cinema.SPARK + 100) { glUniform1f(swarm["solid"], 1f); glDrawArrays(GL_TRIANGLES, 0, 6 * 128 * 72) }
        glDepthMask(false); glUniform1f(swarm["solid"], 0f); glDrawArrays(GL_TRIANGLES, 0, 6 * (128 * 72 + 1 + 3000))
        glDepthMask(true); glDisable(GL_DEPTH_TEST); glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, DEEP, 0)
    }

    /** Over the room, as far as it has gone. */
    private fun drawHall() {
        if (covered) return
        val c = desk.cinema; val k = dark; if (k <= 0.002 || round > .999) return
        val h = hall; val w = c.film
        glEnable(GL_BLEND); if (h == null || w == null) { darken(k); glDisable(GL_BLEND); return }
        glUseProgram(hallLook.id); if (w.seated) Quat.between(now, w.turn, face) else { Quat.axis(0.0, 1.0, 0.0, Quat.yaw(now), rel); Quat.between(now, rel, face) }
        toEye(origin, p); Projection.space(view.tanX, view.tanY, face, p[0], p[1], p[2], tmp, matrix); glUniformMatrix4fv(hallLook["m"], 1, false, matrix, 0)
        glUniform1i(hallLook["page"], 0); for (i in hallLight.indices) { glUniform1i(hallLook[LIGHTS[i]], i + 1); glActiveTexture(GL_TEXTURE1 + i); glBindTexture(GL_TEXTURE_2D, hallLight[i]) }
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, pageOf(w))
        val seat = c.hall.seats[c.seat].shift; glUniform3f(hallLook["seat"], (-seat[0]).toFloat(), (-seat[1]).toFloat(), (-seat[2]).toFloat()); glUniform1f(hallLook["flip"], if (mirrored) 1f else 0f)
        glUniform1f(hallLook["bright"], (if (w.seated) BRIGHTER * (if (c.hall.number > 1) 2.4 else 1.7) * c.spill * (1 - c.veil) * c.cast * c.shines * w.shown.x else 0.0).toFloat()); glUniform1f(hallLook["lit"], (BRIGHTER * c.lamps).toFloat()); for (i in 0..4) { waves[2 * i] = c.front(i).toFloat(); waves[2 * i + 1] = (BRIGHTER * 5.5 * c.strength(i)).toFloat() }
        glUniform1f(hallLook["warm"], c.warmth.toFloat()); glUniform1f(hallLook["edge"], c.edge.toFloat()); val level = c.level.coerceAtLeast(1e-3); glUniform3f(hallLook["ember"], 1f, level.pow(0.16).toFloat(), level.pow(0.32).toFloat()); glUniform1f(hallLook["exits"], if (c.hall !== Hall.BLACK) (BRIGHTER * 0.3 * (1 - c.veil)).toFloat() else 0f)
        glUniform4f(hallLook["beam"], c.hall.far.toFloat(), c.hall.wide.toFloat() / 2, (c.hall.wide * WebWindow.H / WebWindow.W / 2).toFloat(), (c.hall.beam - 1.22).toFloat())
        val glows = c.spark(inside); glUniform4f(hallLook["spark"], (inside[0] - seat[0]).toFloat(), (inside[1] - seat[1]).toFloat(), (inside[2] - seat[2]).toFloat(), (glows * 2.6 * (1 - c.veil)).toFloat()); val filmed = c.hall !== Hall.BLACK && w.seated && (c.calm || c.piecing) && c.shown > 0.999 && w.shown.x > 0.999; glUniform4f(hallLook["film"], c.hall.wide.toFloat() / 2, (c.hall.wide * WebWindow.H / WebWindow.W / 2).toFloat(), if (filmed) c.hall.far.toFloat() else 0f, c.solid.toFloat())
        glUniform1f(hallLook["swarm"], (BRIGHTER * c.swarm * (1 - c.veil)).toFloat())
        glUniform1f(hallLook["climb"], if (c.climbing) 1f else 0f); if (c.climbing) { for (i in tops.indices) tops[i] = c.top(i).toFloat(); glUniform1fv(hallLook["tops[0]"], tops.size, tops, 0) }
        glUniform2fv(hallLook["wave[0]"], 5, waves, 0); glUniform1f(hallLook["dust"], (c.dust - 1.3 * maxOf(desk.booth.main.sheet.shown.x, desk.booth.side.sheet.shown.x)).coerceIn(0.0, 1.0).toFloat()); glUniform1f(hallLook["reach"], c.reach.toFloat()); glUniform1f(hallLook["time"], (SystemClock.elapsedRealtime() % 1_000_000 / 1000.0).toFloat()); glUniform1f(hallLook["show"], k.toFloat())
        h.draw()
        if (w.seated && c.shown > 0 && c.open > 0) { glBindTexture(GL_TEXTURE_2D, pageOf(w)); on(halo, w, 0f, 0f, WebWindow.W / 2f + 620, WebWindow.H / 2f + 520, c.shown * w.shown.x * (c.open + 0.8 * c.warmth * (1 - c.open)) * (1 - c.veil) * c.flash.coerceAtMost(1.0) * (if (c.piecing) c.built.pow(3.0) else 1.0) * desk.panel.light.x); glUniform1f(halo["warm"], c.warmth.toFloat()); glUniform1f(halo["low"], (c.low * WebWindow.H / 2).toFloat()); glUniform2f(halo["area"], WebWindow.W / 2f * c.wide.toFloat(), WebWindow.H / 2f * c.open.toFloat()); sheet.draw() }
        glDisable(GL_BLEND)
    }
    /** While it's there: the lens setup in place of the room. */
    var fit: Fit? = null
    /** While it's there: the first minute, over all the rest. */
    var welcome: Welcome? = null
    private val tile = Program(FLAT, TILE); private val globeInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setGlobe(b: android.graphics.Bitmap) = upload(globeInk, b)
    private val starLook = Program(FLAT, STAR); private val sayInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    private val logo = Program(WindowLook.SHEET, WindowLook.LOGO); private val spot = DoubleArray(3); private val dots = FloatArray(DOTS * 2)
    fun setSay(b: android.graphics.Bitmap, title: Boolean) { upload(sayInk, b); if (title) sow(b) }
    /** Places somewhere on the letters, for the lights they're made of. */
    private fun sow(b: android.graphics.Bitmap) {
        val row = IntArray(b.width * b.height); b.getPixels(row, 0, b.width, 0, 0, b.width, b.height); var i = 0; var n = 0L
        while (i < DOTS && n < 200_000) { n++; val x = (n * 0.7548776662 % 1.0 * b.width).toInt(); val y = (n * 0.5698402910 % 1.0 * b.height).toInt(); if (row[y * b.width + x] and 255 > 200) { dots[i * 2] = (x + 0.5f) / b.width * 2 - 1; dots[i * 2 + 1] = (y + 0.5f) / b.height * 2 - 1; i++ } }
        while (i in 1 until DOTS) { dots[i * 2] = dots[0]; dots[i * 2 + 1] = dots[1]; i++ }
    }
    private val fitLook = Program(FLAT, FIT); private val fitText = Program(FLAT, WORDS); private val fitInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    fun setFit(b: android.graphics.Bitmap) = upload(fitInk, b)
    private val bone = Program(FLAT, BONE_F)
    private val lens = Program(LENS_V, LENS_F)
    private val pw: Int; private val ph: Int           // an eye's picture, in pixels
    private val eyeTextures: IntArray; private val frames = IntArray(view.eyes)

    private val now = Quat.identity(); private val later = Quat.identity(); private val taken = Quat.identity()
    private val screenTurn = Quat.identity(); private val rel = Quat.identity(); private val face = Quat.identity()
    private val tmp = DoubleArray(3); private val eye = DoubleArray(3); private val p = DoubleArray(3)
    private val matrix = FloatArray(16); private val turn = FloatArray(9); private val uv = FloatArray(16)

    private val middle = DoubleArray(3); private val a = DoubleArray(3); private val b = DoubleArray(3); private val from = Quat.identity()
    private var pictureTime = 0L
    private val eyes = Quat.identity(); private val ours = Quat.identity(); private val theirs = DoubleArray(4); private val trackTexture = newTexture(GL_TEXTURE_EXTERNAL_OES); private var trackedBy: RoomTrack? = null
    val stroll = Stroll(NECK_FORWARD + if (view.vr) CameraAngle.BEHIND else 0.0).also { desk.you.copyInto(it.you) }      // (drawing begins anew, you are where you were)
    /** Where you are in the room, from who knows it: before draw(). image: see RoomTrack; nudge: so far our direction is to be turned. */
    fun track(by: RoomTrack?, image: (android.media.Image, Long) -> Unit, nudge: (Double) -> Unit) {
        if (by !== trackedBy) { trackedBy = by; stroll.anew(); stroll.pins = by?.let { b -> { p -> b.pin(p) } } }; if (by == null) return
        glActiveTexture(GL_TEXTURE0); val t = by.look(trackTexture, image); if (t == 0L) return; if (t < 0) { val n = stroll.blind(SystemClock.elapsedRealtimeNanos()); if (n != 0.0) nudge(n); return }
        val at = Clock.toReal(t, SystemClock.elapsedRealtimeNanos(), System.nanoTime()) + toMiddle; if (!head.at(at, ours)) return
        Quat.axis(0.0, 0.0, 1.0, -rotation * PI / 180, eyes); Quat.mul(ours, eyes, eyes); for (i in 0..3) theirs[i] = by.turn[i].toDouble()
        val n = stroll.look(at, by.place[0].toDouble(), by.place[1].toDouble(), by.place[2].toDouble(), theirs, ours, eyes); if (n != 0.0) nudge(n)
    }
    var pictures = 0L; private set
    /** How old the shown picture was when its frame will be seen, in ns. */
    var pictureAge = 0L; private set
    @Volatile var toMiddle = 0L
    /** 0, 90, 180, 270: how the screen's picture is turned in the phone. */
    @Volatile var rotation = 90

    init {
        camera = SurfaceTexture(cameraTexture)
        android.opengl.Matrix.setIdentityM(uv, 0)
        val most = IntArray(1); glGetIntegerv(GL_MAX_TEXTURE_SIZE, most, 0)
        val k = view.pixelsPerTan(w) * (if (view.vr) FINE else 1.0)
        pw = (2 * view.tanX * k).roundToInt().coerceIn(64, most[0]); ph = (2 * view.tanY * k).roundToInt().coerceIn(64, most[0])
        eyeTextures = IntArray(view.eyes) { newTexture(GL_TEXTURE_2D).also { glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, pw, ph) } }
        glGenFramebuffers(view.eyes, frames, 0)
        // (only for the biggest hall's opening, see gather)
        val deep = IntArray(1); glGenRenderbuffers(1, deep, 0); glBindRenderbuffer(GL_RENDERBUFFER, deep[0]); glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT16, pw, ph)
        for (i in frames.indices) {
            glBindFramebuffer(GL_FRAMEBUFFER, frames[i]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, eyeTextures[i], 0); glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, deep[0])
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "framebuffer" }
        }
        bh = (BACK * ph / pw).coerceIn(16, 4 * BACK)
        glBindTexture(GL_TEXTURE_2D, backTexture); glTexStorage2D(GL_TEXTURE_2D, 4, GL_RGBA8, BACK, bh)
        glGenFramebuffers(1, backFrame, 0); glBindFramebuffer(GL_FRAMEBUFFER, backFrame[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, backTexture, 0)
        glGenFramebuffers(2, softFrames, 0); for (i in 0..1) { glBindTexture(GL_TEXTURE_2D, softTextures[i]); glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, BACK, bh); glBindFramebuffer(GL_FRAMEBUFFER, softFrames[i]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, softTextures[i], 0) }
        glDisable(GL_DEPTH_TEST); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glClearColor(0f, 0f, 0f, 1f)
    }

    private val uv2 = FloatArray(16); private val same = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
    var allPages = 0L; private set

    /** seen: when this frame will be seen (elapsedRealtimeNanos); look: the hand model's newest result, if there is one. */
    fun draw(seen: Long, newPicture: Boolean, look: HandLook?) {
        if (newPicture) {
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_EXTERNAL_OES, cameraTexture); camera.updateTexImage(); camera.getTransformMatrix(uv)
            pictureTime = Clock.toReal(camera.timestamp, SystemClock.elapsedRealtimeNanos(), System.nanoTime()) + toMiddle
            pictures++
        }
        Quat.axis(0.0, 0.0, 1.0, -rotation * PI / 180, screenTurn)
        head.predict(seen, now); Quat.mul(now, screenTurn, now)
        val shown = (pattern || pictures > 0 && angle != null) && (!stale || hidden)
        if (shown) { if (pattern) head.at(seen, taken) else { head.at(pictureTime, taken); pictureAge = seen - pictureTime } }
        if (look != null) { head.at(look.taken, from); Quat.axis(0.0, 0.0, 1.0, -look.rotation * PI / 180, rel); Quat.mul(from, rel, from) }
        larger(); fit?.let { if (it.frame(SystemClock.elapsedRealtime(), look, from, pictureTime / 1_000_000)) reshape(it.lens) }
        fit?.let { drawFit(it); return }
        // The eyes sit in front of and above the neck, so turning moves them a little too
        Quat.rotate(now, 0.0, NECK_UP, -NECK_FORWARD, middle); middle[1] -= NECK_UP
        stroll.hold = desk.cinema.on || desk.inPlace || desk.around || !chosen.on(Choice.STAY); stroll.frame(pictureTime, SystemClock.elapsedRealtime())
        desk.ground = stroll; desk.frame(SystemClock.elapsedRealtime(), now, middle, look, from, pictureTime / 1_000_000, stroll.you)
        welcome?.frame(SystemClock.elapsedRealtime(), now)
        reel(); place?.prepare(); if (placed > 0) life?.let { place?.pose(it) }
        // Windows you can't see cost nothing: their websites draw, but nobody fetches it
        Quat.rotate(now, 0.0, 0.0, -1.0, p); val half = atan(hypot(view.tanX, view.tanY)) + 0.1
        for (i in desk.windows.indices) {
            val w = desk.windows[i]; val m = w.middle
            w.seen = w.seated || desk.view.x > 0.01 && (desk.cinema.dark < 0.99 || w === desk.cinema.film) && acos(((m[0] * p[0] + m[1] * p[1] + m[2] * p[2]) / w.away).coerceIn(-1.0, 1.0)) < half + hypot(w.right, w.tall / 2) || w.walked && w.away < 2 && w.clear > 0
            val l = layers[w.id]; if (w.seen && l != null && l.fresh.getAndSet(false)) l.take()
        }

        // (the same blur for both eyes: it has no depth)
        glActiveTexture(GL_TEXTURE0)
        if (shown) {
            glViewport(0, 0, BACK, bh); glBindFramebuffer(GL_FRAMEBUFFER, backFrame[0]); glClear(GL_COLOR_BUFFER_BIT); if (maxOf(dark, round, placed) < 0.999) drawRoom(0.0)
            middle.copyInto(eye); drawPlaceFar(); drawHall(); drawDome(false)
            if (thin) { glEnable(GL_BLEND); darken(dusk); glDisable(GL_BLEND) }
            glBindTexture(GL_TEXTURE_2D, backTexture); glGenerateMipmap(GL_TEXTURE_2D)
            if (thin) { glUseProgram(soften.id); glUniform1i(soften["t"], 0); glUniformMatrix4fv(soften["m"], 1, false, same, 0)
                for (i in 0..1) { glBindFramebuffer(GL_FRAMEBUFFER, softFrames[i]); glBindTexture(GL_TEXTURE_2D, if (i == 0) backTexture else softTextures[0]); glUniform2f(soften["way"], if (i == 0) 1f / BACK else 0f, if (i == 0) 0f else 1f / bh); square.draw() } }
        }
        glViewport(0, 0, pw, ph)
        for (e in 0 until view.eyes) {
            glBindFramebuffer(GL_FRAMEBUFFER, frames[e]); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
            Quat.rotate(now, if (view.eyes == 1) 0.0 else (e - 0.5) * EYES / view.zoom, 0.0, 0.0, eye); for (i in 0..2) eye[i] += middle[i]
            cover()
            if (shown && maxOf(dark, round, placed) < 0.999) drawRoom(if (view.eyes == 1) 0.0 else (0.5 - e) * EYES / view.zoom / ROOM_FAR)
            // (how bright your room is says nothing about a film)
            glEnable(GL_BLEND); darken(dusk); uncovered(); drawPlace(.2f); drawHall(); drawDome(e == 1); glEnable(GL_BLEND)
            welcome?.let { darken(it.dark.x); drawMotes(it) }
            for (pass in 0..1) for (i in desk.drawn.indices) { val win = desk.drawn[i]; if (!covered && win.follow == (pass == 1) && win.seen && (welcome?.reveal(win.id) ?: 1.0) > 0.004) layers[win.id]?.let { drawWindow(win, it, e == 1) } }
            gather()
            if (!covered) drawBooth(); drawGate(); if (!desk.searching) drawKeys(); drawMenu(); drawPanel(); drawDial(); if (desk.searching) drawKeys(); drawRest(); drawCall()
            val win = desk.at
            if (desk.hand.visible) { drawHand((win?.away ?: 2.0) * 0.97, desk.hand.room); if (desk.hand.other) drawHand((win?.away ?: 2.0) * 0.97, desk.hand.otherRoom) }
            if (win != null && desk.finds.x > 0.01) {
                val x = (desk.u - WebWindow.W / 2).toFloat(); val y = (desk.v - WebWindow.H / 2).toFloat()
                on(ring, win, x, y, 60f * big, 60f * big, desk.finds.x); glUniform1f(ring["big"], big); three(ring["tint"], BRIGHT[chosen[Choice.COLOUR]]); glUniform2f(ring["at"], x, y); glUniform1f(ring["near"], desk.near.x.toFloat()); glUniform1f(ring["down"], desk.press.x.toFloat()); sheet.draw()
            }
            welcome?.let { darken(it.veil.x); drawWave(it); drawGlobe(it); drawSay(it) }
            drawNotice(e); glDisable(GL_BLEND)
        }

        // Late correction: where is the head now?
        head.predict(seen, later); Quat.mul(later, screenTurn, later)
        Quat.between(now, later, rel); Projection.turn(rel, tmp, turn); toScreen()
    }
    /** The camera's picture isn't now: the room is rather dark than wrong. hidden: it isn't seen anyway. */
    var stale = false; val hidden get() = maxOf(dark, round, placed) >= 0.999
    private val noticeInk = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private var haveNotice = false; private val plate by lazy { Program(FLAT, PLATE) }
    fun setNotice(b: android.graphics.Bitmap?) { haveNotice = b != null; if (b != null) upload(noticeInk, b) }
    /** Before your eyes wherever you look, two metres away. */
    private fun drawNotice(e: Int) {
        if (!haveNotice) return; glUseProgram(plate.id); glBindTexture(GL_TEXTURE_2D, noticeInk); glUniform1i(plate["t"], 0); val half = .6
        matrix.fill(0f); matrix[0] = (half / 2 / view.tanX).toFloat(); matrix[5] = (half * NoticeDrawing.H / NoticeDrawing.W / 2 / view.tanY).toFloat(); matrix[12] = (if (view.eyes == 1) 0.0 else (.5 - e) * EYES / view.zoom / 2 / view.tanX).toFloat(); matrix[15] = 1f
        glUniformMatrix4fv(plate["m"], 1, false, matrix, 0); square.draw()
    }
    private fun toScreen() {
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h); glClear(GL_COLOR_BUFFER_BIT)
        glUseProgram(lens.id); glUniform1i(lens["t"], 0)
        glUniformMatrix3fv(lens["turn"], 1, false, turn, 0); glUniform2f(lens["reach"], view.tanX.toFloat(), view.tanY.toFloat()); glUniform1f(lens["zoom"], view.zoom.toFloat())
        glUniform1f(lens["colour"], if (view.vr) view.lens.colour.toFloat() else 0f); glUniform1f(lens["edge"], if (view.vr) 0.03f else 0.0001f)
        val n = desk.panel.night.x.coerceIn(0.0, 1.6).toFloat(); glUniform3f(lens["night"], 1 - .07f * n, 1 - .24f * n, 1 - .45f * n)
        for (e in 0 until view.eyes) {
            glViewport(e * w / view.eyes, 0, w / view.eyes, h)
            glBindTexture(GL_TEXTURE_2D, eyeTextures[e]); screens[e].draw()
        }
    }

    /** The room as dark as chosen; never while you walk. */
    private val dusk get() = (1 - desk.panel.light.x) * 0.9 * (1 - desk.road.x.coerceIn(0.0, 1.0))
    private fun darken(k: Double) { if (k <= 0.004) return; glUseProgram(dim.id); glUniformMatrix4fv(dim["m"], 1, false, same, 0); glUniform1f(dim["show"], k.coerceIn(0.0, 1.0).toFloat()); square.draw() }
    /** A light at a place in the room, always facing you. half: metres; turned: how its rays stand. */
    private fun light(x: Double, y: Double, z: Double, half: Double, show: Double, rays: Float, warm: Float) {
        p[0] = middle[0] + x; p[1] = middle[1] + y; p[2] = middle[2] + z; toEye(p, a); val d = -a[2]; if (d < 0.1 || show < 0.004) return
        matrix.fill(0f); matrix[0] = (half / d / view.tanX).toFloat(); matrix[5] = (half / d / view.tanY).toFloat(); matrix[12] = (a[0] / d / view.tanX).toFloat(); matrix[13] = (a[1] / d / view.tanY).toFloat(); matrix[15] = 1f
        glUniformMatrix4fv(starLook["m"], 1, false, matrix, 0); glUniform3f(starLook["look"], show.toFloat(), rays, warm); square.draw()
    }
    /** Dust in the dark room, hanging where it is. */
    private fun drawMotes(w: Welcome) {
        if (w.dark.x < 0.02) return
        glUseProgram(starLook.id); val t = SystemClock.elapsedRealtime() / 1000.0
        for (i in 0 until MOTES) {
            val yaw = i * 2.399963 + t * 0.006; val up = ((i * 0.618034) % 1.0) * 1.5 - 0.7; val far = 1.6 + (i * 0.37) % 1.0 * 2.2
            light(sin(yaw) * far, up * far * 0.55 + sin(t * 0.25 + i) * 0.05, -cos(yaw) * far, 0.012, w.dark.x * (0.35 + 0.3 * sin(t * 0.8 + i * 1.7)), 0f, (i % 4) / 3f)
        }
    }
    /** The wave of light that begins it all, and how it draws together into the star. */
    private fun drawWave(w: Welcome) {
        val time = SystemClock.elapsedRealtime(); val t = (time - w.bootAt) / 1000.0; val g = if (w.gatherAt == 0L) 0.0 else (time - w.gatherAt) / 1500.0; if (w.bootAt == 0L || g > 1.25) return
        glUseProgram(starLook.id); val wide = atan(view.tanX) * 1.15; val high = minOf(view.tanY, 0.6)
        for (i in 0 until WAVE) {
            val u = (i * 0.618034) % 1.0; val lane = (i * 0.754878) % 1.0; val x0 = (u + t * (0.010 + 0.012 * lane)) % 1.0 * 2 - 1; val side = 1 - x0 * x0
            val calm = (t / Welcome.HIT).coerceIn(0.0, 1.0); val swell = 0.55 + 0.45 * calm
            val y0 = (sin(x0 * 2.6 + t * 0.55) * 0.34 + sin(x0 * 4.7 - t * 0.38 + lane * 2.2) * 0.13 + (lane - 0.5) * 0.42 * (0.35 + 0.65 * side)) * high * swell
            // each a little later than the one before: they pour into it
            val k = ((g - lane * 0.25) / 0.9).coerceIn(0.0, 1.0); val e = k * k * k * (k * (6 * k - 15) + 10); val yaw = w.lookYaw - x0 * wide * (1 - e); val pitch = w.lookPitch + y0 * (1 - e) + 0.03 * e; val far = 1.75 + (lane - 0.3) * 1.1 * (1 - e)
            val start = ((t - 0.25 - abs(x0) * 0.9) / 1.6).coerceIn(0.0, 1.0); val pulse = 0.55 + 0.45 * sin(t * 1.3 + i * 2.4); val hit = 1 + 1.1 * exp(-(t - Welcome.HIT) * 1.6) * (if (t > Welcome.HIT) 1 else 0)
            val c = cos(pitch); light(-sin(yaw) * c * far, sin(pitch) * far, -cos(yaw) * c * far, 0.010 + 0.020 * ((i * 0.37) % 1.0) * (1 + e), start * side.coerceAtLeast(0.0) * pulse * hit * 0.62 * (1 - 0.75 * ((g - 0.95) / 0.3).coerceIn(0.0, 1.0)), 0f, ((x0 + 1) / 2 * 0.8 + 0.25 * lane).toFloat())
        }
    }
    /** The screens behind the light, the light, the screens before it. */
    private fun drawGlobe(w: Welcome) {
        if (!w.globeSeen) return
        val g = w.globe; val c = g.middle; val half = sqrt(c[0] * c[0] + c[1] * c[1] + c[2] * c[2]); var lit = false
        for (n in g.order) {
            val o = n * 3; val x = g.at[o]; val y = g.at[o + 1]; val z = g.at[o + 2]
            if (!lit && sqrt(x * x + y * y + z * z) < half) { lit = true; drawStar(w) }
            if (g.show[n] < 0.004) continue
            a[0] = middle[0] + x; a[1] = middle[1] + y; a[2] = middle[2] + z; Quat.between(now, g.turn[n], face); toEye(a, p); if (p[2] > -0.25) continue
            Quat.rotate(face, 0.0, 0.0, 1.0, b); val back = b[0] * p[0] + b[1] * p[1] + b[2] * p[2] > 0
            glUseProgram(tile.id); glBindTexture(GL_TEXTURE_2D, globeInk); glUniform1i(tile["t"], 0)
            Projection.flat(view.tanX, view.tanY, face, p[0], p[1], p[2], g.halfW[n] * 1.16, g.halfH[n] * 1.28, tmp, matrix); glUniformMatrix4fv(tile["m"], 1, false, matrix, 0)
            val i = g.picture[n]; if (i < 3) glUniform4f(tile["cut"], i / 3f, 0f, 1 / 3f, 0.5f) else glUniform4f(tile["cut"], (i - 3) % 6 / 6f, 0.5f + (i - 3) / 6 * 0.25f, 1 / 6f, 0.25f)
            // (very near ones fade: nothing jumps into your eyes)
            val calm = ((-p[2] - 0.3) / 0.5).coerceIn(0.0, 1.0); glUniform4f(tile["look"], (g.show[n] * calm).toFloat(), g.grown[n].toFloat(), (n * 0.618034 % 1.0).toFloat(), if (back) 1f else 0f); square.draw()
        }
        if (!lit) drawStar(w)
    }
    private fun drawStar(w: Welcome) {
        glUseProgram(starLook.id); val now = SystemClock.elapsedRealtime(); val t = now / 1000.0; val g = w.glow.x.coerceIn(0.0, 1.0)
        if (g > 0.004) {
            val s = w.size.x * (1 + 0.05 * sin(t * 2.4)); val c = w.star
            light(c[0], c[1], c[2], 0.62 * s, g * 0.5, 0f, 0.35f); light(c[0], c[1], c[2], 0.20 * s, g * 0.9, 1f, 0f)
        }
        val age = (now - w.burstAt) / 1000.0; if (w.burstAt == 0L || age < 0 || age > 1.9) return
        // It bursts across the window it becomes
        val k = 1 - exp(-age * 2.6); val gone = (1 - age / 1.9); val far = sqrt(w.star[0] * w.star[0] + w.star[1] * w.star[1] + w.star[2] * w.star[2]); val rx = -w.star[2] / far; val rz = w.star[0] / far
        light(w.star[0], w.star[1], w.star[2], 0.4 + k * 0.9, (1 - age / 0.8).coerceAtLeast(0.0) * 0.55, 0f, 0.2f)
        for (i in 0 until SPARKS) {
            val turn = i * 2.399963; val r = (0.08 + (i * 0.618034) % 1.0 * 1.2) * k; val x = cos(turn) * r * 1.25; val y = sin(turn) * r * 0.8 - age * age * 0.05; val near = 1 - 0.22 * k * ((i * 0.37) % 1.0)
            light(w.star[0] * near + rx * x, w.star[1] * near + y, w.star[2] * near + rz * x, 0.018 + 0.022 * ((i * 0.23) % 1.0), gone * gone * (0.7 + 0.3 * sin(t * 9 + i)), if (i % 5 == 0) 1f else 0f, (i % 3) / 2f)
        }
    }
    /** Where light i of the wave is after t seconds: yaw, pitch, and how far from its middle (-1 to 1). */
    private fun wave(w: Welcome, i: Int, t: Double, o: DoubleArray) {
        val u = (i * 0.618034) % 1.0; val lane = (i * 0.754878) % 1.0; val x0 = (u + t * (0.010 + 0.012 * lane)) % 1.0 * 2 - 1; val high = minOf(view.tanY, 0.6)
        val y0 = (sin(x0 * 2.6 + t * 0.55) * 0.34 + sin(x0 * 4.7 - t * 0.38 + lane * 2.2) * 0.13 + (lane - 0.5) * 0.42 * (0.35 + 0.65 * (1 - x0 * x0))) * high * (0.55 + 0.45 * (t / Welcome.HIT).coerceIn(0.0, 1.0))
        o[0] = w.lookYaw - x0 * atan(view.tanX) * 1.15; o[1] = w.lookPitch + y0; o[2] = x0
    }
    /** The lights that make the name: out of the wave into the letters, and later back. */
    private fun drawDots(w: Welcome) {
        if (w.titleAt == 0L) return
        val time = SystemClock.elapsedRealtime(); val t = (time - w.bootAt) / 1000.0; val f = (time - w.titleAt) / 1000.0; val l = if (w.leftAt == 0L) 0.0 else (time - w.leftAt) / 1000.0; if (l > 1.5) return
        glUseProgram(starLook.id); val win = w.sheet
        for (i in 0 until DOTS) {
            val x = dots[i * 2]; val some = (i * 0.414214) % 1.0; val across = ((x + 1) / 2 - 0.14) / 0.72
            val go = Globe.ease((f - 0.35 * across - 0.35 * some) / 1.25); val back = Globe.ease((l - 0.25 * some) / 1.2)
            // Bright on its way; when its letter stands there it goes out, but for a glimmer
            val mine = f - Welcome.LETTERS - across; val here = (f / 0.4).coerceIn(0.0, 1.0) * (1 - 0.93 * ((mine - 0.25) / 0.7).coerceIn(0.0, 1.0)); val away = (l / 0.15).coerceIn(0.0, 1.0) * (1 - back)
            val show = if (l > 0) maxOf(away, 0.0) else here; if (show < 0.01) continue
            val e = go * (1 - back); wave(w, i, t, spot); val far = 1.75 + (some - 0.3) * 0.9; val c = cos(spot[1])
            val gx = x * SAY_W * win.scale; val turned = gx / win.far; Quat.rotate(win.turn, sin(turned) * win.far, -dots[i * 2 + 1].toDouble() * SAY_H * win.scale, -cos(turned) * win.far, b)
            // (a little curl on the way: not all in straight lines)
            val curl = sin(e * PI) * 0.14; val angle = some * 2 * PI + e * 2.4
            light(-sin(spot[0]) * c * far * (1 - e) + (b[0] - middle[0]) * e + cos(angle) * curl, sin(spot[1]) * far * (1 - e) + (b[1] - middle[1]) * e + sin(angle) * curl, -cos(spot[0]) * c * far * (1 - e) + (b[2] - middle[2]) * e,
                0.013 + 0.014 * some, show * (0.6 + 0.3 * sin(t * 3 + i * 2.4)), 0f, across.coerceIn(0.0, 1.0).toFloat())
        }
    }
    private fun drawSay(w: Welcome) {
        drawDots(w)
        if (w.title) {
            val time = (SystemClock.elapsedRealtime() - w.titleAt) / 1000.0 - Welcome.LETTERS; if (time < 0 || w.sheet.shown.x < 0.01) return
            glBindTexture(GL_TEXTURE_2D, sayInk); on(logo, w.sheet, 0f, 0f, SAY_W, SAY_H, w.sheet.shown.x); glUniform4f(logo["card"], 0f, 0f, SAY_W, SAY_H)
            glUniform1f(logo["time"], time.toFloat()); glUniform1f(logo["gone"], if (w.leftAt == 0L) 0f else (1 - w.sheet.shown.x).toFloat().coerceIn(0f, 1f)); sheet.draw(); return
        }
        if (w.words == null || w.sheet.shown.x < 0.01) return
        glBindTexture(GL_TEXTURE_2D, sayInk); on(ink, w.sheet, 0f, 0f, SAY_W, SAY_H, w.sheet.shown.x); glUniform4f(ink["card"], 0f, 0f, SAY_W, SAY_H); sheet.draw()
    }

    // The room as large as chosen; all grows or shrinks together, softly. (Lens setup and first minute: as it is)
    private val zoom = Spring(1.0, 0.7); private var zoomAt = 0L
    private fun larger() {
        if (!view.vr) return
        val a = angle ?: DEFAULT; val full = view.filling(minOf(-a.left, a.right)); val t = SystemClock.elapsedRealtime(); val before = zoom.x
        // (the cinema fills all the box shows by itself: nothing has to be made larger)
        val how = if (fit != null || welcome != null || !desk.peeking && (desk.around || desk.inPlace && placed > .5 || desk.cinema.run { on && !leaving && dark > 0.6 })) 1 else desk.room
        fun size(n: Int) = when (n) { 0 -> USUAL; 1 -> 1.0; 4 -> full.pow(0.85); else -> full.pow((n - 1) / 4.0) }
        zoom.to = size(how); val own = size(chosen[Choice.ZOOM])
        val first = zoomAt == 0L; if (first) zoom.set(zoom.to) else zoom.step((t - zoomAt).coerceAtMost(100)); zoomAt = t
        if (first || zoom.x != before) { view.zoom = zoom.x; desk.larger(zoom.x, if (fit != null || welcome != null) zoom.x else own) }
    }
    private fun reshape(l: Lens) { view.lens = l; screens.forEach { it.close() }; screens = List(view.eyes) { view.mesh(it).let { m -> Mesh(m.vertices, m.indices, 2, 2) } } }
    /** Stays before your eyes however you turn: it's about the box, not the room. */
    private fun drawFit(f: Fit) {
        glViewport(0, 0, pw, ph); glActiveTexture(GL_TEXTURE0); val alone = f.step == Fit.Step.SPACING || f.step == Fit.Step.HEIGHT
        for (e in 0 until view.eyes) {
            val side = if (e == 0) 1f else -1f
            glBindFramebuffer(GL_FRAMEBUFFER, frames[e]); glClear(GL_COLOR_BUFFER_BIT)
            glUseProgram(fitLook.id); glUniformMatrix4fv(fitLook["m"], 1, false, same, 0); glUniform2f(fitLook["reach"], view.tanX.toFloat(), view.tanY.toFloat())
            // (the lines as if 1 m away, where eyes rest that have nothing to hold on to; the rest at 2 m, as a window)
            glUniform1f(fitLook["off"], side * (EYES / 2 / if (alone) 1.0 else 2.0).toFloat()); glUniform1f(fitLook["side"], side); glUniform1i(fitLook["kind"], when (f.step) { Fit.Step.SPACING -> 0; Fit.Step.HEIGHT -> 1; else -> 2 })
            glUniform1f(fitLook["hand"], if (!f.hand.visible) 0f else if (f.held) 2f else 1f); square.draw()
            // What to do: for one eye only while the eyes must not meet on anything
            if (alone && e == 1) continue
            glEnable(GL_BLEND); glUseProgram(fitText.id); glBindTexture(GL_TEXTURE_2D, fitInk); glUniform1i(fitText["t"], 0)
            matrix.fill(0f); matrix[0] = (.62 / view.tanX).toFloat(); matrix[5] = (.155 / view.tanY).toFloat(); matrix[10] = 1f; matrix[15] = 1f
            matrix[12] = (side * EYES / 4 / view.tanX).toFloat(); matrix[13] = (-.52 / view.tanY).toFloat()
            glUniformMatrix4fv(fitText["m"], 1, false, matrix, 0); square.draw(); glDisable(GL_BLEND)
        }
        turn.fill(0f); turn[0] = 1f; turn[4] = 1f; turn[8] = 1f; toScreen()
    }

    /** The camera's picture, in the direction the phone pointed when it was taken. */
    // aside: for each eye a little, so the room, your hand in it and the windows are looked at in the same way, not one of them double
    private fun drawRoom(aside: Double) {
        val a = angle ?: DEFAULT; val dull = ((welcome?.dark?.x ?: 0.0) / Welcome.DULL).coerceIn(0.0, 1.0).toFloat()
        Quat.between(now, taken, rel)
        Quat.rotate(rel, (a.left + a.right) / 2, (a.bottom + a.top) / 2, -1.0, p)
        Projection.flat(view.tanX, view.tanY, rel, p[0] + aside, p[1], p[2], (a.right - a.left) / 2, (a.top - a.bottom) / 2, tmp, matrix)
        glUseProgram(room.id); glUniformMatrix4fv(room["m"], 1, false, matrix, 0); glUniform1f(room["dull"], dull)
        if (!pattern) { glBindTexture(GL_TEXTURE_EXTERNAL_OES, cameraTexture); glUniform1i(room["t"], 0); glUniformMatrix4fv(room["uv"], 1, false, uv, 0) }
        square.draw()
    }

    /** The next drawing is on the window's sheet: middle and half size in the page's pixels, from the page's middle. */
    private fun on(with: Program, win: WebWindow, x: Float, y: Float, halfW: Float, halfH: Float, show: Double) {
        glUseProgram(with.id); glUniform1i(with["t"], 0)
        Quat.between(now, win.turn, face); toEye(win.axis, p); Projection.space(view.tanX, view.tanY, face, p[0], p[1], p[2], tmp, matrix)
        glUniformMatrix4fv(with["m"], 1, false, matrix, 0); glUniform4f(with["box"], x, y, halfW, halfH)
        glUniform1f(with["scale"], win.scale.toFloat()); glUniform1f(with["bend"], win.bend.toFloat()); glUniform1f(with["grow"], (0.86 + 0.14 * win.shown.x).toFloat())
        glUniform1f(with["show"], show.coerceIn(0.0, 1.0).toFloat())
    }

    /** So much of a window is to be seen. */
    private fun show(win: WebWindow): Double { val c = desk.cinema; return win.shown.x * win.clear * desk.faint * desk.view.x * (if (!c.on) 1.0 else if (win === c.film) c.shown * (1 - c.veil) else 1 - c.dark) * (welcome?.reveal(win.id) ?: 1.0) * (if (c.on || desk.reel?.id == win.id && desk.around) 1 - desk.peek.x.coerceIn(0.0, 1.0) else 1.0) * (if (win.playing) 1.0 else 1 - desk.aside.x.coerceIn(0.0, 1.0)) * (if (desk.reel?.id == win.id) 1.0 else 1 - round) * (1 - 0.88 * desk.call.hush.x.coerceIn(0.0, 1.0)) }
    /** Where solid pages will lie nobody sees the room: it isn't drawn there (and needn't be: its picture is the most expensive thing behind them). Before the room; uncovered() after it. */
    private fun cover() {
        if (covered) return; glEnable(GL_DEPTH_TEST); glDepthFunc(GL_ALWAYS); glDepthMask(true); glColorMask(false, false, false, false)
        for (i in desk.drawn.indices) { val win = desk.drawn[i]; if (win.seen && !win.seated && !win.rear && win !== desk.cinema.film && desk.reel?.id != win.id && layers[win.id] != null && show(win) > .9995) { on(core, win, 0f, 0f, WebWindow.W / 2f - 50, WebWindow.H / 2f - 50, 1.0); sheet.draw() } }
        glColorMask(true, true, true, true); glDepthMask(false); glDepthFunc(GL_LESS)
    }
    private fun uncovered() { glDisable(GL_DEPTH_TEST); glDepthMask(true); glInvalidateFramebuffer(GL_FRAMEBUFFER, 1, DEEP, 0) }
    private val core = Program(WindowLook.SHEET, CORE)

    private fun drawWindow(win: WebWindow, l: Layer, right: Boolean) {
        val c = desk.cinema; val show = show(win); val w2 = WebWindow.W / 2f; val h2 = WebWindow.H / 2f; val time = SystemClock.elapsedRealtime()
        if (show <= 0.002) return
        val corner = if (win.seated) 3f else if (thin) 48f else 36f; val round = if (thin) 48f else 60f
        glBindTexture(GL_TEXTURE_2D, pageOf(win))
        val high = (c.high * (if (win.seated) c.open else 1.0)).toFloat(); val broad = (c.broad * (if (win.seated) c.wide else 1.0)).toFloat()
        if (!win.seated && win.bare.x > 0.004 && (win !== c.film || c.high > 0.99)) {
        val bare = if (win.rear) 0.0 else win.bare.x.coerceIn(0.0, 1.0)
        val out = if (thin) 0f else 24f; on(glow, win, 0f, 20f, w2 + 300, h2 + 300, show * bare * (if (thin) 0.45 else 1.0)); glUniform2f(glow["area"], w2 + out, h2 + out); glUniform1f(glow["corner"], round); glUniform1f(glow["edge"], if (thin) 0f else edge); sheet.draw()

        val glass = if (thin) slim else glass; if (thin) { on(glass, win, 0f, 44f, w2 + 8, h2 + 160, show * bare); glUniform1f(glass["tools"], win.tools.x.toFloat()); glUniform1f(glass["pill"], l.pill) } else on(glass, win, 40f, 40f, w2 + 100, h2 + 128, show * bare); glUniform1i(glass["ink"], 1); glUniform1i(glass["room"], 2)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, l.bar); glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, blurred); glActiveTexture(GL_TEXTURE0)
        glUniform2f(glass["size"], pw.toFloat(), ph.toFloat()); glUniform2f(glass["area"], w2, h2); glUniform3f(glass["finger"], desk.u.toFloat() - w2, desk.v.toFloat() - h2, (if (desk.at === win) desk.finds.x else 0.0).toFloat())
        glUniform1f(glass["edge"], edge); glUniform2f(glass["thick"], thick, frost)
        glUniform1f(glass["awake"], win.awake.x.toFloat()); glUniform1f(glass["grip"], if (desk.keys.open && desk.keys.id == win.id) -4f else win.grip.x.toFloat()); glUniform1f(glass["busy"], if (l.busy) time % 1600 / 1600f + 0.001f else 0f)
        glUniform4f(glass["spot"], win.buttonX(win.lit).toFloat(), win.buttonY(win.lit).toFloat(), win.light.x.toFloat(), if (desk.at === win && desk.pressed == win.lit) 1f else 0f); sheet.draw()
        }

        // A 3D video: each eye its own. (While the cinema opens it's still a picture as any other)
        val reel = desk.reel; val m = moving; if (reel != null && reel.id == win.id && m != null && m.there && (!win.seated || c.calm || reel.cut.around) && !win.rear) {
            on(reelLook, win, 0f, 0f, w2 + 4, h2 + 4, show); reeled(reelLook, m, reel.cut, right, l.texture, !reel.cut.around); glUniform2f(reelLook["area"], w2, h2); glUniform1f(reelLook["corner"], corner); glUniform1f(reelLook["lamp"], 1f); sheet.draw(); return
        }
        on(paper, win, 0f, if (win === c.film && win.seated) (c.low * h2).toFloat() else 0f, (w2 + 4) * (if (win === c.film) broad else 1f), (h2 + 4) * (if (win === c.film) high else 1f), show); glUniform2f(paper["area"], w2, h2); glUniform1f(paper["warm"], (if (win === c.film && win.seated) c.warmth else 0.0).toFloat()); glUniform1f(paper["corner"], corner); glUniform1i(paper["room"], 2); glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, blurred); glActiveTexture(GL_TEXTURE0); glUniform2f(paper["size"], pw.toFloat(), ph.toFloat()); glUniform1f(paper["see"], if (win.seated) 0f else chosen.see.toFloat()); fun s(at: Long) = (at - Cinema.SPARK) / 1000f
        if (win === c.film && win.seated && c.piecing) glUniform3f(paper["built"], c.gathering / 1000f, s(Cinema.LANDS), s(Cinema.GROWN)) else glUniform3f(paper["built"], 0f, 0f, 0f)
        glUniform1f(paper["ready"], if (l.pages > 0 && !win.rear) 1f else 0f); glUniform1f(paper["lamp"], (if (chosen.on(Choice.DIM)) 0.72 + 0.28 * win.front.x else 1.0).toFloat())
        val age = ((time - win.touchAt) / 380f).coerceIn(0f, 1f)       // a ripple where you touched
        glUniform4f(paper["touched"], win.touchU.toFloat() - w2, win.touchV.toFloat() - h2, 20 + 80 * (1 - (1 - age) * (1 - age)), 1 - age); sheet.draw()
    }
    // What the user chose, as the drawing needs it
    private val chosen get() = desk.panel.now
    /** The room behind a menu: so much darker. */
    private val shade get() = if (thin) 0.27 else 0.42
    private val edge get() = when (chosen[Choice.GLOW]) { 0 -> 0f; 1 -> 1f; else -> 1.9f }
    private val thick get() = if (chosen[Choice.GLASS] == 1 && !thin) 0.42f else 1f
    private val frost get() = if (thin) chosen.see.toFloat() else when (chosen[Choice.GLASS]) { 0 -> 1f; 1 -> 0f; else -> 0.18f }
    private val big get() = when (chosen[Choice.CURSOR]) { 0 -> 0.65f; 1 -> 1f; else -> 1.6f }
    private fun three(at: Int, c: Int) = glUniform3f(at, (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)
    private fun drawMenu() {
        val m = desk.menu
        val s = m.sheet; if (s.shown.x <= 0.01) return
        darken(s.shown.x * shade); fun pushed(c: Menu.Card) = m.hot === c && desk.pressed == WebWindow.Part.CARD
        fun lit(c: Menu.Card) = card(s, c.x, c.y, c.halfW, c.halfH, c.halfH, 0x8ab8ff, c.hot.x, pushed(c), 0, false)
        // The one pointed at last: its light lies over the others
        val cards = m.cards; val l = tube(); val picture = if (l != null && l.pages > 0) l.texture else if (haveStill) stillTexture else 0
        for (k in 0..1) {
            for (i in m.windows.indices) { val c = m.windows[i]; if ((c === m.hot) == (k == 1)) card(s, c.x, c.y, c.halfW, c.halfH, 28.0, if (c.window === desk.front) 0xff9a5a else 0x8aa0ff, if (c.window === desk.front) maxOf(c.hot.x, 0.55) else c.hot.x, pushed(c), layers[c.window?.id]?.takeIf { it.pages > 0 }?.texture ?: 0, false) }
            for (i in cards.indices) { val c = cards[i]; if (c.show <= 0.01 || (c === m.hot) != (k == 1)) continue; val big = c === m.apps[0]
                card(s, c.x, c.y, c.halfW, c.halfH, 42.0, c.app?.color ?: 0, c.hot.x, pushed(c), if (big) picture else 0, big, 0.0, c.show); tiles[c.app?.id]?.let { write(s, it, c.x, c.y, c.halfW, c.halfH, c.show) } }
        }
        val dots = m.dots; for (i in dots.indices) { val on = (1 - abs(m.slid.x - i)).coerceIn(0.0, 1.0); card(s, dots[i].x, dots[i].y, 9 + 13 * on, 9.0, 9.0, 0xffffff, 0.0, false, 0, false, 1.0, .55 + .45 * maxOf(on, dots[i].hot.x)) }
        card(s, 0.0, Menu.PILL_Y, Menu.PILL_W, Menu.PILL_H, Menu.PILL_H, 0, 0.0, false, 0, false); lit(m.star); lit(m.gear); lit(m.phone); lit(m.film)
        write(s, menuInk, 0.0, (Menu.HIGH + Menu.LOW) / 2, Menu.LEFT + 20, (Menu.LOW - Menu.HIGH) / 2)
    }
    /** The settings, as the menu. (While you choose how bright the room is, it's shown as it will be.) */
    private fun drawPanel() {
        val m = desk.panel; val s = m.sheet; if (s.shown.x <= 0.01) return
        val c = m.cards; darken(s.shown.x * shade * (1 - m.sliding.x))
        for (k in 0..1) for (i in c.indices) if ((c[i] === m.hot) == (k == 1)) {
            // (thin: what's on is white, and the colours are shown by the dots)
            val plain = thin && (c[i].choice == Choice.COLOUR || c[i].choice == Choice.HAND_COLOUR); val color = if (thin) PALE else when (c[i].choice) { Choice.NIGHT -> 0xe0702a; Choice.HAND_COLOUR -> FULL[HAND_AS[chosen[Choice.HAND_COLOUR]]]; else -> FULL[chosen[Choice.COLOUR]] }
            card(s, c[i].x, c[i].y, c[i].halfW, c[i].halfH, 42.0, color, c[i].hot.x, c[i] === m.hot && desk.pressed == WebWindow.Part.CARD, 0, false, if (plain) 0.0 else 0.94 * c[i].lit.x.coerceIn(0.0, 1.0))
        }
        if (m.page == Panel.Page.MAIN) {
            val wide = Panel.BAR_HALF
            for (n in 0..1) {
                val x = if (n == 0) Panel.LIGHT_X else Panel.VOLUME_X; val full = if (n == 0) m.full else m.volume.x.coerceIn(0.0, 1.0); card(s, x, Panel.BAR_Y, wide, Panel.BAR_H, Panel.BAR_H, 0xffffff, 0.0, false, 0, false, 0.2)
                val half = Panel.BAR_H + (wide - Panel.BAR_H) * full; card(s, x - wide + half, Panel.BAR_Y, half, Panel.BAR_H, Panel.BAR_H, 0xffffff, 0.0, false, 0, false, 1.0)
            }
        }
        write(s, panelInk, 0.0, 0.0, Panel.HALF_W, Panel.HALF_H)
    }
    /** The keyboard: the board with its keys, your text above them, and the key you point at, bigger. */
    private fun drawKeys() {
        val k = desk.keys; val s = k.sheet; if (s.shown.x <= 0.01) return
        val w = Keyboard.HALF_W; val h = Keyboard.HALF_H; val here = desk.at === s
        val board = if (thin) slate else board
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, blurred); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, keysInk); on(board, s, 0f, 0f, w.toFloat() + 60, h.toFloat() + 70, s.shown.x); if (thin) { glUniform1i(board["room"], 1); glUniform2f(board["size"], pw.toFloat(), ph.toFloat()); glUniform2f(board["thick"], thick, frost) }; glUniform2f(board["area"], w.toFloat(), h.toFloat()); three(board["tint"], FULL[chosen[Choice.COLOUR]])
        glUniform3f(board["finger"], (desk.u - WebWindow.W / 2).toFloat(), (desk.v - WebWindow.H / 2).toFloat(), if (here) desk.finds.x.toFloat() else 0f); glUniform1f(board["grip"], s.grip.x.toFloat()); sheet.draw()
        write(s, topInk, 0.0, BoardDrawing.TOP_Y, w, BoardDrawing.TOP_H)
        val o = k.lit ?: return; val g = k.hotness.x.coerceIn(0.0, 1.0); if (g < 0.02) return
        val letter = o.kind == Keyboard.Kind.LETTER; val more = (if (letter) 28 else 6) * g * (if (desk.typing === o) 0.45 else 1.0)
        // (the outer ones grow inwards, or they'd stand over the edge)
        val hw = o.halfW + more; val hh = o.halfH + more; val x = o.x.coerceIn(hw - w + 24, w - 24 - hw)
        card(s, x, o.y, hw, hh, minOf(44 + more * .4, hh), if (thin) PALE else FULL[chosen[Choice.COLOUR]], g, desk.typing === o, 0, false, 1.0, g)
        val f = hw / o.halfW * (if (letter) 1 + .22 * g else 1.0); write(s, hotInk, x, o.y, BoardDrawing.HOT_W * f, BoardDrawing.HOT_H * f, g)
    }
    /** Time for a break: small, and a little below where you look. */
    private fun drawRest() {
        val s = desk.rest.sheet; if (s.shown.x <= 0.01) return
        card(s, 0.0, Rest.Y, Rest.W, Rest.H, Rest.H, 0xffb070, 0.35, false, 0, false); write(s, restInk, 0.0, Rest.Y, Rest.W, Rest.H)
    }
    /** Whom to call. */
    private fun drawDial() { val s = desk.dial.sheet; if (s.shown.x <= 0.01) return; darken(s.shown.x * shade); if (thin) card(s, 0.0, 0.0, Dialer.HALF_W, Dialer.HALF_H, 58.0, 0, 0.0, false, 0, false); write(s, dialInk, 0.0, 0.0, Dialer.HALF_W, Dialer.HALF_H) }
    /** Somebody calls. While it rings, all the rest steps back. */
    private fun drawCall() {
        val m = desk.call; val s = m.sheet; darken(m.hush.x * 0.72); if (s.shown.x <= 0.01) return
        if (thin) CallDrawing.plate(m).let { (y, w, h, round) -> card(s, 0.0, y, w, h, round, 0, 0.0, false, 0, false) }
        write(s, callInk, 0.0, 0.0, m.inkW, m.inkH)
    }
    private fun tube(): Layer? { for (i in desk.windows.indices.reversed()) { val w = desk.windows[i]; if (w.app == App.YOUTUBE) return layers[w.id] }; return null }
    private fun card(s: WebWindow, x: Double, y: Double, halfW: Double, halfH: Double, corner: Double, color: Int, hot: Double, push: Boolean, texture: Int, big: Boolean, fill: Double = 0.0, show: Double = 1.0) {
        val cardLook = if (thin) slab else cardLook
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, blurred); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, if (texture != 0) texture else blurred)
        on(cardLook, s, x.toFloat(), y.toFloat(), halfW.toFloat() + 60, halfH.toFloat() + 60, s.shown.x * show); glUniform1f(cardLook["fill"], fill.toFloat()); glUniform1i(cardLook["room"], 1); glUniform2f(cardLook["size"], pw.toFloat(), ph.toFloat())
        glUniform4f(cardLook["card"], x.toFloat(), y.toFloat(), halfW.toFloat(), halfH.toFloat()); glUniform1f(cardLook["corner"], corner.toFloat())
        glUniform2f(cardLook["thick"], thick, frost); three(cardLook["tint"], color); glUniform1f(cardLook["hot"], hot.coerceIn(0.0, 1.0).toFloat()); glUniform1f(cardLook["push"], if (push) 1f else 0f)
        glUniform2f(cardLook["pic"], if (texture != 0) 1f else 0f, if (big) 1f else 0f); sheet.draw()
    }
    private fun write(s: WebWindow, texture: Int, x: Double, y: Double, halfW: Double, halfH: Double, show: Double = 1.0) {
        glBindTexture(GL_TEXTURE_2D, texture); on(ink, s, x.toFloat(), y.toFloat(), halfW.toFloat(), halfH.toFloat(), s.shown.x * show)
        glUniform4f(ink["card"], x.toFloat(), y.toFloat(), halfW.toFloat(), halfH.toFloat()); sheet.draw()
    }

    /** A long strip, cut across so it can bend. */
    private fun strip(n: Int) = Mesh(FloatArray((n + 1) * 4) { i -> val k = i / 4 * 2f / n - 1; when (i % 4) { 0, 2 -> k; 1 -> -1f; else -> 1f } },
        ShortArray(n * 6) { i -> (i / 6 * 2 + intArrayOf(0, 1, 2, 2, 1, 3)[i % 6]).toShort() }, 2)

    /** A place in the room, as seen from the eye. */
    private fun toEye(at: DoubleArray, out: DoubleArray) {
        rel[0] = -now[0]; rel[1] = -now[1]; rel[2] = -now[2]; rel[3] = now[3]
        Quat.rotate(rel, at[0] - eye[0], at[1] - eye[1], at[2] - eye[2], out)
    }

    /** Your hand's bones, thin and see-through, over the window that hides it; as far away as the window, so both are sharp. */
    private fun drawHand(far: Double, r: DoubleArray) {
        val line = when (chosen[Choice.HAND]) { 0 -> return; 1 -> BONE; else -> 2.2 * BONE } / view.zoom
        glUseProgram(bone.id); three(bone["tint"], LINES[chosen[Choice.HAND_COLOUR]]); val n = Hand.BONES
        for (i in n.indices step 2) {
            place(r, n[i], far, a); place(r, n[i + 1], far, b)
            if (a[2] > -0.1 || b[2] > -0.1) continue
            val dx = b[0] - a[0]; val dy = b[1] - a[1]; val l = hypot(dx, dy); if (l < 1e-6) continue
            val k = line * far / l
            Projection.line(view.tanX, view.tanY, a, b, dx * k, dy * k, matrix); glUniformMatrix4fv(bone["m"], 1, false, matrix, 0); square.draw()
        }
    }
    private fun place(r: DoubleArray, i: Int, far: Double, out: DoubleArray) {
        val x = r[i * 3]; val y = r[i * 3 + 1]; val z = r[i * 3 + 2]; val k = far / sqrt(x * x + y * y + z * z)
        p[0] = middle[0] + x * k; p[1] = middle[1] + y * k; p[2] = middle[2] + z * k; toEye(p, out)
    }

    fun close() { camera.release(); layers.values.forEach { it.page.release() }; moving?.page?.release() }   // (the rest goes with the OpenGL context)

    companion object {
        /** The colours to choose: blue, violet, pink, orange, green, silver. Filled (white words are read on them), and as light. */
        val FULL = intArrayOf(0x3f7ff0, 0x8559e6, 0xd2487f, 0xcf621f, 0x2c9160, 0x7b818e); private val BRIGHT = intArrayOf(0x409eff, 0xa57bff, 0xff6fa8, 0xff9145, 0x4fd994, 0xdfe4ee)
        /** The hand: white, then blue, violet, pink, orange, green; and which of FULL shows that. */
        private val LINES = intArrayOf(0xbfebff, 0x409eff, 0xa57bff, 0xff6fa8, 0xff9145, 0x4fd994); val HAND_AS = intArrayOf(5, 0, 1, 2, 3, 4)
        private const val PALE = 0xf4f1ec
        private const val WAVE = 240; const val DOTS = 340; const val MOTES = 44; const val SPARKS = 54; const val SAY_W = 900f; const val SAY_H = 210f
        /** In the box so many times more points than the screen has: through the lenses every one is seen, and letters stay crisp. */
        private const val FINE = 1.5
        /** The room is looked at as if so far away (m): as the windows. And the usual size: as in 0.12.4, where the lens was a wrong one, and 6 % more (the user's wish, 30 December 2026). */
        private const val ROOM_FAR = 2.0; private const val USUAL = 0.94
        private const val EYES = 0.063; const val NECK_UP = 0.075; const val NECK_FORWARD = 0.08; const val BONE = 0.0035; const val BACK = 192
        private val DEFAULT = CameraAngle(-0.46, 0.46, -0.62, 0.62)

        private const val FLAT = """#version 300 es
            layout(location = 0) in vec2 a; uniform mat4 m; out vec2 v;
            void main() { v = a * .5 + .5; gl_Position = m * vec4(a, 0., 1.); }"""
        private const val COPY = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float; in vec2 v; uniform samplerExternalOES t; uniform mat4 uv; out vec4 o;
            void main() { o = vec4(texture(t, (uv * vec4(v, 0., 1.)).xy).rgb, 1.); }"""
        private const val CORE = """#version 300 es
            precision mediump float; out vec4 o; void main() { o = vec4(0.); }"""
        private const val PLATE = """#version 300 es
            precision mediump float; in vec2 v; uniform sampler2D t; out vec4 o;
            void main() { o = texture(t, vec2(v.x, 1. - v.y)); }"""
        private const val DIM = """#version 300 es
            precision mediump float; in vec2 v; uniform float show; uniform vec3 c; out vec4 o;
            void main() { o = vec4(c, show); }"""
        private const val BONE_F = """#version 300 es
            precision mediump float; in vec2 v; uniform vec3 tint; out vec4 o;
            void main() { float k = (1. - smoothstep(.5, 1., abs(v.y * 2. - 1.))) * .55; o = vec4(tint * k, k); }"""
        // The room's picture fades out at its edges
        private const val FADE = "vec2 e = smoothstep(vec2(0.), vec2(.05), v) * smoothstep(vec2(0.), vec2(.05), 1. - v);"
        // Without most of its colours, and flatter
        private const val GREY = "c = mix(c, vec3(dot(c, vec3(.3, .59, .11))) * vec3(.92, .97, 1.08) * .85, dull * .85);"
        private val ROOM = room("""// Four looks for each point of the screen: a sharper picture than the screen would shimmer with one
              vec2 x = dFdx(p) * .25; vec2 y = dFdy(p) * .25;
              vec3 c = (texture(t, p + x + y).rgb + texture(t, p + x - y).rgb + texture(t, p - x + y).rgb + texture(t, p - x - y).rgb) * .25;""")
        /** In the box it's shown larger than it was taken: one look sees all there is, and three more would take a third of the graphics chip's time (1 January 2027). */
        private val ROOM_NEAR = room("vec3 c = texture(t, p).rgb;")
        private fun room(look: String) = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float; in vec2 v; uniform samplerExternalOES t; uniform mat4 uv; uniform float dull; out vec4 o;
            void main() { $FADE vec2 p = (uv * vec4(v, 0., 1.)).xy; $look
              $GREY o = vec4(c * e.x * e.y, 1.); }"""
        // For tests: a grid in place of the camera (so a screenshot shows nobody's room)
        private const val PATTERN = """#version 300 es
            precision highp float; in vec2 v; uniform float dull; out vec4 o;
            void main() { $FADE vec2 g = abs(fract(v * vec2(12., 16.)) - .5); float l = step(.47, max(g.x, g.y));
              vec3 c = mix(vec3(.1, .13, .2) + vec3(v, 0.) * .25, vec3(.9), l); $GREY o = vec4(c * e.x * e.y, 1.); }"""
        // A small screen of the globe: a picture, its edge glowing. cut: which part of the sheet; look: how much to see, how much a window, its colour, seen from behind
        private const val TILE = """#version 300 es
            precision highp float; in vec2 v; uniform sampler2D t; uniform vec4 cut; uniform vec4 look; out vec4 o;
            void main() { vec2 q = (v * 2. - 1.) * vec2(1.16, 1.28); vec2 half2 = vec2(1., .5625); vec2 p = q * half2; float corner = mix(.13, .0375, look.y);
              vec2 d = abs(p) - half2 + corner; float r = length(max(d, 0.)) + min(max(d.x, d.y), 0.) - corner; float w = fwidth(r) + .0001; float inside = 1. - smoothstep(-w, w, r);
              vec2 uv = q * .5 + .5; uv.y = 1. - uv.y; if (look.w > .5) uv.x = 1. - uv.x; vec3 pic = texture(t, cut.xy + clamp(uv, .004, .996) * cut.zw).rgb * (look.w > .5 ? .22 : 1.);
              vec3 c = mix(mix(vec3(.2, .52, 1.), vec3(.66, .4, 1.), smoothstep(0., .5, look.z)), vec3(1., .6, .32), smoothstep(.5, 1., look.z));
              float rim = exp(-abs(r) * 46.) * .9 + exp(-max(r, 0.) * 17.) * .32 * (1. - inside); float edge = (1. - smoothstep(.10, .15, r));
              o = vec4((pic * inside * .94 + c * rim * (look.w > .5 ? .45 : 1.) * edge), inside) * look.x; }"""
        // A light: a bright middle, a soft glow, and fine rays when asked. look: how bright, rays, how warm. It only adds light
        private const val STAR = """#version 300 es
            precision highp float; in vec2 v; uniform vec3 look; out vec4 o;
            void main() { vec2 q = v * 2. - 1.; float r = length(q); float edge = 1. - smoothstep(.6, 1., r);
              float g = exp(-r * r * 200.) * 1.1 + exp(-r * 7.5) * .42; float x = exp(-abs(q.y) * 60.) * exp(-abs(q.x) * 4.5) + exp(-abs(q.x) * 60.) * exp(-abs(q.y) * 4.5);
              vec3 c = mix(vec3(.62, .82, 1.), vec3(1., .70, .42), look.z); vec3 l = c * (g + x * look.y * .75) + vec3(exp(-r * r * 420.));
              o = vec4(l * edge * look.x, 0.); }"""
        // The lens setup: half a line for each eye, upright or lying; or a grid. Below, a light: grey no hand, white a hand, orange pinched
        private const val FIT = """#version 300 es
            precision highp float; in vec2 v; uniform vec2 reach; uniform float off; uniform float side; uniform int kind; uniform float hand; out vec4 o;
            float bar(vec2 q, vec2 size) { vec2 e = abs(q) - size; float w = fwidth(q.x) + .0001; return 1. - smoothstep(-w, w, max(e.x, e.y)); }
            void main() { vec2 q = (v * 2. - 1.) * reach; q.x -= off; vec3 c = vec3(0.); vec3 mine = side > 0. ? vec3(.62, .84, 1.) : vec3(1., .66, .40);
              if (kind == 0) c = mine * max(bar(q - vec2(0., .19 * side), vec2(.005, .17)), bar(q - vec2(0., .36 * side), vec2(.03, .005)));
              else if (kind == 1) c = mine * max(bar(q + vec2(.21 * side, 0.), vec2(.17, .005)), bar(q + vec2(.38 * side, 0.), vec2(.005, .03)));
              else { vec2 g = abs(fract(q / .15 + .5) - .5) * .15; float w = fwidth(q.x) + .0005; float l = 1. - smoothstep(.0015, .0015 + w, min(g.x, g.y));
                c = vec3(.55, .72, .9) * l * (1. - smoothstep(.85, 1., max(abs(q.x), abs(q.y)))) * (q.y < -.35 && q.y > -.69 && abs(q.x) < .64 ? 0. : 1.); }
              vec2 h = q - vec2(0., -.72); float r = length(h); float w2 = fwidth(h.x) + .0005; if (kind > 1 || side > 0.) c = mix(c, hand > 1.5 ? vec3(1., .6, .35) : hand > .5 ? vec3(1.) : vec3(.3), 1. - smoothstep(.014, .014 + w2, r));
              o = vec4(c, 1.); }"""
        /** The hall's net: so many fields, as in its file. */
        private val DEEP = intArrayOf(GL_DEPTH_ATTACHMENT)
        private val LIGHTS = arrayOf("lamps", "upper", "lower", "tint", "dist", "fine")
        const val HALL_W = 640; const val HALL_H = 320; const val SMALL_W = 192; const val SMALL_H = 112; private const val ARC = 14
        /** Where the words in the controls' windows are, and half their height (see BoothDrawing). */
        const val LINE_Y = 590.0; const val UPPER_Y = 58.0; const val LINE_H = 60.0
        /** Than it was worked out: through the box's lenses it looked too dark. */
        const val BRIGHTER = 1.8
        private const val WORDS = """#version 300 es
            precision mediump float; in vec2 v; uniform sampler2D t; out vec4 o; void main() { o = texture(t, vec2(v.x, 1. - v.y)); }"""
        private const val LENS_V = """#version 300 es
            layout(location = 0) in vec2 a; layout(location = 1) in vec2 d; uniform mat3 turn; uniform vec2 reach; uniform float colour; uniform float zoom;
            out vec2 r; out vec2 g; out vec2 b;
            vec2 at(float s) { vec3 p = turn * vec3(d * s / zoom, -1.); return p.xy / max(-p.z, .01) / reach * .5 + .5; }
            void main() { r = at(1. - colour); g = at(1.); b = at(1. + colour); gl_Position = vec4(a, 0., 1.); }"""
        private const val LENS_F = """#version 300 es
            precision highp float; in vec2 r; in vec2 g; in vec2 b; uniform sampler2D t; uniform float edge; uniform vec3 night; out vec4 o;
            void main() { vec2 e = smoothstep(vec2(0.), vec2(edge), g) * smoothstep(vec2(0.), vec2(edge), 1. - g);
              o = vec4(vec3(texture(t, r).r, texture(t, g).g, texture(t, b).b) * night * e.x * e.y, 1.); }"""
    }
}
