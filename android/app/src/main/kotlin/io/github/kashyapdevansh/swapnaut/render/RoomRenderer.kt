package io.github.kashyapdevansh.swapnaut.render

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import android.os.SystemClock
import io.github.kashyapdevansh.swapnaut.core.CameraAngle
import io.github.kashyapdevansh.swapnaut.core.Clock
import io.github.kashyapdevansh.swapnaut.core.Desk
import io.github.kashyapdevansh.swapnaut.core.Hand
import io.github.kashyapdevansh.swapnaut.core.HandLook
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Projection
import io.github.kashyapdevansh.swapnaut.core.Quat
import io.github.kashyapdevansh.swapnaut.core.ViewSetup
import io.github.kashyapdevansh.swapnaut.core.WebWindow
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.math.roundToInt

/* Draws one frame: the scene for each eye into a texture, then both onto the screen, bent for the lenses and turned by how
   far the head went on in the meantime. All on the drawing thread; makes no new objects. */
class RoomRenderer(private val view: ViewSetup, private val angle: CameraAngle?, private val head: HeadTrack, private val desk: Desk, private val w: Int, private val h: Int, private val pattern: Boolean) {
    /** The camera writes into this. */
    val camera: SurfaceTexture
    private val cameraTexture = newTexture(GL_TEXTURE_EXTERNAL_OES)
    /** The website draws into this. */
    val page: SurfaceTexture
    private val pageRaw = newTexture(GL_TEXTURE_EXTERNAL_OES)
    private val pageTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val pageFrame = IntArray(1)
    private val barTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    /** The room once more, tiny: what shows through the frosted glass. */
    private val backTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR); private val backFrame = IntArray(1); private val bh: Int
    private val sheet = strip(48)
    private val square = Mesh(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f), shortArrayOf(0, 1, 2, 2, 1, 3), 2)
    private val screens = List(view.eyes) { view.mesh(it).let { m -> Mesh(m.vertices, m.indices, 2, 2) } }
    private val room = Program(FLAT, if (pattern) PATTERN else ROOM)
    private val glow = Program(WindowLook.SHEET, WindowLook.GLOW); private val glass = Program(WindowLook.SHEET, WindowLook.GLASS)
    private val paper = Program(WindowLook.SHEET, WindowLook.PAGE); private val ring = Program(WindowLook.SHEET, WindowLook.RING)
    private val copy = Program(FLAT, COPY)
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
        val k = view.pixelsPerTan(w)
        pw = (2 * view.tanX * k).roundToInt().coerceIn(64, most[0]); ph = (2 * view.tanY * k).roundToInt().coerceIn(64, most[0])
        eyeTextures = IntArray(view.eyes) { newTexture(GL_TEXTURE_2D).also { glTexStorage2D(GL_TEXTURE_2D, 1, GL_RGBA8, pw, ph) } }
        glGenFramebuffers(view.eyes, frames, 0)
        for (i in frames.indices) {
            glBindFramebuffer(GL_FRAMEBUFFER, frames[i]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, eyeTextures[i], 0)
            check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "framebuffer" }
        }
        page = SurfaceTexture(pageRaw).also { it.setDefaultBufferSize(WebWindow.W, WebWindow.H) }
        glBindTexture(GL_TEXTURE_2D, pageTexture); glTexStorage2D(GL_TEXTURE_2D, 11, GL_RGBA8, WebWindow.W, WebWindow.H)
        glGenFramebuffers(1, pageFrame, 0); glBindFramebuffer(GL_FRAMEBUFFER, pageFrame[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, pageTexture, 0)
        glClearColor(.06f, .07f, .11f, 1f); glClear(GL_COLOR_BUFFER_BIT); glBindTexture(GL_TEXTURE_2D, pageTexture); glGenerateMipmap(GL_TEXTURE_2D)
        bh = (BACK * ph / pw).coerceIn(16, 4 * BACK)
        glBindTexture(GL_TEXTURE_2D, backTexture); glTexStorage2D(GL_TEXTURE_2D, 4, GL_RGBA8, BACK, bh)
        glGenFramebuffers(1, backFrame, 0); glBindFramebuffer(GL_FRAMEBUFFER, backFrame[0]); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, backTexture, 0)
        glDisable(GL_DEPTH_TEST); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glClearColor(0f, 0f, 0f, 1f)
    }

    fun setBar(b: android.graphics.Bitmap) = upload(barTexture, b)

    /** The page changed: into an ordinary texture, with smaller copies, so its letters don't flicker. */
    private fun takePage() {
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_EXTERNAL_OES, pageRaw); page.updateTexImage(); page.getTransformMatrix(uv2)
        glBindFramebuffer(GL_FRAMEBUFFER, pageFrame[0]); glViewport(0, 0, WebWindow.W, WebWindow.H)
        glUseProgram(copy.id); glUniform1i(copy["t"], 0); glUniformMatrix4fv(copy["m"], 1, false, same, 0); glUniformMatrix4fv(copy["uv"], 1, false, uv2, 0); square.draw()
        glBindTexture(GL_TEXTURE_2D, pageTexture); glGenerateMipmap(GL_TEXTURE_2D)
        pages++
    }
    private val uv2 = FloatArray(16); private val same = FloatArray(16).also { android.opengl.Matrix.setIdentityM(it, 0) }
    var pages = 0L; private set

    /** seen: when this frame will be seen (elapsedRealtimeNanos); look: the hand model's newest result, if there is one. */
    fun draw(seen: Long, newPicture: Boolean, newPage: Boolean, look: HandLook?) {
        if (newPicture) {
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_EXTERNAL_OES, cameraTexture); camera.updateTexImage(); camera.getTransformMatrix(uv)
            pictureTime = Clock.toReal(camera.timestamp, SystemClock.elapsedRealtimeNanos(), System.nanoTime()) + toMiddle
            pictures++
        }
        if (newPage) takePage()
        Quat.axis(0.0, 0.0, 1.0, -rotation * PI / 180, screenTurn)
        head.predict(seen, now); Quat.mul(now, screenTurn, now)
        val shown = pattern || (pictures > 0 && angle != null)
        if (shown) { if (pattern) head.at(seen, taken) else { head.at(pictureTime, taken); pictureAge = seen - pictureTime } }
        if (look != null) { head.at(look.taken, from); Quat.axis(0.0, 0.0, 1.0, -look.rotation * PI / 180, rel); Quat.mul(from, rel, from) }
        // The eyes sit in front of and above the neck, so turning moves them a little too
        Quat.rotate(now, 0.0, NECK_UP, -NECK_FORWARD, middle); middle[1] -= NECK_UP
        desk.frame(SystemClock.elapsedRealtime(), now, middle, look, from, pictureTime / 1_000_000)

        // (the same blur for both eyes: it has no depth)
        glActiveTexture(GL_TEXTURE0)
        if (shown) {
            glViewport(0, 0, BACK, bh); glBindFramebuffer(GL_FRAMEBUFFER, backFrame[0]); glClear(GL_COLOR_BUFFER_BIT); drawRoom()
            glBindTexture(GL_TEXTURE_2D, backTexture); glGenerateMipmap(GL_TEXTURE_2D)
        }
        glViewport(0, 0, pw, ph)
        for (e in 0 until view.eyes) {
            glBindFramebuffer(GL_FRAMEBUFFER, frames[e]); glClear(GL_COLOR_BUFFER_BIT)
            if (shown) drawRoom()
            Quat.rotate(now, if (view.eyes == 1) 0.0 else (e - 0.5) * EYES, 0.0, 0.0, eye); for (i in 0..2) eye[i] += middle[i]
            glEnable(GL_BLEND); val win = desk.window
            drawWindow(win)
            if (desk.hand.visible) drawHand(win.far * 0.97)
            if (desk.finds.x > 0.01) {
                val x = (desk.u - WebWindow.W / 2).toFloat(); val y = (desk.v - WebWindow.H / 2).toFloat()
                on(ring, win, x, y, 60f, 60f, desk.finds.x); glUniform2f(ring["at"], x, y); glUniform1f(ring["near"], desk.near.x.toFloat()); glUniform1f(ring["down"], desk.press.x.toFloat()); sheet.draw()
            }
            glDisable(GL_BLEND)
        }

        // Late correction: where is the head now?
        head.predict(seen, later); Quat.mul(later, screenTurn, later)
        Quat.between(now, later, rel); Projection.turn(rel, tmp, turn)
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glViewport(0, 0, w, h); glClear(GL_COLOR_BUFFER_BIT)
        glUseProgram(lens.id); glUniform1i(lens["t"], 0)
        glUniformMatrix3fv(lens["turn"], 1, false, turn, 0); glUniform2f(lens["reach"], view.tanX.toFloat(), view.tanY.toFloat())
        glUniform1f(lens["colour"], if (view.vr) view.lens.colour.toFloat() else 0f); glUniform1f(lens["edge"], if (view.vr) 0.03f else 0.0001f)
        for (e in 0 until view.eyes) {
            glViewport(e * w / view.eyes, 0, w / view.eyes, h)
            glBindTexture(GL_TEXTURE_2D, eyeTextures[e]); screens[e].draw()
        }
    }

    /** The camera's picture, in the direction the phone pointed when it was taken. */
    private fun drawRoom() {
        val a = angle ?: DEFAULT
        Quat.between(now, taken, rel)
        Quat.rotate(rel, (a.left + a.right) / 2, (a.bottom + a.top) / 2, -1.0, p)
        Projection.flat(view.tanX, view.tanY, rel, p[0], p[1], p[2], (a.right - a.left) / 2, (a.top - a.bottom) / 2, tmp, matrix)
        glUseProgram(room.id); glUniformMatrix4fv(room["m"], 1, false, matrix, 0)
        if (!pattern) { glBindTexture(GL_TEXTURE_EXTERNAL_OES, cameraTexture); glUniform1i(room["t"], 0); glUniformMatrix4fv(room["uv"], 1, false, uv, 0) }
        square.draw()
    }

    /** The next drawing is on the window's sheet: middle and half size in the page's pixels, from the page's middle. */
    private fun on(with: Program, win: WebWindow, x: Float, y: Float, halfW: Float, halfH: Float, show: Double) {
        glUseProgram(with.id); glUniform1i(with["t"], 0)
        Quat.between(now, win.turn, face); a.fill(0.0); toEye(a, p); Projection.space(view.tanX, view.tanY, face, p[0], p[1], p[2], tmp, matrix)
        glUniformMatrix4fv(with["m"], 1, false, matrix, 0); glUniform4f(with["box"], x, y, halfW, halfH)
        glUniform1f(with["scale"], win.scale.toFloat()); glUniform1f(with["bend"], win.far.toFloat()); glUniform1f(with["grow"], (0.86 + 0.14 * desk.shown.x).toFloat())
        glUniform1f(with["show"], show.coerceIn(0.0, 1.0).toFloat())
    }

    private fun drawWindow(win: WebWindow) {
        val show = desk.shown.x; val w2 = WebWindow.W / 2f; val h2 = WebWindow.H / 2f; val time = SystemClock.elapsedRealtime()
        glBindTexture(GL_TEXTURE_2D, pageTexture)
        on(glow, win, 0f, 20f, w2 + 300, h2 + 300, show); glUniform2f(glow["area"], w2 + 24, h2 + 24); glUniform1f(glow["corner"], 60f); sheet.draw()

        on(glass, win, 40f, 40f, w2 + 100, h2 + 128, show); glUniform1i(glass["ink"], 1); glUniform1i(glass["room"], 2)
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, barTexture); glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, backTexture); glActiveTexture(GL_TEXTURE0)
        glUniform2f(glass["size"], pw.toFloat(), ph.toFloat()); glUniform2f(glass["area"], w2, h2); glUniform3f(glass["finger"], desk.u.toFloat() - w2, desk.v.toFloat() - h2, desk.finds.x.toFloat())
        glUniform1f(glass["awake"], desk.awake.x.toFloat()); glUniform1f(glass["grip"], desk.grip.x.toFloat()); glUniform1f(glass["busy"], if (busy) time % 1600 / 1600f + 0.001f else 0f)
        glUniform4f(glass["spot"], win.buttonX(desk.lit).toFloat(), win.buttonY(desk.lit).toFloat(), desk.light.x.toFloat(), if (desk.pressed == desk.lit) 1f else 0f); sheet.draw()

        on(paper, win, 0f, 0f, w2 + 4, h2 + 4, show); glUniform2f(paper["area"], w2, h2); glUniform1f(paper["corner"], 36f); glUniform1f(paper["ready"], if (pages > 0) 1f else 0f)
        val age = ((time - desk.touchAt) / 380f).coerceIn(0f, 1f)       // a ripple where you touched
        glUniform4f(paper["touched"], desk.touchU.toFloat() - w2, desk.touchV.toFloat() - h2, 20 + 80 * (1 - (1 - age) * (1 - age)), 1 - age); sheet.draw()
    }
    /** The page is loading. */
    @Volatile var busy = false

    /** A long strip, cut across so it can bend. */
    private fun strip(n: Int) = Mesh(FloatArray((n + 1) * 4) { i -> val k = i / 4 * 2f / n - 1; when (i % 4) { 0, 2 -> k; 1 -> -1f; else -> 1f } },
        ShortArray(n * 6) { i -> (i / 6 * 2 + intArrayOf(0, 1, 2, 2, 1, 3)[i % 6]).toShort() }, 2)

    /** A place in the room, as seen from the eye. */
    private fun toEye(at: DoubleArray, out: DoubleArray) {
        rel[0] = -now[0]; rel[1] = -now[1]; rel[2] = -now[2]; rel[3] = now[3]
        Quat.rotate(rel, at[0] - eye[0], at[1] - eye[1], at[2] - eye[2], out)
    }

    /** Your hand's bones, thin and see-through, over the window that hides it; as far away as the window, so both are sharp. */
    private fun drawHand(far: Double) {
        glUseProgram(bone.id); val r = desk.hand.room; val n = Hand.BONES
        for (i in n.indices step 2) {
            place(r, n[i], far, a); place(r, n[i + 1], far, b)
            if (a[2] > -0.1 || b[2] > -0.1) continue
            val dx = b[0] - a[0]; val dy = b[1] - a[1]; val l = hypot(dx, dy); if (l < 1e-6) continue
            val k = BONE * far / l
            Projection.line(view.tanX, view.tanY, a, b, dx * k, dy * k, matrix); glUniformMatrix4fv(bone["m"], 1, false, matrix, 0); square.draw()
        }
    }
    private fun place(r: DoubleArray, i: Int, far: Double, out: DoubleArray) {
        val x = r[i * 3]; val y = r[i * 3 + 1]; val z = r[i * 3 + 2]; val k = far / kotlin.math.sqrt(x * x + y * y + z * z)
        p[0] = middle[0] + x * k; p[1] = middle[1] + y * k; p[2] = middle[2] + z * k; toEye(p, out)
    }

    fun close() { camera.release(); page.release() }   // (the rest goes with the OpenGL context)

    private companion object {
        const val EYES = 0.063; const val NECK_UP = 0.075; const val NECK_FORWARD = 0.08; const val BONE = 0.0035; const val BACK = 192
        val DEFAULT = CameraAngle(-0.46, 0.46, -0.62, 0.62)

        const val FLAT = """#version 300 es
            layout(location = 0) in vec2 a; uniform mat4 m; out vec2 v;
            void main() { v = a * .5 + .5; gl_Position = m * vec4(a, 0., 1.); }"""
        const val COPY = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float; in vec2 v; uniform samplerExternalOES t; uniform mat4 uv; out vec4 o;
            void main() { o = vec4(texture(t, (uv * vec4(v, 0., 1.)).xy).rgb, 1.); }"""
        const val BONE_F = """#version 300 es
            precision mediump float; in vec2 v; out vec4 o;
            void main() { float k = (1. - smoothstep(.5, 1., abs(v.y * 2. - 1.))) * .55; o = vec4(vec3(.75, .92, 1.) * k, k); }"""
        // The room's picture fades out at its edges
        const val FADE = "vec2 e = smoothstep(vec2(0.), vec2(.05), v) * smoothstep(vec2(0.), vec2(.05), 1. - v);"
        const val ROOM = """#version 300 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision highp float; in vec2 v; uniform samplerExternalOES t; uniform mat4 uv; out vec4 o;
            void main() { $FADE o = vec4(texture(t, (uv * vec4(v, 0., 1.)).xy).rgb * e.x * e.y, 1.); }"""
        // For tests: a grid in place of the camera (so a screenshot shows nobody's room)
        const val PATTERN = """#version 300 es
            precision highp float; in vec2 v; out vec4 o;
            void main() { $FADE vec2 g = abs(fract(v * vec2(12., 16.)) - .5); float l = step(.47, max(g.x, g.y));
              o = vec4(mix(vec3(.1, .13, .2) + vec3(v, 0.) * .25, vec3(.9), l) * e.x * e.y, 1.); }"""
        const val LENS_V = """#version 300 es
            layout(location = 0) in vec2 a; layout(location = 1) in vec2 d; uniform mat3 turn; uniform vec2 reach; uniform float colour;
            out vec2 r; out vec2 g; out vec2 b;
            vec2 at(float s) { vec3 p = turn * vec3(d * s, -1.); return p.xy / max(-p.z, .01) / reach * .5 + .5; }
            void main() { r = at(1. - colour); g = at(1.); b = at(1. + colour); gl_Position = vec4(a, 0., 1.); }"""
        const val LENS_F = """#version 300 es
            precision highp float; in vec2 r; in vec2 g; in vec2 b; uniform sampler2D t; uniform float edge; out vec4 o;
            void main() { vec2 e = smoothstep(vec2(0.), vec2(edge), g) * smoothstep(vec2(0.), vec2(edge), 1. - g);
              o = vec4(vec3(texture(t, r).r, texture(t, g).g, texture(t, b).b) * e.x * e.y, 1.); }"""
    }
}
