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
class WebWindow(halfW: Double, far: Double, val id: Int = 0, val app: String? = null, private val steep: Double = STEEP, bend: Double? = null, private val tilt: Double = 0.0) {
    enum class Part { NONE, BACK, RELOAD, BAR, HANDLE, PAGE, DOT, BIGGER, SMALLER, CLOSE, FOLLOW, MORE, CARD, KEY,
        /** The keyboard, between its keys. */
        BOARD }
    /** Metres from you. */
    var far = far; private set
    val Part.button get() = this == Part.DOT || this == Part.BACK || this == Part.RELOAD || this == Part.BIGGER || this == Part.SMALLER || this == Part.CLOSE || this == Part.FOLLOW || this == Part.MORE
    /** Only the page, see-through; round buttons come below it when asked for (see Settings.thin). */
    var thin = false
    var yaw = 0.0; private set         // to the left
    var pitch = 0.0; private set
    /** Metres a pixel. */
    var scale = halfW / (W / 2); private set
    private val own = scale; private var usual = scale
    /** All there is is shown larger: so many times smaller it is itself, and looks as before. */
    var less = 1.0; set(v) { if (field == v) return; field = v; usual = own * v; if (seated) return; scale = usual * size; put(yaw, pitch, true) }
    /** 1: as wide as it began. */
    var size = 1.0; private set(v) { field = v; if (!seated) scale = usual * v }
    val turn = Quat.identity(); val middle = DoubleArray(3)
    /** How round it is: usually it bends around you. Bent more, it's a slice of a smaller cylinder, whose middle is here. */
    private val round = bend; val bend get() = if (round != null) round * less else far; val axis = DoubleArray(3)
    var u = 0.0; private set; var v = 0.0; private set
    private val q = Quat.identity(); private val d = DoubleArray(3); private val o = DoubleArray(3); private val undo = Quat.identity()

    // Movements for the eye: it appears, its light wakes, a button lights up, the handle grows, the one you use is brighter
    val shown = Spring(0.0, 0.5, 0.8).apply { to = 1.0 }
    val awake = Spring(0.0, 0.35); val light = Spring(0.0, 0.18); val grip = Spring(0.0, 0.25); val front = Spring(1.0, 0.3); val grow = Spring(1.0, 0.3, 0.85)
    /** The thin style: 1 while its buttons are out. The dot beside the bar brings it and sends it away. */
    val tools = Spring(0.0, 0.32, 0.9)
    /** The button the light is on: it stays there while it goes out. */
    var lit = Part.BACK
    /** A video is playing on it. After a while without your hand only the picture is left: bare goes from 1 (frame, buttons, cursor) to 0. */
    var playing = false; set(v) { field = v; if (!v) bare.to = 1.0 }
    var playedAt = 0L; val bare = Spring(1.0, 0.45)
    /** Is any of it in view? */
    var seen = true
    /** The last touch on the page: where, and when (ms). */
    var touchU = 0.0; var touchV = 0.0; var touchAt = -10_000L
    /** It comes along when you turn away; aside, above: where it is then, from where you look. */
    var follow = false; val leash = Leash(); var aside = 0.0; var above = 0.0
    /** On its way out: it can't be used any more. */
    val closing get() = shown.to == 0.0
    private val toYaw = Spring(0.0, 0.45, 0.85); private val toPitch = Spring(0.0, 0.45, 0.85); private val toFar = Spring(far, 0.45)
    private val hurryYaw = Spring(0.0, 0.09); private val hurryPitch = Spring(0.0, 0.09); private var gliding = false; private var hurry = false

    init { put(0.0, 0.0) }

    /** It's the cinema's screen now: it has its place there, and nothing moves it, until stand(). */
    var seated = false; private set
    /** shift: from you to the middle its curve goes round (right, up, back), if that isn't you. */
    fun sit(far: Double, wide: Double, yaw: Double, pitch: Double, shift: DoubleArray? = null) { seated = true; this.shift = shift; this.far = far; scale = wide / W; put(yaw, pitch) }
    fun stand() { if (!seated) return; seated = false; shift = null; axis.fill(0.0); far = toFar.x; scale = usual * size; put(yaw, pitch) }

    private var shift: DoubleArray? = null

    /** Where it's going, or is. */
    val goalYaw get() = if (gliding) (if (hurry) hurryYaw else toYaw).to else yaw
    /** How far it is by your own choice; in the upper row it stands a little further back (so many times as far). */
    var goalFar = far; private set
    var back = 1.0; set(v) { if (field != v) { field = v; toFar.to = goalFar * v } }
    val goalPitch get() = if (gliding) (if (hurry) hurryPitch else toPitch).to else pitch
    /** From the middle to its left and right ends, with what's beside it, as an angle. */
    // (tilted up or down, its corners reach further round than its middle)
    private fun round(px: Double, pitch: Double): Double { val a = px * pixel; val p = abs(pitch); return atan2(sin(a), cos(a) * cos(p) - H / 2 * pixel * sin(p)) }
    val left get() = left(goalPitch)
    val right get() = right(goalPitch)
    fun left(pitch: Double) = round(W / 2 + 30.0, pitch)
    fun right(pitch: Double) = round(if (thin) W / 2 + 30.0 else SIDE_X + 46.0, pitch)
    /** Its own place, from where all places are counted (see Desk). */
    var spotYaw = 0.0; var spotPitch = 0.0
    /** A pixel, as an angle. */
    val pixel get() = usual * grow.to / toFar.to
    val tall get() = (H + 200) * usual * grow.to / toFar.to

    /** Goes there by itself. quick: it's in your hand. */
    fun glide(yaw: Double, pitch: Double, quick: Boolean = false) {
        if (seated) return
        val y = if (quick) hurryYaw else toYaw; val p = if (quick) hurryPitch else toPitch
        if (!gliding || hurry != quick) { y.set(this.yaw); p.set(this.pitch) }
        gliding = true; hurry = quick
        y.to = HandPointer.around(yaw * HandPointer.POINTS, this.yaw * HandPointer.POINTS) / HandPointer.POINTS; p.to = pitch.coerceIn(-steep, steep)
    }
    fun distance(m: Double) { goalFar = m.coerceIn(NEAREST, FARTHEST); toFar.to = goalFar * back }

    fun step(dt: Long) {
        if (grow.x != grow.to) size = grow.step(dt)
        if (toFar.x != toFar.to) { val f = toFar.step(dt); if (!seated) { far = f; put(yaw, pitch, true) } }
        if (gliding && !seated) { val y = if (hurry) hurryYaw else toYaw; val p = if (hurry) hurryPitch else toPitch; put(y.step(dt), p.step(dt), true); gliding = y.x != y.to || p.x != p.to }
        shown.step(dt); awake.step(dt); light.step(dt); grip.step(dt); front.step(dt); tools.step(dt); bare.step(dt)
    }

    /** At once, as saved. */
    fun set(size: Double, far: Double) { grow.set(size.coerceIn(SMALLEST, BIGGEST)); this.size = grow.x; goalFar = far.coerceIn(NEAREST, FARTHEST); toFar.set(goalFar * back); this.far = toFar.x; put(yaw, pitch) }

    fun put(yaw: Double, pitch: Double, glides: Boolean = false) {
        if (!glides) gliding = false
        this.yaw = yaw; this.pitch = pitch.coerceIn(-steep, steep)
        Quat.axis(0.0, 1.0, 0.0, this.yaw, turn); Quat.axis(1.0, 0.0, 0.0, this.pitch, q); Quat.mul(turn, q, turn)
        Quat.rotate(turn, 0.0, 0.0, -far, middle)
        shift?.let { Quat.rotate(turn, it[0], it[1], it[2], axis); for (i in 0..2) middle[i] += axis[i] }
        // (leaning back, like a board on a desk)
        if (round != null) { Quat.axis(1.0, 0.0, 0.0, -tilt, q); Quat.mul(turn, q, turn); Quat.rotate(turn, 0.0, 0.0, bend, axis); for (i in 0..2) axis[i] += middle[i] }
    }

    /** Where the line from the eye (a place) in the direction dir meets the window's sheet: u, v, also outside the window.
     *  False: it doesn't meet it at all. */
    fun meet(eye: DoubleArray, dir: DoubleArray): Boolean {
        undo[0] = -turn[0]; undo[1] = -turn[1]; undo[2] = -turn[2]; undo[3] = turn[3]
        Quat.rotate(undo, dir[0], dir[1], dir[2], d); Quat.rotate(undo, eye[0] - axis[0], eye[1] - axis[1], eye[2] - axis[2], o); val bend = bend
        val a = d[0] * d[0] + d[2] * d[2]; val b = o[0] * d[0] + o[2] * d[2]; val c = o[0] * o[0] + o[2] * o[2] - bend * bend
        if (a < 1e-4 || c >= 0 && (round == null || b > 0 || b * b < a * c)) return false      // straight up or down, or past the cylinder
        val t = (sqrt(b * b - a * c) - b) / a
        u = atan2(o[0] + d[0] * t, -(o[2] + d[2] * t)) * bend / scale + W / 2.0; v = H / 2.0 - (o[1] + d[1] * t) / scale
        return abs(v) < 4 * W
    }

    fun part(u: Double, v: Double): Part {
        val x = u - W / 2; val y = v - H / 2
        if (thin) return thinPart(u, v, x)
        return when {
            u >= 0 && u < W && v >= 0 && v < H -> Part.PAGE
            abs(x - 366) < 50 && abs(v - BAR_Y) < 50 -> Part.CLOSE
            abs(x + END_X) < 48 && abs(v - BAR_Y) < 50 -> Part.FOLLOW
            abs(x - END_X) < 48 && abs(v - BAR_Y) < 50 -> Part.MORE
            x > -416 && x < 316 && abs(v - BAR_Y) < BAR_H / 2 + 8 -> if (x > BACK_X + 2 * BUTTON - 20) Part.BAR else if (x < BACK_X + BUTTON / 2) Part.BACK else Part.RELOAD
            abs(x) < 260 && v > BAR_Y + 50 && v < GRAB_Y + 120 -> Part.HANDLE
            // Along its upper edge too: a hand down at the handle hangs out of the camera's picture
            abs(x) < W / 2 && v < 0 && v > -RIM -> Part.BAR
            abs(x - SIDE_X) < 52 && abs(y) < 102 -> if (y < 0) Part.BIGGER else Part.SMALLER
            else -> Part.NONE
        }
    }

    private fun thinPart(u: Double, v: Double, x: Double): Part = when {
        u >= 0 && u < W && v >= 0 && v < H -> Part.PAGE
        tools.to == 1.0 && abs(v - THIN_Y) < THIN_R + 10 && abs(x) < 3 * THIN_STEP + THIN_R + 10 -> ON_STRIP.minByOrNull { abs(x - stripX(it)) }!!
        hypot(x - DOT_X, v - grabY) < 48 -> Part.DOT
        x > DOT_X + 48 && x < 320 && v > H + 8 && v < grabY + 120 -> Part.HANDLE
        // Along its upper edge too, as in the usual style
        abs(x) < W / 2 && v < 0 && v > -RIM -> Part.BAR
        else -> Part.NONE
    }
    /** The bar to grab makes room for the buttons. */
    val grabY get() = H + 50 + 130 * tools.to

    /** On the window or its rim: nothing behind it can be reached there. */
    fun covers(u: Double, v: Double) = u > -24 && u < W + 24 && v > -24 && v < H + 24

    /** The middle of a button, from the page's middle. */
    fun buttonX(p: Part) = if (p == Part.DOT) DOT_X else if (thin) stripX(p) else when (p) { Part.BACK -> BACK_X; Part.RELOAD -> BACK_X + BUTTON; Part.CLOSE -> 366; Part.FOLLOW -> -END_X; Part.MORE -> END_X; else -> SIDE_X }
    fun buttonY(p: Part) = if (p == Part.DOT) grabY.toInt() - H / 2 else if (thin) THIN_Y - H / 2 else when (p) { Part.BIGGER -> -50; Part.SMALLER -> 50; else -> BAR_Y - H / 2 }

    companion object {
        /** YouTube shows three videos in a row from 994 of its units on: this is 1024 (see WebPage.DENSITY). */
        const val W = 1920; const val H = 1080; const val STEEP = PI / 3
        // The same places as in WindowLook.GLASS
        const val BAR_W = 1020; const val END_X = 464; const val BAR_H = 84; const val BAR_Y = H + 84; const val BACK_X = -358; const val BUTTON = 80
        // And of the thin style, as in WindowLook.SLIM
        const val THIN_STEP = 123; const val THIN_R = 50; const val THIN_Y = H + 96; const val DOT_X = -160; const val NOTE_H = 76
        val ON_STRIP = listOf(Part.BACK, Part.RELOAD, Part.SMALLER, Part.BIGGER, Part.FOLLOW, Part.MORE, Part.CLOSE)
        fun stripX(p: Part) = (ON_STRIP.indexOf(p) - 3) * THIN_STEP
        const val GRAB_Y = H + 152; const val RIM = 90.0; const val SIDE_X = W / 2 + 92
        const val SMALLEST = 0.6; const val BIGGEST = 1.5; const val STEP = 1.12
        /** From its middle down to below its handle. */
        const val BELOW = GRAB_Y + 38 - H / 2
        const val NEAREST = 1.0; const val FARTHEST = 4.0
    }
}

/* A pinch on a page, as the touch it gets. Fingers tremble and slip as they close, so small movements stay a tap on one spot.
   Beyond them the page follows, smoothly: the hand is seen under 30 times a second, the screen shows 60. When the fingers begin
   to open, the page keeps the speed it had, until it's let go of and glides on by itself: opening them pulls the hand, and a
   stop there would be all there is of the glide. u, v: in the page's pixels, t in ms. */
class PageTouch(private val send: (Action, Double, Double, Long) -> Unit, private val u0: Double, private val v0: Double, t0: Long, private val gain: Double = GAIN) {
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
        if (opening) { if (!free) release(now); glide(now); fromU = nu - (x.x - u0) / gain; fromV = nv - (y.x - v0) / gain; return }
        if (free) { free = false; x.set(x.x, speedU); y.set(y.x, speedV) }      // no, they closed again: on from here
        x.to = u0 + (nu - fromU) * gain; y.to = v0 + (nv - fromV) * gain; x.step(now - t); y.step(now - t); t = now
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
