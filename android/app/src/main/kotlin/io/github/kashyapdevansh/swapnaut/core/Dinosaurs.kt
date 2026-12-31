package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/* The dinosaur world: a forest in a storm at night, and who comes by. The T. rex is there from the start, behind the hill. It's heard
   first, then a back goes by between the trunks; it stops, it finds you, and comes. Nobody is ever put before your eyes or taken away
   there: they come from behind the hill or out of the fog, and go there again. (Docs: 13.)
   Places in metres from your eyes: x right, y up, z towards you; directions in radians, 0 towards you. No Android here. */
class Dinosaurs(val stage: Stage, shapes: List<Beast>, private val out: Out, private val chance: Random = Random.Default) {
    enum class Noise { THUNDER, FAR_THUNDER, STEP, GROWL, ROAR, BREATH, CRACK, RAPTOR, CALL, STEP2, STEP3, STEP_FAR, SNIFF, CHARGE, BITE, HEART, SQUELCH, SPLASH, TWIG, INHALE, DRIP }
    enum class Kind { REX, RAPTOR, BRACHIO }
    interface Out {
        /** loud: 1 as recorded; speed: lower and slower below 1; hid: how much stands before it (0 to 1); on: a sound that goes with a part of the T. rex (0: stays there). */
        fun sound(n: Noise, x: Double, y: Double, z: Double, loud: Double, speed: Double, hid: Double, on: Int)
        /** Where that part is now. 1: its mouth, 2: its chest. */
        fun follow(on: Int, x: Double, y: Double, z: Double)
        /** The ground shakes: 0 to 1. */
        fun shake(k: Double)
    }
    class Animal(val kind: Kind, val shape: Beast, val k: Double) {
        var here = false; var x = 0.0; var y = 0.0; var z = 0.0; var turn = 0.0
        /** Its bones, as the graphics chip wants them. */
        val bones = FloatArray(288); val far get() = hypot(x, z)
        internal var clip = "idle"; internal var at = 0.0; internal var wait = 0.0; internal var walker: Walker? = null; internal var path: Path? = null; internal var s = 0.0
    }
    /** Where a foot came down: which way, when, how deep, on what (0 mud, 1 leaves, 2 water). */
    class Print(val x: Double, val y: Double, val z: Double, val way: Double, val at: Double, val hard: Double, val on: Int, val large: Double)
    val rex = Animal(Kind.REX, shapes[0], BIG); val raptors = List(3) { Animal(Kind.RAPTOR, shapes[1], 1.25) }; val herd = List(2) { Animal(Kind.BRACHIO, shapes[2], 1.0) }; val all = listOf(rex) + raptors + herd
    val legs = Walker(stage, shapes[0], BIG, .40); internal val quick = raptors.map { Walker(stage, shapes[1], it.k, .10) }
    val prints = ArrayDeque<Print>()
    /** The lightning: how bright now, and from where. */
    var flash = 0.0; private set
    var bolt = 0.0; private set
    var time = 0.0; private set
    /** The T. rex: the air in its lungs (0 to 1), how far its lids are shut, its nostrils open, its throat; the last breath out (when, how strong). */
    var air = .5; private set; var lid = 0.0; private set; var nose = 0.0; private set; var throat = 0.0; private set; var puff = -9.0; private set; var puffed = 0.0; private set
    val mouth = DoubleArray(3); val chest = DoubleArray(3)

    private enum class Act { AWAY, COMES, SEARCHES, CHARGES, LOOKS, STILL, ROARS, HEARS, BACKS, LEAVES }
    private var act = Act.AWAY; private var since = 0.0; private var next = FIRST; private var strikes = 9.0; private var struck = -9.0; private var second = 0.0; private var thunder = -1.0; private var near = false
    private var pack = 18.0; private var herdNext = 34.0; private var said = 0; private var beat = 0.0; private var foot = 0; private var breath = 0.0; private var out1 = 0.0; private var blink = 3.0; private var shut = -9.0; private var gaze = 0.0; private var hurry = 0.0; private var crack = 11.0; private var visits = 0; private var side = 1.0; private var drip = 1.0
    /** It's right before you: whatever else hangs there steps back. */
    val close get() = act == Act.CHARGES || act == Act.LOOKS || act == Act.STILL || act == Act.ROARS || act == Act.HEARS
    /** The rain is heard less: just before it comes, and while it's there. */
    val hush get() = close || act == Act.SEARCHES && time - since > 1.6
    /** What it's doing, for the log and the tests. */
    val doing get() = act.name
    init { legs.put(stage.come, 1.0); legs.step = { f, hard -> tread(rex, f.x, f.y, f.z, f.way, hard, BIG) }; quick.forEachIndexed { i, w -> w.step = { f, hard -> tread(raptors[i], f.x, f.y, f.z, f.way, hard, .26) } } }
    private fun some(a: Double, b: Double) = a + (b - a) * chance.nextDouble()
    private fun go(a: Act) { act = a; since = time; said = 0 }
    private fun once(n: Int, what: () -> Unit) { if (said < n) { said = n; what() } }
    private fun hid(x: Double, y: Double, z: Double) = stage.hidden(x, y, z)
    private fun strike(angle: Double, close: Boolean) { bolt = angle; struck = time; second = some(.10, .22); near = close; thunder = if (close) some(.7, 1.3) else some(2.2, 4.8) }

    /** One foot, one moment, one place: from here come the sound, the print, the mud, the ripples and the shaking. */
    private fun tread(a: Animal, x: Double, y: Double, z: Double, way: Double, hard: Double, large: Double) {
        val water = stage.puddle(x, z) != null; val on = if (water) 2 else if (wayNear(x, z) < 2.6) 0 else 1; prints.addLast(Print(x, y, z, way, time, hard, on, large)); while (prints.size > 12) prints.removeFirst()
        val d = hypot(x, z); val h = hid(x, y + .3, z)
        if (a.kind == Kind.REX) {
            val loud = min(1.35, .62 + .42 * hard) * exp(-max(0.0, d - 9) / 30); foot = (foot + 1 + chance.nextInt(2)) % 3; val n = ((38 - d) / 20).coerceIn(0.0, 1.0) * (1 - .55 * h)
            if (n > 0) { out.sound(STEPS[foot], x, y, z, loud * n, some(.90, 1.06), h, 0); out.sound(if (on == 2) Noise.SPLASH else if (on == 0) Noise.SQUELCH else Noise.TWIG, x, y, z, loud * n * some(.75, 1.0), some(.88, 1.08), h, 0) }
            if (n < 1) out.sound(Noise.STEP_FAR, x, y, z, loud * (1 - n), some(.90, 1.04), h, 0); out.shake((min(1.4, hard) * exp(-max(0.0, d - 5) / 11)).coerceAtMost(1.0))
        } else if (d < 26) out.sound(if (on == 2) Noise.SPLASH else Noise.TWIG, x, y, z, .22, some(1.25, 1.45), h, 0)
    }
    private fun wayNear(x: Double, z: Double) = min(stage.come.near(x, z), stage.go.near(x, z))

    /** Every frame. look: which way you look; how fast that changes says whether you're startled. */
    fun frame(ms: Long, look: Double) {
        val dt = ms.coerceIn(0, 100) / 1000.0; if (dt <= 0) return; time += dt; val v = abs(Leash.turn(look - gaze)) / dt; gaze = look; hurry += (v - hurry) * min(1.0, dt * 6)
        // Lightning: two or three strokes, then dark; the thunder later, the further the later
        val f = time - struck; flash = if (f < 0 || f > 1.6) 0.0 else (if (f < .06) 1.0 else 0.0) + .75 * (if (f in second..second + .07) 1.0 else 0.0) + .55 * exp(-max(0.0, f - .02) * 9) + .7 * (if (f > second) exp(-(f - second) * 5.5) else 0.0); flash = min(1.0, flash) * (if (near) .85 else .5)
        if (thunder >= 0) { thunder -= dt; if (thunder < 0) out.sound(if (near) Noise.THUNDER else Noise.FAR_THUNDER, sin(bolt) * 60, 25.0, -cos(bolt) * 60, if (near) .9 else .8, some(.92, 1.05), 0.0, 0) }
        strikes -= dt; if (strikes < 0) { strikes = some(14.0, 30.0); if (!close) strike(some(-PI, PI), chance.nextInt(5) == 0) }
        crack -= dt; if (crack < 0) { crack = some(16.0, 40.0); val a = some(-PI, PI); out.sound(Noise.CRACK, sin(a) * 14, -1.0, -cos(a) * 14, .55, some(.8, 1.1), .4, 0) }
        drip -= dt; if (drip < 0) { drip = some(.35, 1.9); val a = some(-PI, PI); val d = some(1.2, 4.0); out.sound(Noise.DRIP, sin(a) * d, some(-1.6, -.9), -cos(a) * d, some(.25, .7), some(.8, 1.3), 0.0, 0) }
        // (small steps, so it walks the same however fast the pictures come)
        var left = dt; while (left > 1e-6) { val d = min(left, 1.0 / 90); king(d); left -= d }
        val w = legs; rex.x = w.x; rex.y = w.y; rex.z = w.z; rex.turn = w.turn; rex.here = act != Act.AWAY; body(dt)
        if (rex.here) { rex.at += dt * .55; w.pose("idle", rex.at, rex.bones); w.find(4, 0.0, 4.95, 6.0, mouth); w.find(2, 0.0, 3.2, 2.2, chest); out.follow(1, mouth[0], mouth[1], mouth[2]); out.follow(2, chest[0], chest[1], chest[2]) }
        pack(dt); herd(dt)
    }

    private fun watch(x: Double, y: Double, z: Double, eyes: Double, heads: Double) { val w = legs; w.gx = x; w.gy = y; w.gz = z; w.eyes = eyes; w.heads = heads }
    private fun king(dt: Double) {
        val t = time - since; val w = legs
        when (act) {
            // Behind the hill, out of sight; it's there all the time
            Act.AWAY -> { next -= dt; if (next < 0 && raptors.none { it.here && it.far < 30 }) { w.put(stage.come, START); visits++; go(Act.COMES) } }
            Act.COMES -> {
                once(1) { val a = -.55; out.sound(Noise.CRACK, sin(a) * 40, -1.0, -cos(a) * 40, 1.2, .82, .5, 0); strikes = max(strikes, 20.0) }
                // It noses about as it goes: now left, now right, near the ground
                val q = sin(time * .55) * .8 + sin(time * .23 + 1) * .5; val a = w.turn + q; w.low.to = .16 + .10 * sin(time * .4); w.jaw.to = .03; w.tilt.to = .05 * sin(time * .7); watch(w.x + sin(a) * 14, w.y + 3.5, w.z + cos(a) * 14, .6, .55)
                w.go(dt, PROWL, stage.stop, 1.2, 1.5); if (w.v < .03 && stage.stop - w.s < .3) go(Act.SEARCHES)
            }
            // It stands. It looks past you. Then its eye stops on you, then the head comes round, then the chest. Nothing for a while
            Act.SEARCHES -> {
                val seen = 1.7; if (t < seen) { val a = w.turn + .75 - .35 * t; watch(w.x + sin(a) * 14, w.y + 4.0, w.z + cos(a) * 14, .5, .7); w.low.to = .10 } else watch(0.0, 0.0, 0.0, 1.0, if (t < seen + .45) .25 else 1.0)
                if (t > seen + .9) w.twist.to = Leash.turn(atan2(-w.x, -w.z) - w.way.turn(w.s, 1.0)) * .55; w.tilt.to = if (t in seen + .8..seen + 2.6) .09 else 0.0; heart(1.05, .30)
                if (t > 4.2) { w.low.to = .42; w.jaw.to = .12; once(1) { out.sound(Noise.GROWL, chest[0], chest[1], chest[2], .9, .82, 0.0, 2) } } else w.jaw.to = .02
                w.go(dt, 0.0, w.s, 1.0, 2.0)
                if (t > 5.0 || t > seen + .8 && hurry > 2.2) { go(Act.CHARGES); w.twist.to = 0.0 }
            }
            // First the strides are seen from the side a little, then it turns to you. The feet dig in, the body goes on, the neck goes further still
            Act.CHARGES -> { val left = w.way.long - w.s; watch(0.0, -.1, 0.0, 1.0, 1.0); heart(.5, .45); once(1) { out.sound(Noise.CHARGE, chest[0], chest[1], chest[2], 1.0, some(.95, 1.02), 0.0, 2) }
                w.low.to = if (left < 7) 1.0 else .30; w.jaw.to = if (left < 5.5) .40 else .16 + .06 * sin(t * 8); w.reach.to = if (left < 4) 1.0 else 0.0; w.aside.to = if (left < 5) ASIDE else 0.0
                w.go(dt, FAST, w.way.long, 4.0, 5.2); if (left < .3 && w.v < .05) go(Act.LOOKS) }
            // One eye, very near. Only its breath and your heart
            Act.LOOKS -> { watch(0.0, 0.0, 0.0, 1.0, .45); w.low.to = 1.0 + .03 * sin(t * 1.1); w.jaw.to = .05 + .03 * sin(t * 1.9); w.reach.to = 1.0; w.aside.to = ASIDE + .06 * sin(t * .8); w.tilt.to = .10 * sin(t * .7 + .4); heart(.62, .75); w.go(dt, 0.0, w.s)
                if (t > 3.9) { w.jaw.to = .02; go(Act.STILL) } }
            // It holds its breath
            Act.STILL -> { watch(0.0, 0.0, 0.0, 1.0, .45); w.jaw.to = .02; heart(.55, .85); w.go(dt, 0.0, w.s); if (t > 1.0) once(1) { out.sound(Noise.INHALE, mouth[0], mouth[1], mouth[2], 1.0, 1.0, 0.0, 1) }; if (t > 1.45) { out.sound(Noise.ROAR, mouth[0], mouth[1], mouth[2], 1.0, some(.95, 1.0), 0.0, 1); go(Act.ROARS) } }
            // (the recording breathes in for half a second first) A short thrust at you, then the head goes up and back, and the body is seen again
            Act.ROARS -> { val k = if (t < .42) 0.0 else min(1.0, (t - .42) / .14) * (1 - ((t - 3.7) / .5).coerceIn(0.0, 1.0)); val back = ((t - 1.15) / 1.0).coerceIn(0.0, 1.0); watch(0.0, 0.0, 0.0, 1.0, 1.0); w.aside.to = if (t < .3) ASIDE * .5 else 0.0; w.jaw.to = .74 * k * (1 - .10 * back) + .02 * sin(t * 31) * k; w.up.to = if (t < .42) -.12 else (.10 + .30 * back) * k; w.low.to = 1.02 - .52 * back; w.reach.to = if (t in .35..1.1) 1.25 else .7 * (1 - back); w.tilt.to = .05 * k * sin(t * 11); if (k > .5) out.shake(.9 * (1 - .5 * back)); w.go(dt, 0.0, w.s)
                if (t > 4.3) go(Act.HEARS) }
            // Something calls, far off to the side: it's done with you
            Act.HEARS -> { once(1) { out.sound(Noise.CALL, -46.0, 4.0, -30.0, 1.1, .72, .3, 0) }; val on = ((t - .5) / .4).coerceIn(0.0, 1.0); watch(-30.0 * on, 2.0, -22.0 * on, 1.0, if (on > 0) .9 else .6); w.low.to = .38; w.jaw.to = .04; w.up.to = 0.0; w.reach.to = 0.0; w.tilt.to = 0.0; w.aside.to = 0.0; w.go(dt, 0.0, w.s); if (t > 2.1) go(Act.BACKS) }
            Act.BACKS -> { watch(-30.0, 2.0, -26.0, .8, .8); w.low.to = .22; val goal = w.way.long - BACK; w.go(dt, if (w.s > goal + .25) -1.5 else 0.0, if (w.s > goal + .25) 1e9 else w.s, 1.4, 1.6); if (w.s <= goal + .25 && abs(w.v) < .1 || t > 6) { w.take(stage.go, .1); go(Act.LEAVES) } }
            Act.LEAVES -> { val p = w.turn + .35 * sin(time * .6); val glance = t in 3.2..4.4; if (glance) watch(0.0, 0.0, 0.0, 1.0, .5) else watch(w.x + sin(p) * 14, w.y + 4, w.z + cos(p) * 14, .5, .4); w.low.to = .10; w.jaw.to = .02; w.go(dt, 3.3, 1e9, 1.0, 1.5); if (w.s > stage.go.long - 1) { next = some(60.0, 150.0); go(Act.AWAY) } }
        }
    }
    /** Lungs, nostrils, lids: slower than the pictures, always going on. */
    private fun body(dt: Double) {
        val still = act == Act.STILL; val run = act == Act.CHARGES; val every = if (run) .95 else if (act == Act.LOOKS || act == Act.HEARS || act == Act.BACKS) 2.1 else 3.4
        if (!still && act != Act.ROARS && act != Act.AWAY) breath += dt / every; if (breath > 1) { breath -= 1; val d = hypot(mouth[0], mouth[2]); puff = time; puffed = if (run) 1.0 else .8; if (d < 34) out.sound(if (act == Act.LOOKS && chance.nextInt(3) == 0) Noise.SNIFF else Noise.BREATH, mouth[0], mouth[1], mouth[2], if (act == Act.LOOKS) .9 else .7, some(.78, .92), hid(mouth[0], mouth[1], mouth[2]), 1) }
        val p = breath; var to = if (p < .42) 1 - p / .42 else (p - .42) / .58; val t = time - since; if (act == Act.ROARS) { to = if (t < .42) 1.2 else max(0.0, 1.2 - (t - .42) / 2.6); if (t > .5 && t < 3.6) { puff = time; puffed = 1.3 } }; air += (to - air) * min(1.0, dt * 6)
        nose += ((if (still) .1 else if (p > .5 || act == Act.ROARS) 1.0 else .2) - nose) * min(1.0, dt * 7); throat += ((if (act == Act.ROARS && t in .45..3.8) 1 + .25 * sin(time * 47) else 0.0) - throat) * min(1.0, dt * 18)
        blink -= dt; if (blink < 0) { blink = if (still || act == Act.SEARCHES) 5.0 else some(2.2, 6.0); if (!still && act != Act.ROARS) shut = time }; val b = time - shut; lid = if (b < .09) b / .09 else if (b < .16) 1.0 else max(0.0, 1 - (b - .16) / .20)
    }
    /** Your own heart. */
    private fun heart(every: Double, loud: Double) { if (time > beat) { beat = time + every; out.sound(Noise.HEART, 0.0, -.4, .1, loud, 1.0, 0.0, 0) } }

    /** Raptors: out of the fog on one side, across between the trees, and into the fog on the other. Now and then they stop and look at you. When the big one comes they flee. */
    private fun pack(dt: Double) {
        val flee = act == Act.COMES && legs.s > 30 || act == Act.SEARCHES || act == Act.CHARGES
        if (raptors.none { it.here }) {
            pack -= dt; if (pack > 0 || rex.here && act != Act.LEAVES || rex.here && legs.s < 45) return
            side = if (chance.nextBoolean()) 1.0 else -1.0; raptors.forEachIndexed { i, r -> val p = track(side, i) ?: return@forEachIndexed; if (i > 0 && chance.nextInt(3) == 0) return@forEachIndexed; r.here = true; r.wait = some(1.6, 3.4); r.at = 0.0; quick[i].put(p, .3 + i * 2.2); r.x = quick[i].x; r.y = quick[i].y; r.z = quick[i].z }; if (raptors.none { it.here }) pack = 5.0; voiced = false; return
        }
        raptors.forEachIndexed { i, r -> if (r.here) { val w = quick[i]
            val at = w.way.long * (.44 + .05 * i); val stand = !flee && i != 1 && w.s <= at + .2 && r.wait > 0; if (stand && w.v < .05 && w.s > at - .5) { r.wait -= dt; w.gx = 0.0; w.gy = 0.0; w.gz = 0.0; w.heads = 1.0; w.eyes = 1.0; w.low.to = .1; if (!voiced) { voiced = true; out.sound(Noise.RAPTOR, r.x, r.y + 1, r.z, .8, some(.9, 1.15), hid(r.x, r.y + 1, r.z), 0) } } else { w.heads = 0.0; w.low.to = .35 }
            var left = dt; while (left > 1e-6) { val d = min(left, 1.0 / 90); w.go(d, if (flee) 8.0 else 5.6, if (stand) at else 1e9, 5.0, 6.0); left -= d }; r.x = w.x; r.y = w.y; r.z = w.z; r.turn = w.turn; r.at += dt; w.pose("idle", r.at, r.bones); if (w.s > w.way.long - .5) r.here = false } }
        if (raptors.none { it.here }) pack = some(26.0, 65.0)
    }
    private var voiced = false
    /** A way for raptor i from fog to fog, past the trees: a few tries, else none. */
    private fun track(from: Double, i: Int): Path? { repeat(40) {
        val d = some(10.5, 15.0) + i * 1.8; val p = Path.through(from * 46, -46.0 - 4 * i, from * some(24.0, 30.0), -some(31.0, 37.0), from * some(8.0, 12.0), -d - 3, -from * some(2.0, 5.0), -d, -from * some(16.0, 20.0), -some(20.0, 26.0), -from * 34, -some(42.0, 47.0), -from * 48, -58.0)
        if (stage.trees.all { t -> hypot(t.x, t.z) > 60 || p.near(t.x, t.z) > t.r + .55 }) return p }; return null }

    /** Long necks, far off: out of the fog and into it, only shadows, slow, and a call. */
    private fun herd(dt: Double) {
        if (herd.none { it.here }) { herdNext -= dt; if (herdNext > 0 || rex.here && act != Act.LEAVES) return; val s = if (chance.nextBoolean()) 1.0 else -1.0; herd.forEachIndexed { i, b -> b.here = true; b.path = Path.through(s * 96, -62.0 - 7 * i, s * 45, -56.0 - 7 * i, 0.0, -57.0 - 7 * i, -s * 45, -62.0 - 7 * i, -s * 96, -74.0 - 7 * i); b.s = i * 9.0; b.x = b.path!!.x(b.s); b.z = b.path!!.z(b.s); b.y = stage.height(b.x, b.z) }; out.sound(Noise.CALL, s * 50, 4.0, -40.0, .8, .7, .3, 0); return }
        herd.forEachIndexed { i, b -> if (b.here) { val p = b.path!!; b.s += 1.9 * dt; b.x = p.x(b.s); b.z = p.z(b.s); b.turn = p.turn(b.s, 4.0); b.y = stage.height(b.x, b.z) - .15; b.at += 1.9 * dt / LONG * b.shape.long("walk"); b.shape.legs = null; b.shape.shift.fill(0.0); b.shape.turns.forEach { it[0] = 0.0; it[1] = 0.0; it[2] = 0.0; it[3] = 1.0 }; b.shape.pose("walk", b.at, "walk", b.at, 0.0, b.bones); if (b.s > p.long - 1) b.here = false } }
        if (herd.none { it.here }) herdNext = some(60.0, 140.0)
    }

    /** For tests over the cable: it comes at once; or it's before you already. */
    fun call(close: Boolean) { next = 0.0; if (close) { legs.put(stage.come, stage.come.long - 2.5); legs.low.set(1.0); go(Act.CHARGES) } }

    companion object { private const val FIRST = 24.0; private const val START = 14.0; private const val PROWL = 3.5; private const val FAST = 9.4; private const val BACK = 3.0; private const val ASIDE = .42
        /** The T. rex is this much larger than its model: the largest there ever was. The same from its first step to its last. */
        const val BIG = 1.3
        /** How far a long neck gets with one round of its movement (m). */
        private const val LONG = 6.4
        private val STEPS = arrayOf(Noise.STEP, Noise.STEP2, Noise.STEP3)
    }
}
