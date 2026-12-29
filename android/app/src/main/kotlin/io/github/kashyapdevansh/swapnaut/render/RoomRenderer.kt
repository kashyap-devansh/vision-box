package io.github.kashyapdevansh.swapnaut.render

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext.GL_TEXTURE_EXTERNAL_OES
import android.opengl.GLES30.*
import android.os.SystemClock
import io.github.kashyapdevansh.swapnaut.core.CameraAngle
import io.github.kashyapdevansh.swapnaut.core.Clock
import io.github.kashyapdevansh.swapnaut.core.HeadTrack
import io.github.kashyapdevansh.swapnaut.core.Projection
import io.github.kashyapdevansh.swapnaut.core.Quat
import io.github.kashyapdevansh.swapnaut.core.ViewSetup
import kotlin.math.PI
import kotlin.math.roundToInt

/* Draws one frame: the scene for each eye into a texture, then both onto the screen, bent for the lenses and turned by how
   far the head went on in the meantime. All on the drawing thread; makes no new objects. */
class RoomRenderer(private val view: ViewSetup, private val angle: CameraAngle?, private val head: HeadTrack, private val w: Int, private val h: Int, private val pattern: Boolean) {
    /** The camera writes into this. */
    val camera: SurfaceTexture
    private val cameraTexture = newTexture(GL_TEXTURE_EXTERNAL_OES)
    private val panelTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    private val ringTexture = newTexture(GL_TEXTURE_2D, GL_LINEAR_MIPMAP_LINEAR)
    private val square = Mesh(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f), shortArrayOf(0, 1, 2, 2, 1, 3), 2)
    private val screens = List(view.eyes) { view.mesh(it).let { m -> Mesh(m.vertices, m.indices, 2, 2) } }
    private val room = Program(FLAT, if (pattern) PATTERN else ROOM)
    private val flat = Program(FLAT, PICTURE)
    private val lens = Program(LENS_V, LENS_F)
    private val pw: Int; private val ph: Int           // an eye's picture, in pixels
    private val eyeTextures: IntArray; private val frames = IntArray(view.eyes)

    private val now = Quat.identity(); private val later = Quat.identity(); private val taken = Quat.identity()
    private val screenTurn = Quat.identity(); private val rel = Quat.identity(); private val face = Quat.identity()
    private val place = Quat.identity(); private val tmp = DoubleArray(3); private val eye = DoubleArray(3); private val p = DoubleArray(3)
    private val matrix = FloatArray(16); private val turn = FloatArray(9); private val uv = FloatArray(16)

    private var front = 0.0; private var frontUp = 0.0; private var fronted = false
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
        upload(ringTexture, ring())
        glDisable(GL_DEPTH_TEST); glBlendFunc(GL_ONE, GL_ONE_MINUS_SRC_ALPHA); glClearColor(0f, 0f, 0f, 1f)
    }

    fun setPanel(b: android.graphics.Bitmap) = upload(panelTexture, b)

    /** Everything back in front of you, with the next frame. */
    fun toFront() { fronted = false }

    fun draw(seen: Long, newPicture: Boolean) {
        if (newPicture) {
            glBindTexture(GL_TEXTURE_EXTERNAL_OES, cameraTexture); camera.updateTexImage(); camera.getTransformMatrix(uv)
            pictureTime = Clock.toReal(camera.timestamp, SystemClock.elapsedRealtimeNanos(), System.nanoTime()) + toMiddle
            pictures++
        }
        Quat.axis(0.0, 0.0, 1.0, -rotation * PI / 180, screenTurn)
        head.predict(seen, now); Quat.mul(now, screenTurn, now)
        // For the first second it stays before your eyes, while you lift the phone; then it's left where it is
        if (!fronted) { front = Quat.yaw(now); frontUp = Quat.pitch(now).coerceIn(-STEEP, STEEP); fronted = head.readings > SETTLED }
        val shown = pattern || (pictures > 0 && angle != null)
        if (shown) { if (pattern) head.at(seen, taken) else { head.at(pictureTime, taken); pictureAge = seen - pictureTime } }

        glViewport(0, 0, pw, ph); glActiveTexture(GL_TEXTURE0)
        for (e in 0 until view.eyes) {
            glBindFramebuffer(GL_FRAMEBUFFER, frames[e]); glClear(GL_COLOR_BUFFER_BIT)
            if (shown) drawRoom()
            // The eyes sit in front of and above the neck, so turning moves them a little too
            Quat.rotate(now, if (view.eyes == 1) 0.0 else (e - 0.5) * EYES, NECK_UP, -NECK_FORWARD, eye); eye[1] -= NECK_UP
            glUseProgram(flat.id); glUniform1i(flat["t"], 0); glEnable(GL_BLEND)
            glBindTexture(GL_TEXTURE_2D, ringTexture)
            for (i in 0 until RINGS) thing(front + i * 2 * PI / RINGS, 0.0, 3.0, -0.75, 0.05, 0.05)
            glBindTexture(GL_TEXTURE_2D, panelTexture)
            thing(front, frontUp, 1.5, 0.0, 0.42, 0.42 * Panel.H / Panel.W)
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

    /** Something flat in the room, facing its middle. */
    private fun thing(yaw: Double, pitch: Double, far: Double, up: Double, halfW: Double, halfH: Double) {
        Quat.axis(0.0, 1.0, 0.0, yaw, place); Quat.axis(1.0, 0.0, 0.0, pitch, rel); Quat.mul(place, rel, place); Quat.between(now, place, face)
        Quat.rotate(place, 0.0, up, -far, p); for (i in 0..2) p[i] -= eye[i]
        // seen from the eye: turned back by the head's own turn
        rel[0] = -now[0]; rel[1] = -now[1]; rel[2] = -now[2]; rel[3] = now[3]
        Quat.rotate(rel, p[0], p[1], p[2], p)
        Projection.flat(view.tanX, view.tanY, face, p[0], p[1], p[2], halfW, halfH, tmp, matrix)
        glUniformMatrix4fv(flat["m"], 1, false, matrix, 0); square.draw()
    }

    fun close() = camera.release()   // (the rest goes with the OpenGL context)

    private companion object {
        const val EYES = 0.063; const val NECK_UP = 0.075; const val NECK_FORWARD = 0.08; const val RINGS = 24
        const val SETTLED = 200L; const val STEEP = PI / 3
        val DEFAULT = CameraAngle(-0.46, 0.46, -0.62, 0.62)

        const val FLAT = """#version 300 es
            layout(location = 0) in vec2 a; uniform mat4 m; out vec2 v;
            void main() { v = a * .5 + .5; gl_Position = m * vec4(a, 0., 1.); }"""
        const val PICTURE = """#version 300 es
            precision mediump float; in vec2 v; uniform sampler2D t; out vec4 o;
            void main() { o = texture(t, vec2(v.x, 1. - v.y)); }"""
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
