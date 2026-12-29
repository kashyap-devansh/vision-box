package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/** Moves to where it's told without a jump, also when told anew on the way. response: about how long it takes, in seconds;
 *  damping: 1 no overshoot, less: a little. */
class Spring(var x: Double = 0.0, private val response: Double = 0.3, private val damping: Double = 1.0) {
    var to = x
    /** A second. */
    var v = 0.0; private set
    fun set(value: Double, speed: Double = 0.0) { x = value; to = value; v = speed }
    fun step(ms: Long): Double {
        val w = 2 * PI / response; var left = ms.coerceIn(0, 100) / 1000.0
        while (left > 1e-9) { val dt = minOf(left, 0.004); v += (w * w * (to - x) - 2 * damping * w * v) * dt; x += v * dt; left -= dt }
        if (abs(to - x) < 1e-5 && abs(v) < 1e-4) { x = to; v = 0.0 }
        return x
    }
}

/* A window with a website in it: a slice of a cylinder around you, so every part of it is as far away. Measured in the page's
   pixels from the page's top left; the bar floats above the page, the handle below. */
class WebWindow(halfW: Double, val far: Double) {
    enum class Part { NONE, BACK, RELOAD, BAR, HANDLE, PAGE, BIGGER, SMALLER }
    val Part.button get() = this == Part.BACK || this == Part.RELOAD || this == Part.BIGGER || this == Part.SMALLER
    var yaw = 0.0; private set         // to the left
    var pitch = 0.0; private set
    /** Metres a pixel. */
    var scale = halfW / (W / 2); private set
    private val usual = scale
    /** 1: as wide as it began. */
    var size = 1.0; set(v) { field = v; scale = usual * v }
    val turn = Quat.identity(); val middle = DoubleArray(3)
    var u = 0.0; private set; var v = 0.0; private set
    private val q = Quat.identity(); private val d = DoubleArray(3); private val o = DoubleArray(3); private val back = Quat.identity()

    init { put(0.0, 0.0) }

    fun put(yaw: Double, pitch: Double) {
        this.yaw = yaw; this.pitch = pitch.coerceIn(-STEEP, STEEP)
        Quat.axis(0.0, 1.0, 0.0, this.yaw, turn); Quat.axis(1.0, 0.0, 0.0, this.pitch, q); Quat.mul(turn, q, turn)
        Quat.rotate(turn, 0.0, 0.0, -far, middle)
    }

    /** Where the line from the eye (a place) in the direction dir meets the window's sheet: u, v, also outside the window.
     *  False: it doesn't meet it at all. */
    fun meet(eye: DoubleArray, dir: DoubleArray): Boolean {
        back[0] = -turn[0]; back[1] = -turn[1]; back[2] = -turn[2]; back[3] = turn[3]
        Quat.rotate(back, dir[0], dir[1], dir[2], d); Quat.rotate(back, eye[0], eye[1], eye[2], o)
        val a = d[0] * d[0] + d[2] * d[2]; val b = o[0] * d[0] + o[2] * d[2]; val c = o[0] * o[0] + o[2] * o[2] - far * far
        if (a < 1e-4 || c >= 0) return false      // straight up or down, or not inside the cylinder
        val t = (sqrt(b * b - a * c) - b) / a
        u = atan2(o[0] + d[0] * t, -(o[2] + d[2] * t)) * far / scale + W / 2.0; v = H / 2.0 - (o[1] + d[1] * t) / scale
        return abs(v) < 4 * W
    }

    fun part(u: Double, v: Double): Part {
        val x = u - W / 2; val y = v - H / 2
        return when {
            u >= 0 && u < W && v >= 0 && v < H -> Part.PAGE
            abs(x) < BAR_W / 2 + 8 && abs(v - BAR_Y) < BAR_H / 2 + 8 -> if (x > BACK_X + 2 * BUTTON - 8) Part.BAR else if (x < BACK_X + BUTTON / 2) Part.BACK else Part.RELOAD
            abs(x) < 180 && abs(v - GRAB_Y) < 26 -> Part.HANDLE
            abs(x - SIDE_X) < 52 && abs(y) < 102 -> if (y < 0) Part.BIGGER else Part.SMALLER
            else -> Part.NONE
        }
    }

    /** The middle of a button, from the page's middle. */
    fun buttonX(p: Part) = when (p) { Part.BACK -> BACK_X; Part.RELOAD -> BACK_X + BUTTON; else -> SIDE_X }
    fun buttonY(p: Part) = when (p) { Part.BIGGER -> -50; Part.SMALLER -> 50; else -> BAR_Y - H / 2 }

    companion object {
        /** YouTube shows three videos in a row from 994 of its units on: this is 1024 (see WebPage.DENSITY). */
        const val W = 1920; const val H = 1080; const val STEEP = PI / 3
        // The same places as in WindowLook.GLASS
        const val BAR_W = 716; const val BAR_H = 84; const val BAR_Y = H + 84; const val BACK_X = -308; const val BUTTON = 80
        const val GRAB_Y = H + 152; const val SIDE_X = W / 2 + 92
        const val SMALLEST = 0.6; const val BIGGEST = 1.5; const val STEP = 1.12
    }
}

/* A pinch on a page, as the touch it gets. Fingers tremble and slip as they close, so small movements stay a tap on one spot.
   Beyond them the page follows, smoothly: the hand is seen under 30 times a second, the screen shows 60. When the fingers begin
   to open, the page keeps the speed it had, until it's let go of and glides on by itself: opening them pulls the hand, and a
   stop there would be all there is of the glide. u, v: in the page's pixels, t in ms. */
class PageTouch(private val send: (Action, Double, Double, Long) -> Unit, private val u0: Double, private val v0: Double, t0: Long) {
    enum class Action { DOWN, MOVE, UP, CANCEL }
    var sliding = false; private set
    private val x = Spring(u0, FOLLOW); private val y = Spring(v0, FOLLOW)
    private var fromU = 0.0; private var fromV = 0.0; private var t = t0; private var sentU = u0; private var sentV = v0
    private val times = LongArray(12); private val us = DoubleArray(12); private val vs = DoubleArray(12); private var n = 0      // where it was lately
    private var free = false; private var steps = 0; private var speedU = 0.0; private var speedV = 0.0

    init { send(Action.DOWN, u0, v0, t0) }

    /** opening: the fingers are on their way apart. meant: the whole hand moves, so this is no tap. */
    fun move(nu: Double, nv: Double, now: Long, opening: Boolean = false, meant: Boolean = false) {
        if (!sliding) {
            val du = nu - u0; val dv = nv - v0; val far = hypot(du, dv)
            if (!meant && (far < SLIP || opening)) return
            val skip = if (meant || far == 0.0) 0.0 else SLIP / far
            sliding = true; fromU = u0 + du * skip; fromV = v0 + dv * skip; t = minOf(t, now - 1).coerceAtLeast(now - 17)
        }
        if (now <= t) return
        if (opening) { if (!free) release(now); glide(now); fromU = nu - (x.x - u0) / GAIN; fromV = nv - (y.x - v0) / GAIN; return }
        if (free) { free = false; x.set(x.x, speedU); y.set(y.x, speedV) }      // no, they closed again: on from here
        x.to = u0 + (nu - fromU) * GAIN; y.to = v0 + (nv - fromV) * GAIN; x.step(now - t); y.step(now - t); t = now
        val i = n++ % times.size; times[i] = now; us[i] = x.x; vs[i] = y.x
        tell(now)
    }

    /** The speed there was just before now, over two looks at the hand: between them it goes up and down. */
    private fun release(now: Long) {
        free = true; steps = 0; speedU = 0.0; speedV = 0.0; var b = -1; var a = -1
        for (i in 0 until minOf(n, times.size)) if (times[i] <= now - BEFORE && times[i] > now - 200 && (b < 0 || times[i] > times[b])) b = i
        if (b < 0) return
        for (i in 0 until minOf(n, times.size)) if (times[i] < times[b] && times[i] >= times[b] - OVER && (a < 0 || times[i] < times[a])) a = i
        if (a < 0) return
        val s = (times[b] - times[a]) / 1000.0; speedU = (us[b] - us[a]) / s; speedV = (vs[b] - vs[a]) / s
    }
    private fun glide(now: Long) { val s = (now - t) / 1000.0; x.set(x.x + speedU * s); y.set(y.x + speedV * s); t = now; steps++; tell(now) }
    private fun tell(now: Long) { if (hypot(x.x - sentU, y.x - sentV) < 0.25) return; sentU = x.x; sentV = y.x; send(Action.MOVE, sentU, sentV, now) }

    /** Let go. False: not over yet, call leave() every frame until it is. A page judges its glide by the last few touches, so it
     *  gets some at an even speed first. */
    fun end(cancelled: Boolean, now: Long): Boolean {
        if (!cancelled && sliding) { if (!free) release(now); if (hypot(speedU, speedV) > SLOW && steps < EVEN) return false }
        send(if (cancelled) Action.CANCEL else Action.UP, sentU, sentV, maxOf(now, t)); return true
    }

    fun leave(now: Long): Boolean {
        if (now <= t) return false
        glide(now)
        if (steps < EVEN) return false
        finish(now); return true
    }
    fun finish(now: Long) = send(Action.UP, sentU, sentV, maxOf(now, t))

    companion object { const val SLIP = 68.0; const val GAIN = 1.4; private const val FOLLOW = 0.16; private const val BEFORE = 30L; private const val OVER = 84L; private const val EVEN = 4; private const val SLOW = 150.0 }
}
