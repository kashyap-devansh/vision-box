package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/* How an animal on two legs goes over the ground. One thing alone moves it: how far it has come along its way. A foot that is down
   stays on its spot until it's lifted; the next is set where the hips will be by then, on the ground as it is there. How long a stride
   is at which speed: Alexander's rule, from living animals (stride / hip height = 2.3 (v^2 / g h)^0.3; a little shorter for one so heavy). Its weight goes from leg to leg,
   sinks in as a foot comes down, and the tail and the head even it out. k: so many times as large as its model. */
class Walker(val stage: Stage, private val b: Beast, val k: Double, private val narrow: Double) {
    class Foot(/** -1, 1: which side of the model. */ val side: Int) {
        var x = 0.0; var y = 0.0; var z = 0.0; var way = 0.0; var down = true; var since = 0.0
        /** How much of its weight stands on it; how far the heel is up (radians). */
        var load = .5; var heel = .82; internal var tip = 0.0; internal var u = 0.0; internal var time = 1.0; internal var fx = 0.0; internal var fy = 0.0; internal var fz = 0.0; internal var fw = 0.0; internal var fh = 0.0; internal var tx = 0.0; internal var tz = 0.0; internal var tw = 0.0
        /** Where it came down (x, z): for the tests and the debug drawing. */
        var atX = 0.0; var atZ = 0.0
    }
    val feet = listOf(Foot(-1), Foot(1)); private val legs = listOf(Beast.Leg(10), Beast.Leg(17))
    var way: Path = stage.come; private set
    var s = 0.0; private set
    /** Metres a second along its way; how fast that changes. */
    var v = 0.0; private set
    var a = 0.0; private set
    var x = 0.0; private set; var y = 0.0; private set; var z = 0.0; private set; var turn = 0.0; private set
    private var ox = 0.0; private var oz = 0.0; private val hip = b.home(10, 1) * k; private val pad = b.home(13, 1) * k; /** Some models have their hips before their middle: so far (of the model) they're brought back over the feet. */ private val mid = b.home(10, 2) - .24 * hip / 3.15 / k; /** How much sooner a small one follows the ground (1: the T. rex). */ private val soon = sqrt(1.3 * 3.15 / hip); /** How large it is by its legs: k for the T. rex, less for a small one. */ private val g = hip / 3.15; private var rest = 9.0; private var spin = 0.0
    private var base = 0.0; private var baseV = 0.0; private var bob = 0.0; private var bobV = 0.0; private var swayAt = 0.0; private var swayV = 0.0; private var roll = 0.0; private var yaw = 0.0; private var pitch = 0.0; private val tail = DoubleArray(4); private var tailUp = 0.0; private var tailV = 0.0; private var clock = 0.0
    /** What it does with its body (0 to 1, or radians): set by who directs it. */
    val low = Spring(0.0, 1.5); val jaw = Spring(0.0, .26); val tilt = Spring(0.0, .9); val up = Spring(0.0, .7); val reach = Spring(0.0, .5); val twist = Spring(0.0, 1.5)
    /** The head's own turn beside looking at something. */
    val aside = Spring(0.0, 1.0); private val headTo = Spring(0.0, .75); private val neckTo = Spring(0.0, 1.05); private val chestTo = Spring(0.0, 1.7); private val nod = Spring(0.0, .8); private val eyeTo = Spring(0.0, .13)
    /** What it looks at (m), with its eyes and with its head: 0 not at all. */
    var gx = 0.0; var gy = 0.0; var gz = 0.0; var eyes = 0.0; var heads = 0.0
    /** Its eye's turn beside the head's, for the drawing. */
    val eye get() = eyeTo.x
    /** A foot came down: how hard (1: walking). */
    var step: (Foot, Double) -> Unit = { _, _ -> }

    fun put(on: Path, at: Double) { way = on; s = at; v = 0.0; a = 0.0; ox = 0.0; oz = 0.0; x = on.x(s); z = on.z(s); turn = on.turn(s, k); base = stage.height(x, z); baseV = 0.0; y = base; bob = 0.0; bobV = 0.0; for (f in feet) { val w = f.side * narrow * k; f.x = x + cos(turn) * w + sin(turn) * g * (.35 + .25 * f.side); f.z = z - sin(turn) * w + cos(turn) * g * (.35 + .25 * f.side); f.y = stage.height(f.x, f.z); f.way = turn; f.down = true; f.since = 1.0; f.atX = f.x; f.atZ = f.z; f.load = .5 } }
    /** Goes on along another way; what's between the two is taken in while it walks. */
    fun take(on: Path, at: Double) { ox = x - on.x(at); oz = z - on.z(at); way = on; s = at }

    fun stride(v: Double) = hip * 1.9 * (max(.02, v * v) / (9.81 * hip)).pow(.3)
    private fun duty(v: Double) = (.68 - .17 * min(1.0, v * v / (9.81 * hip) / 1.6)).coerceAtLeast(.5) - .22 * smooth(2.4, 5.5, v * v / (9.81 * hip))
    /** Every frame. want: how fast; until: where it's to stand (it brakes in time); hard: how strongly it speeds up and brakes (m/s2). */
    fun go(dt: Double, want: Double, until: Double = 1e9, hard: Double = 1.6, brake: Double = 2.6) {
        clock += dt; aged += dt; val left = until - s; val most = if (want >= 0) sqrt(2 * brake * max(0.0, left)) else 0.0; val to = if (want >= 0) min(want, most) else want; val dv = (to - v).coerceIn(-brake * 1.25 * dt, hard * dt); v += dv; if (want >= 0 && left < .02 && v < .25) v = 0.0; a += (dv / dt - a) * min(1.0, dt * 9)
        s = (s + v * dt).coerceIn(0.0, way.long); val off = exp(-abs(v) * dt / 2.2); ox *= off; oz *= off; x = way.x(s) + ox; z = way.z(s) + oz
        twist.step((dt * 1000).toLong().coerceAtLeast(1)); val t = Leash.turn(way.turn(s, k * .9) + twist.x - turn); val was = spin; spin = (t * 2.6).coerceIn(-1.15, 1.15); spin = was + (spin - was).coerceIn(-3.0 * dt, 3.0 * dt); turn += spin * dt
        walk(dt); settle(dt)
    }
    private fun later(t: Double): Double { val w = v + a * t; val stop = if (a * v < 0) -v / a else 1e9; val u = min(t, stop); return (s + v * u + .5 * a * u * u).let { if (a * v < 0 || abs(w) < 14) it else s + v * t } }
    private fun aim(f: Foot, t: Double) {
        val e = later(t).coerceIn(0.0, way.long); val off = exp(-abs(e - s) / 2.2); val h = if (abs(v) < .2) turn + spin * t else way.turn(e, k * .9) + twist.x; val st = stride(abs(v)) * duty(abs(v)); val ahead = if (abs(v) < .25) g * (.35 + .25 * f.side) else sign(v) * st * .5 + st * LEAD * (if (v > 0) 1 else -1) + .12 * g; val w = f.side * narrow * k
        f.tx = way.x(e) + ox * off + sin(h) * ahead + cos(h) * w; f.tz = way.z(e) + oz * off + cos(h) * ahead - sin(h) * w; f.tw = h + f.side * .06
    }
    private fun lift(f: Foot, t: Double) { f.down = false; f.since = 0.0; f.u = 0.0; f.time = t; f.fx = f.x; f.fy = f.y; f.fz = f.z; f.fw = f.way; f.fh = f.heel; aim(f, t) }
    private fun behind(f: Foot) = ((x - f.x) * sin(turn) + (z - f.z) * cos(turn)) * (if (v < 0) -1 else 1) + .12 * g * (if (v < 0) -1 else 1)
    private fun walk(dt: Double) {
        val w = abs(v); val st = stride(w); val half = st * duty(w) * .5; val gone = half * (1 - 2 * LEAD); rest += dt
        for ((i, f) in feet.withIndex()) {
            val o = feet[1 - i]; f.since += dt
            if (f.down) {
                if (w > .25) { val q = behind(f); val t = ((1 - duty(w)) * st / w).coerceIn(.34 * sqrt(g), .82 * sqrt(g)); if (o.down && (q > gone || q > .12 * g && rest > .55 * sqrt(g) && q >= behind(o)) || !o.down && q > gone * 1.10) lift(f, t) }
                else if (o.down && rest > .22) { val nx = x + sin(turn) * g * (.35 + .25 * f.side) + cos(turn) * f.side * narrow * k; val nz = z + cos(turn) * g * (.35 + .25 * f.side) - sin(turn) * f.side * narrow * k; if (hypot(f.x - nx, f.z - nz) > .62 * g || abs(Leash.turn(f.way - turn)) > .30) lift(f, .72 * sqrt(g)) }
            }
            if (f.down) {
                // The heel comes up as the body goes over it
                val p = if (w < .25) 0.0 else (behind(f) / half).coerceIn(-1.0, 1.2); val to = if (v < 0) .85 else .82 + .12 * p + .44 * smooth(.30, 1.0, p); f.heel += (to - f.heel) * min(1.0, dt * 14); f.tip = -stage.slope(f.x, f.z, f.way, .5 * g).coerceIn(-.5, .5).let { kotlin.math.atan(it) }
            } else {
                // (if the leg that carries runs out of ground, this one hurries)
                val left = if (o.down && w > .25) max(.03, (gone - behind(o)) / w) else 9.0; f.u = min(1.0, f.u + dt / f.time * (f.time * (1 - f.u) / left).coerceIn(1.0, 1.8)); val u = f.u; if (u < .72) aim(f, f.time * (1 - u)); val e = u * u * (3 - 2 * u); val gr = stage.height(f.tx, f.tz)
                f.x = f.fx + (f.tx - f.fx) * e; f.z = f.fz + (f.tz - f.fz) * e; f.way = f.fw + Leash.turn(f.tw - f.fw) * e; val over = g * (.24 + .035 * w / sqrt(g)).coerceAtMost(.50); val arc = sin(PI * u.pow(.82)); f.y = max(f.fy + (gr - f.fy) * e + over * arc, stage.height(f.x, f.z) + .10 * g * min(1.0, 5 * u * (1 - u)))
                f.heel = if (u < .35) f.fh + (1.30 - f.fh) * smooth(0.0, .35, u) else 1.30 + (.68 - 1.30) * smooth(.35, .97, u); val slope = -kotlin.math.atan(stage.slope(f.tx, f.tz, f.tw, .5 * g).coerceIn(-.5, .5)); f.tip = slope * e + .95 * sin(PI * min(1.0, u * 1.06)).coerceAtLeast(0.0) * (1 - .4 * u) - .10 * smooth(.7, .92, u) * (1 - smooth(.94, 1.0, u))
                if (u >= 1) { f.down = true; f.since = 0.0; f.x = f.tx; f.z = f.tz; f.y = gr; f.way = f.tw; f.atX = f.x; f.atZ = f.z; f.tip = slope; rest = 0.0; val hard = (.55 + .45 * w / 3 + .10 * abs(a)).coerceAtMost(2.4); bobV -= .52 * sqrt(g) * min(1.7, hard); tailV += .5 * min(1.5, hard); step(f, hard) }
            }
        }
        for ((i, f) in feet.withIndex()) { val o = feet[1 - i]; val to = if (!f.down) 0.0 else if (!o.down) 1.0 else if (w < .25) .5 else if (f.since < o.since) .72 else .28; f.load += (to - f.load) * min(1.0, dt * 9 / sqrt(g)) }
    }
    private fun smooth(a: Double, b: Double, x: Double): Double { val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }
    private fun settle(dt: Double) {
        val w = abs(v); val fast = min(1.0, w / (2.2 * sqrt(9.81 * hip) * .6)); val l = feet[0]; val r = feet[1]; val sum = l.load + r.load + 1e-6; val under = (l.load * (if (l.down) l.y else l.fy) + r.load * (if (r.down) r.y else r.fy)) / sum; val next = feet.firstOrNull { !it.down }; val low_ = if (next == null) 0.0 else min(0.0, stage.height(next.tx, next.tz) - under); baseV += (((under * .6 + stage.height(x, z) * .4 + low_ * .45) - base) * 81 * soon * soon - (baseV - stage.slope(x, z, turn, .5 * g) * v * min(1.0, soon - 1)) * 18 * soon) * dt; base += baseV * dt
        // Springs: the legs give as the weight comes on them, and push it up again
        val to = -g * (.10 + .16 * fast + .10 * low.x); bobV += ((to - bob) * 62 / g - bobV * 9.0 / sqrt(g)) * dt; bob += bobV * dt; val side = (r.load - l.load) / sum; swayV += ((side * .20 * g * (1 - .5 * fast) - swayAt) * 60 / g - swayV * 13 / sqrt(g)) * dt; swayAt += swayV * dt; y = base + bob
        roll += (-side * .045 - roll) * min(1.0, dt * 6); val lead = ((l.x - r.x) * sin(turn) + (l.z - r.z) * cos(turn)) / (stride(max(w, 1.0)) * .5); yaw += (lead.coerceIn(-1.0, 1.0) * .10 * min(1.0, w) - yaw) * min(1.0, dt * 7)
        val steep = kotlin.math.atan(stage.slope(x, z, turn, 2.2 * k)); pitch += (-steep * .62 - (a * .022).coerceIn(-.17, .12) + .07 * fast - pitch) * min(1.0, dt * 3.2)
        for (i in 0..3) { val lag = (if (i == 0) -spin * .20 else tail[i - 1]) + (if (i == 0) -yaw * .9 else 0.0); tail[i] += (lag * (if (i == 0) 1.0 else .93) - tail[i]) * min(1.0, dt * (4.2 - .7 * i)) }; tailV += (-tailUp * 26 / k - tailV * 5 / sqrt(k)) * dt; tailUp += tailV * dt
        val ms = (dt * 1000).toLong().coerceAtLeast(1); low.step(ms); jaw.step(ms); tilt.step(ms); up.step(ms); reach.step(ms); aside.step(ms)
        // Eyes first, then the head, the neck, and last the chest
        val hx = x + sin(turn) * 4.4 * g; val hz = z + cos(turn) * 4.4 * g; val want = Leash.turn(kotlin.math.atan2(gx - hx, gz - hz) - turn).coerceIn(-1.9, 1.9); val full = want * heads
        headTo.to = (full * .42).coerceIn(-.62, .62); neckTo.to = (full * .36).coerceIn(-.55, .55); chestTo.to = (full * .16).coerceIn(-.22, .22); headTo.step(ms); neckTo.step(ms); chestTo.step(ms); eyeTo.to = ((want * max(eyes, heads)) - headTo.x - neckTo.x - chestTo.x).coerceIn(-.55, .55) * eyes; eyeTo.step(ms)
        val d = hypot(gx - hx, gz - hz); nod.to = (kotlin.math.atan2(y + 5.1 * g * (1 - .45 * low.x) - gy, max(2.0, d)) * heads * (1 - .8 * low.x)).coerceIn(-.4, .5); nod.step(ms)
    }

    /** Its bones, for what its feet and its body do now. clip, at: the small movements of its own (breathing). */
    fun pose(clip: String, at: Double, out: FloatArray) {
        fun set(i: Int, px: Double, py: Double, pz: Double) { val q = b.turns[i]; Quat.axis(0.0, 1.0, 0.0, py, q); Quat.axis(1.0, 0.0, 0.0, px, h); Quat.mul(q, h, q); Quat.axis(0.0, 0.0, 1.0, pz, h); Quat.mul(q, h, q) }
        for (q in b.turns) { q[0] = 0.0; q[1] = 0.0; q[2] = 0.0; q[3] = 1.0 }
        val l = low.x; val c = reach.x; set(0, pitch, yaw, roll); set(1, .30 * l + .10 * c - pitch * .25, -yaw * .7 + chestTo.x * .5, -roll * .6); set(2, .28 * l + .10 * c - pitch * .25, -yaw * .6 + chestTo.x * .5, -roll * .5)
        set(3, .22 * l + .08 * c - pitch * .2 + nod.x * .35 - up.x * .55, neckTo.x + aside.x * .35, tilt.x * .3); set(4, -.60 * l - .24 * c - pitch * .3 + nod.x * .65 - up.x * .5 + bobV * .025, headTo.x + aside.x * .65, tilt.x * .7); set(5, jaw.x, 0.0, 0.0)
        for (i in 0..3) set(6 + i, tailUp * .05 * (i + 1) + .10 * low.x * (if (i < 2) -1 else 1) * .5 - pitch * (if (i == 0) .5 else .05), tail[i] * .62 + sin(clock * .9 - i * .8) * .018 * (i + 1), 0.0)
        b.shift[0] = (cos(turn) * 0 + swayAt) / k; b.shift[1] = -sunk * exp(-aged * 6) / k; aged = 0.0; b.shift[2] = -mid
        val co = cos(turn); val si = sin(turn)
        for ((i, f) in feet.withIndex()) { val m = legs[i]; val dx = (f.x - x) / k; val dz = (f.z - z) / k; m.ball[0] = dx * co - dz * si; m.ball[2] = dx * si + dz * co; m.ball[1] = (f.y + pad - y) / k; m.heel = f.heel; m.way = Leash.turn(f.way - turn); m.tip = f.tip; m.firm = if (f.down) 1.0 else smooth(.55, 1.0, f.u) }
        b.legs = legs; b.pose(clip, at, clip, at, 0.0, out)
        // The hips sink as far as the leg that carries needs it
        var n = 0; while (n++ < 4) { val s = legs.maxOf { it.sink * it.firm }; if (s < 1e-3) break; b.shift[1] -= s * (if (n < 3) 1.0 else 1.03); b.pose(clip, at, clip, at, 0.0, out) }; sunk = -b.shift[1] * k
    }
    /** So far the hips sank for it just now (m). */
    var sunk = 0.0; private set
    private var aged = 0.0
    private val h = DoubleArray(4); private val at = DoubleArray(3)
    /** A place on its body (metres of its model, as it stands in the file), where it's now. */
    fun find(bone: Int, px: Double, py: Double, pz: Double, out: DoubleArray) { b.find(bone, px, py, pz, at); out[0] = x + (cos(turn) * at[0] + sin(turn) * at[2]) * k; out[1] = y + at[1] * k; out[2] = z + (-sin(turn) * at[0] + cos(turn) * at[2]) * k }
    companion object { /** The foot is set a little further ahead than it's left behind. */ private const val LEAD = .06 }
}
