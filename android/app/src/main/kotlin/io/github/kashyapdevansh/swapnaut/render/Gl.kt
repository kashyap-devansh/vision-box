package io.github.kashyapdevansh.swapnaut.render

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The connection between OpenGL and a place on the screen. */
class Egl(surface: Surface) {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var window: EGLSurface = EGL14.EGL_NO_SURFACE

    init { try { make(surface) } catch (e: RuntimeException) { close(); throw e } }
    private fun make(surface: Surface) {
        val v = IntArray(2)
        check(EGL14.eglInitialize(display, v, 0, v, 1)) { "eglInitialize" }
        val configs = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
        val want = intArrayOf(EGL14.EGL_RENDERABLE_TYPE, ES3, EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_NONE)
        check(EGL14.eglChooseConfig(display, want, 0, configs, 0, 1, n, 0) && n[0] > 0) { "no EGL config" }
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "no OpenGL ES 3" }
        window = EGL14.eglCreateWindowSurface(display, configs[0], surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(window != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface" }
        check(EGL14.eglMakeCurrent(display, window, window, context)) { "eglMakeCurrent" }
    }

    /** False: the drawing is lost (the phone reset its graphics), everything has to be made again. */
    fun show() = EGL14.eglSwapBuffers(display, window)

    fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        if (window != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, window); if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    private companion object { const val ES3 = 0x40 }
}

class Program(vertex: String, fragment: String) {
    val id = glCreateProgram()
    private val places = HashMap<String, Int>()

    init {
        for ((type, src) in listOf(GL_VERTEX_SHADER to vertex, GL_FRAGMENT_SHADER to fragment)) {
            val s = glCreateShader(type); glShaderSource(s, src.trimIndent()); glCompileShader(s)
            val ok = IntArray(1); glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { glGetShaderInfoLog(s) }
            glAttachShader(id, s); glDeleteShader(s)
        }
        glLinkProgram(id)
        val ok = IntArray(1); glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { glGetProgramInfoLog(id) }
    }

    operator fun get(name: String) = places.getOrPut(name) { glGetUniformLocation(id, name) }
}

fun newTexture(target: Int, min: Int = GL_LINEAR): Int {
    val t = IntArray(1); glGenTextures(1, t, 0); glBindTexture(target, t[0])
    glTexParameteri(target, GL_TEXTURE_MIN_FILTER, min); glTexParameteri(target, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
    glTexParameteri(target, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(target, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    return t[0]
}

/** A bitmap as a texture, with smaller copies so it doesn't flicker far away. */
fun upload(texture: Int, b: Bitmap) {
    glBindTexture(GL_TEXTURE_2D, texture); GLUtils.texImage2D(GL_TEXTURE_2D, 0, b, 0); glGenerateMipmap(GL_TEXTURE_2D)
}

/** Corners and triangles kept on the graphics chip. `floats` numbers for each corner, `parts` of them each. */
class Mesh private constructor(vertices: FloatArray, private val count: Int, private val type: Int, corners: ByteBuffer, private vararg val parts: Int) {
    constructor(vertices: FloatArray, indices: ShortArray, vararg parts: Int) : this(vertices, indices.size, GL_UNSIGNED_SHORT, room(indices.size * 2).apply { asShortBuffer().put(indices) }, *parts)
    /** For more than 65,535 corners. */
    constructor(vertices: FloatArray, indices: IntArray, vararg parts: Int) : this(vertices, indices.size, GL_UNSIGNED_INT, room(indices.size * 4).apply { asIntBuffer().put(indices) }, *parts)
    private val vao = IntArray(1); private val buffers = IntArray(2)

    init {
        glGenVertexArrays(1, vao, 0); glGenBuffers(2, buffers, 0); glBindVertexArray(vao[0])
        val v = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()); v.asFloatBuffer().put(vertices)
        glBindBuffer(GL_ARRAY_BUFFER, buffers[0]); glBufferData(GL_ARRAY_BUFFER, v.capacity(), v, GL_STATIC_DRAW)
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, buffers[1]); glBufferData(GL_ELEMENT_ARRAY_BUFFER, corners.capacity(), corners, GL_STATIC_DRAW)
        var at = 0
        for ((n, size) in parts.withIndex()) { glEnableVertexAttribArray(n); glVertexAttribPointer(n, size, GL_FLOAT, false, parts.sum() * 4, at * 4); at += size }
        glBindVertexArray(0)
    }

    fun close() { glDeleteVertexArrays(1, vao, 0); glDeleteBuffers(2, buffers, 0) }
    fun draw() { glBindVertexArray(vao[0]); glDrawElements(GL_TRIANGLES, count, type, 0) }
    private companion object { fun room(bytes: Int): ByteBuffer = ByteBuffer.allocateDirect(bytes).order(ByteOrder.nativeOrder()) }
}
