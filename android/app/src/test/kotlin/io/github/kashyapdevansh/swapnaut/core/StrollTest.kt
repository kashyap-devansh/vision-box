package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class StrollTest {
    private val none = DoubleArray(3)
    private val out = object : Desk.Out {
        override fun turned(e: HandPointer.Event, late: Long) = Unit
        override fun full() = Unit
        override fun buzz() = Unit
        override fun closed(w: WebWindow) = Unit
        override fun page(w: WebWindow, a: PageTouch.Action, u: Double, v: Double, t: Long) = Unit
        override fun back(w: WebWindow) = Unit
        override fun reload(w: WebWindow) = Unit
        override fun open(app: App) = Unit
    }
    /** A desk and somebody who walks: you, and which way you look. */
    private inner class Room(vararg ids: Int) {
        val desk = Desk(out, 0.55, 2.0); val you = DoubleArray(3); var yaw = 0.0; var pitch = 0.0; var t = 1000L; private val q = Quat.identity(); private val p = Quat.identity()
        init { go(3000); for (i in ids) { desk.open(i); go(1500) } }
        fun go(ms: Long) { val end = t + ms; while (t < end) { t += 16; Quat.axis(0.0, 1.0, 0.0, yaw, q); Quat.axis(1.0, 0.0, 0.0, pitch, p); Quat.mul(q, p, q); desk.frame(t, q, none, null, q, t, you) } }
        fun walk(x: Double, z: Double, ms: Long = 1000) { val x0 = you[0]; val z0 = you[2]; val n = ms / 16; for (i in 1..n) { you[0] = x0 + (x - x0) * i / n; you[2] = z0 + (z - z0) * i / n; go(16) } }
        fun w(id: Int) = desk.windows.first { it.id == id }
        /** Where it is in the room. */
        fun spot(id: Int) = DoubleArray(3) { w(id).middle[it] + you[it] }
    }
    private fun same(what: String, a: DoubleArray, b: DoubleArray, near: Double = 1e-3) { for (i in 0..2) assertEquals("$what $i", a[i], b[i], near) }

    @Test fun pinnedItStaysInTheRoom() {
        val r = Room(1, 2); val a = r.spot(1); val b = r.spot(2)
        r.walk(0.8, -0.5); same("first", a, r.spot(1)); same("second", b, r.spot(2))
        r.yaw = 1.2; r.go(2000); r.walk(-1.0, 1.0); same("first", a, r.spot(1)); same("second", b, r.spot(2))
        r.walk(0.0, 0.0); assertFalse(r.w(1).walked); same("first", a, r.spot(1))
    }
    @Test fun unpinnedItComesAlong() {
        val r = Room(1); r.desk.followOrStay(r.w(1)); r.go(1000); val m = r.w(1).middle.copyOf()
        r.walk(1.0, -1.0); same("before you", m, r.w(1).middle); assertTrue(r.w(1).follow)
        r.desk.followOrStay(r.w(1)); r.go(1000); val a = r.spot(1); r.walk(0.0, 0.0); same("pinned again", a, r.spot(1))
    }
    /** From where it is, without a jump. */
    @Test fun unpinnedAfterAWalk() {
        val r = Room(1); r.walk(0.9, -0.6); val m = r.w(1).middle.copyOf(); r.desk.followOrStay(r.w(1)); r.go(16)
        assertTrue(hypot(hypot(m[0] - r.w(1).middle[0], m[1] - r.w(1).middle[1]), m[2] - r.w(1).middle[2]) < 0.05); assertFalse(r.w(1).walked)
    }
    @Test fun youWalkThroughIt() {
        val r = Room(1); val w = r.w(1); val z = w.middle[2]; val seen = ArrayList<Double>()
        r.walk(0.0, z + 1.0); assertEquals(1.0, w.clear, 0.0)
        var gone = false; for (i in 1..40) { r.walk(0.0, z + 1.0 - i * 0.05, 32); seen.add(w.clear); if (w.clear == 0.0) gone = true }
        assertTrue("gone as you pass", gone); assertTrue("you're behind it", w.rear); assertEquals("whole again", 1.0, w.clear, 0.0)
        for ((a, b) in seen.zipWithNext()) assertTrue("no jump: $a $b", abs(a - b) < 0.35)
        same("it hasn't moved", doubleArrayOf(0.0, w.middle[1], z), r.spot(1))
        // Turning round you can't press what you only see from behind
        r.yaw = PI; r.go(500); assertEquals(WebWindow.Part.NONE, r.desk.over); r.walk(0.0, 0.0); assertFalse(w.rear)
    }
    @Test fun theNearerOneLiesOver() {
        val r = Room(1, 2); val x = r.w(1).middle[0]; assertSame(r.desk.windows.last(), r.desk.drawn.last())
        r.walk(x, -1.2); assertSame(r.w(1), r.desk.drawn.last())
    }
    @Test fun aFistBringsThemBeforeYou() {
        val r = Room(1, 2); r.walk(2.0, 1.5); r.yaw = 0.7; r.desk.toFront(); r.go(3000); val w = r.desk.front!!
        assertEquals(0.7, w.yaw, 0.02); assertEquals(w.goalFar * w.back, hypot(hypot(w.middle[0], w.middle[1]), w.middle[2]), 0.01)
        same("its roundness is round you", none, w.axis, 1e-3)
    }
    /** In the hand it starts where it is, and the further walk is told from there. */
    @Test fun draggedAfterAWalk() {
        val r = Room(1); r.walk(0.3, -0.8); val w = r.w(1); val m = w.middle.copyOf(); val h = r.desk.drag(w); r.go(16)
        assertTrue(hypot(m[0] - w.middle[0], m[2] - w.middle[2]) < 0.05); h.end(false); r.go(1500); val a = r.spot(1); r.walk(1.0, 0.0); same("there", a, r.spot(1))
    }
    @Test fun whatIsPointedAtIsWhatIsSeen() {
        val r = Room(1); val w = r.w(1); r.walk(0.7, -0.9); val d = DoubleArray(3) { w.middle[it] / w.away }
        assertTrue(w.meet(none, d)); assertEquals(WebWindow.W / 2.0, w.u, 2.0); assertEquals(WebWindow.H / 2.0, w.v, 2.0)
        assertEquals("the way to it", kotlin.math.atan2(-w.middle[0], -w.middle[2]), w.goalYaw, 1e-6)
    }

    /** It opens before you, wherever you've gone, as far away as always. */
    @Test fun opensBeforeYouAfterAWalk() {
        val r = Room(1); val usual = r.w(1).away; r.walk(2.5, 3.0); r.yaw = 1.4; r.pitch = 0.1; r.go(200); val w = r.desk.open(2); r.go(16)
        assertEquals(1.4, w.yaw, 0.01); assertEquals(0.1, w.pitch, 0.1); assertEquals(usual, w.away, 0.02); assertEquals(1.0, w.grow.to, 1e-9)
        val a = r.spot(2); r.go(2000); same("and stays", a, r.spot(2)); r.walk(1.5, 2.0); same("and stays", a, r.spot(2))
    }
    /** What's pinned stands just there: it stays; the new one comes before it and looks as large as ever. */
    @Test fun opensBeforeWhatStandsThere() {
        val r = Room(1); r.walk(0.0, -0.5); val a = r.spot(1); val w = r.desk.open(2); r.go(2000)
        same("the old one", a, r.spot(1)); assertTrue(w.away < r.w(1).away); assertEquals(w, r.desk.drawn.last()); assertEquals(0.0, w.yaw, 0.01); assertEquals(1.0, w.grow.to * r.w(1).goalFar / w.goalFar, 0.01)
    }
    @Test fun opensBesideWhatIsTooNear() { val r = Room(1); r.walk(0.0, -1.1); val a = r.spot(1); val w = r.desk.open(2); r.go(2000); same("the old one", a, r.spot(1)); assertTrue(abs(w.yaw) > 0.3) }
    @Test fun calledFromTheMenuItComes() {
        val r = Room(1, 2); val usual = r.w(1).goalFar; r.walk(-2.0, 2.0); r.yaw = -2.0; r.go(100); r.desk.bring(r.w(1)); r.go(3000); assertEquals(-2.0, r.w(1).yaw, 0.02); assertEquals(usual, r.w(1).away, 0.02)
    }
    /** Brought together by a fist, none lies over another. */
    @Test fun aFistAfterAWalkOverlapsNothing() {
        val r = Room(1, 2, 3); r.walk(0.5, 4.0); r.desk.toFront(); r.go(4000); val all = r.desk.windows
        for (a in all) for (b in all) if (a !== b) assertTrue("${a.id} ${b.id}", a.yaw + a.left <= b.yaw - b.right + 1e-3 || b.yaw + b.left <= a.yaw - a.right + 1e-3 || abs(a.pitch - b.pitch) > 0.3)
    }
    @Test fun pinnedAndUnpinnedItKeepsItsDistance() {
        val r = Room(1); val w = r.w(1); val d = w.away; r.desk.followOrStay(w); r.go(2000); assertEquals(d, w.away, 1e-3); r.desk.followOrStay(w); r.go(2000); assertEquals(d, w.away, 1e-3)
        r.walk(0.0, 0.9); val far = w.away; r.desk.followOrStay(w); r.go(2000); assertEquals(far, w.away, 0.01); r.walk(1.0, 1.0); r.desk.followOrStay(w); r.go(2000); assertEquals(far, w.away, 0.01)
    }
    /** Walking about and doing all sorts of things: nothing pinned moves, turns or changes its size by itself. */
    @Test fun nothingMovesByItself() {
        for (seed in 1..60) {
            val k = java.util.Random(seed.toLong()); val r = Room(1, 2, 3); var n = 3; r.desk.larger(1.8); r.desk.set(Settings().with(Choice.FOLLOW, seed % 2)); r.go(1500); r.walk(1.5, 1.5)
            class Was(val at: DoubleArray, val turn: DoubleArray, val scale: Double, val bend: Double)
            fun was(w: WebWindow) = Was(r.spot(w.id), w.turn.copyOf(), w.scale, w.bend)
            for (step in 1..14) {
                val kept = r.desk.windows.filter { it.rooted && !it.closing }.associateWith(::was); val what = k.nextInt(9)
                when (what) {
                    0 -> if (r.desk.windows.count { !it.closing } < 5) { val w = r.desk.open(++n); r.go(16); val others = r.desk.windows.filter { it !== w && !it.closing && !it.follow }
                        assertTrue("$seed/$step new one is before you: ${w.yaw} at ${r.yaw}", abs(Leash.turn(w.yaw - r.yaw)) < 0.05 || others.any { it.rooted && it.away < 1.2 || it.rooted && abs(Leash.turn(it.goalYaw - r.yaw)) < 1.5 }) }
                    1 -> r.desk.larger(1.0, 1.8); 2 -> r.desk.larger(1.8, 1.8)
                    3 -> r.desk.windows.filter { !it.closing && it !in kept }.randomOrNull(kotlin.random.Random(seed))?.let(r.desk::followOrStay)
                    4 -> { r.desk.showMenu(); r.go(600); r.desk.toggleMenu() }
                    5 -> r.yaw = k.nextDouble() * 6 - 3
                    6 -> if (kept.size > 2) r.desk.close(kept.keys.last())
                    7 -> { r.desk.toggleCinema(); r.go(7000); r.desk.cinema.leave(); r.go(5000) }
                    else -> r.walk(k.nextDouble() * 5 - 2.5, k.nextDouble() * 5 - 2.5)
                }
                r.go(1500)
                for ((w, a) in kept) assertFalse("$seed/$step $what: still the cinema", w.seated)
                for ((w, a) in kept) if (!w.closing && w in r.desk.windows) {
                    same("$seed/$step did $what: window ${w.id}", a.at, r.spot(w.id), 1e-4); assertEquals("$seed/$step did $what: size of ${w.id}", a.scale, w.scale, 1e-6); assertEquals("$seed/$step did $what: roundness", a.bend, w.bend, 1e-3); assertTrue("$seed/$step did $what: turned", Quat.angle(a.turn, w.turn) < 1e-3)
                }
            }
        }
    }

    // ARCore's side: its world is turned, its looks come 30 times a second and tremble
    private class Walk(val world: Double = 0.6) {
        val s = Stroll(0.08); var t = 1_000_000_000L; val ours = Quat.identity(); private val q = Quat.identity(); private val turn = Quat.identity(); private val e = DoubleArray(3); private val a = DoubleArray(3)
        var nudged = 0.0
        /** The neck is at x, z, looking to yaw; slid: so far our own direction is wrong. */
        fun see(x: Double, z: Double, yaw: Double = 0.0, slid: Double = 0.0) {
            t += 33_333_333; Quat.axis(0.0, 1.0, 0.0, yaw, q); Quat.axis(0.0, 1.0, 0.0, yaw + slid, ours); Quat.rotate(q, 0.0, Stroll.UP, -0.08, e)
            Quat.axis(0.0, 1.0, 0.0, world, turn); Quat.rotate(turn, x + e[0], e[1], z + e[2], a); Quat.mul(turn, q, q); nudged += s.look(t, a[0] + 3, a[1] + 1, a[2] - 2, q, ours, ours); s.frame(t, t / 1_000_000)
        }
    }
    @Test fun whereYouAre() {
        val w = Walk(); w.see(0.0, 0.0); same("you begin where you are", none, w.s.you)
        for (i in 1..60) w.see(i / 60.0, -i / 30.0); same("walked", doubleArrayOf(1.0, 0.0, -2.0), w.s.you, 0.02)
        for (i in 1..60) w.see(1 - i / 60.0, -2 + i / 30.0); for (i in 1..30) w.see(0.0, 0.0); same("and back", none, w.s.you, 0.005)
    }
    @Test fun turningTheHeadIsNoWalking() { val w = Walk(); w.see(0.0, 0.0); for (i in 1..90) { w.see(0.0, 0.0, i * PI / 90); assertTrue(hypot(w.s.you[0], w.s.you[2]) < 1e-6) } }
    @Test fun lostAndFound() {
        val w = Walk(); w.see(0.0, 0.0); for (i in 1..30) w.see(i / 60.0, 0.0); val x = w.s.you[0]; w.s.lost(); w.s.frame(w.t, w.t / 1_000_000); assertEquals(x, w.s.you[0], 0.02)
        w.see(1.0, 0.0); assertTrue("no jump", w.s.you[0] < 0.7); var was = w.s.you[0]
        for (i in 1..60) { w.see(1.0, 0.0); assertTrue(w.s.you[0] - was < 0.09); was = w.s.you[0] }; assertEquals("there again", 1.0, w.s.you[0], 0.005)
    }
    @Test fun inTheCinemaNothingMoves() {
        val w = Walk(); w.see(0.0, 0.0); w.s.hold = true; for (i in 1..30) w.see(i / 30.0, 0.0); same("held", none, w.s.you)
        w.s.hold = false; w.see(1.0, 0.0); assertTrue(w.s.you[0] < 0.3); for (i in 1..60) w.see(1.0, 0.0); assertEquals(1.0, w.s.you[0], 0.01)
    }
    /** Our own direction slides: it's turned back slowly, the right way. */
    @Test fun theDirectionIsPutRight() {
        val w = Walk(); w.see(0.0, 0.0); var slid = 0.05; for (i in 1..1200) { val n = w.nudged; w.see(0.0, 0.0, 0.0, slid); val d = w.nudged - n; if (i > 3) assertTrue(abs(d) < 0.0008); slid += d }
        assertTrue("$slid", abs(slid) < 0.01)
    }

    /** To another room and back: the tracking's world slips meanwhile and is put right at once. Every window is where it really was. */
    @Test fun whenTheWorldIsPutRightTheWindowsStay() {
        val r = Room(1, 2); val s = Stroll(0.0); r.desk.ground = s; val slip = DoubleArray(3); val q = Quat.identity(); var made = 0; var held = 0
        s.pins = { p -> made++; held++; val real = DoubleArray(3) { p[it] - slip[it] }; object : Pin { override fun at(out: DoubleArray): Boolean { for (i in 0..2) out[i] = real[i] + slip[i]; return true }; override fun drop() { held-- } } }
        val real = DoubleArray(3); var t = 1_000_000_000L
        fun step() { t += 33_333_333; Quat.axis(0.0, 1.0, 0.0, r.yaw, q); s.look(t, real[0] + slip[0], Stroll.UP, real[2] + slip[2], q, q, q); s.frame(t, t / 1_000_000); s.you.copyInto(r.you); r.go(33) }
        fun walk(x: Double, z: Double) { val a = real[0]; val b = real[2]; for (i in 1..120) { real[0] = a + (x - a) * i / 120; real[2] = b + (z - b) * i / 120; step() } }
        fun where(id: Int) = DoubleArray(3) { r.w(id).middle[it] + real[it] }
        repeat(30) { step() }; val a = where(1); val b = where(2); assertEquals(2, made)
        r.yaw = PI / 2; walk(-3.0, 1.0); for (i in 1..60) { slip[0] += .004; slip[2] -= .003; step() }; walk(-6.0, 3.0); same("slipped while away", a, where(1), 0.03)
        slip[0] = -.1; slip[2] = .15; r.yaw = -PI / 2; walk(0.0, 0.0); r.yaw = 0.0; repeat(60) { step() }
        same("first", a, where(1), 0.01); same("second", b, where(2), 0.01); assertEquals("no pins for nothing", 2, made)
        // Put right while you look at it: it glides
        slip[0] += .2; var was = where(1)[0]; for (i in 1..90) { step(); val n = where(1)[0]; assertTrue("${n - was}", abs(n - was) < 0.21); was = n }; same("again", a, where(1), 0.01)
        r.desk.followOrStay(r.w(1)); r.go(100); assertEquals(1, held); r.desk.close(r.w(2)); r.go(1500); assertEquals(0, held)
    }
    /** Through doors you turn much: what our direction slid by is right again before you're there. */
    @Test fun turningPutsTheDirectionRightSooner() {
        val w = Walk(); w.see(0.0, 0.0); var slid = 0.07; var yaw = 0.0
        for (i in 1..150) { yaw += PI / 150; val n = w.nudged; w.see(0.0, 0.0, yaw, slid); val d = w.nudged - n; if (i > 1) assertTrue(abs(d) < PI / 150 * 0.06 + 0.0008); slid += d }
        assertTrue("$slid", abs(slid) < 0.01)
    }
    @Test fun anotherWorldMovesNobody() {
        val w = Walk(); w.see(0.0, 0.0); for (i in 1..30) w.see(i / 30.0, 0.0); val era = w.s.era; val b = Walk(2.0)
        for (i in 1..40) { b.t = w.t; b.see(1.0, 0.0); w.t = b.t; w.s.look(w.t, 50.0, 1.0, 7.0, doubleArrayOf(0.0, sin(1.0), 0.0, cos(1.0)), b.ours, b.ours); w.s.frame(w.t, w.t / 1_000_000) }
        assertEquals(era + 1, w.s.era); for (i in 1..40) { w.t += 33_333_333; w.s.look(w.t, 50.0, 1.0, 7.0, doubleArrayOf(0.0, sin(1.0), 0.0, cos(1.0)), b.ours, b.ours); w.s.frame(w.t, w.t / 1_000_000) }
        same("you are where you were", doubleArrayOf(1.0, 0.0, 0.0), w.s.you, 0.03); assertTrue(w.s.sure)
    }
    /** As on the phone: it slides by half a degree a second, all the time. */
    @Test fun theSensorSlidesAllTheTime() {
        val deg = PI / 180; for (fast in listOf(.53, -.3, 1.0)) { val w = Walk(); w.see(0.0, 0.0); var slid = 0.0; var worst = 0.0
            for (i in 1..3600) { slid -= fast * deg / 30; val n = w.nudged; w.see(0.0, 0.0, 0.0, slid); slid += w.nudged - n; worst = maxOf(worst, abs(slid)); if (i > 1500) assertTrue("$fast: ${slid / deg} after ${i / 30} s", abs(slid) < .15 * deg) }
            println("slides $fast: worst ${worst / deg}, learned ${w.s.creep / deg}"); assertEquals(fast, w.s.creep / deg, .03)
            // Nothing to be seen for five seconds
            for (i in 1..150) { w.t += 33_333_333; slid += w.s.blind(w.t) - fast * deg / 30 }; assertTrue("blind: ${slid / deg}", abs(slid) < .3 * deg) }
    }
    /** Wrong by 4 degrees all at once: right again, and hardly beyond. */
    @Test fun aSlipIsPutRight() {
        val deg = PI / 180; val w = Walk(); w.see(0.0, 0.0); var slid = 4 * deg; var beyond = 0.0; for (i in 1..2400) { val n = w.nudged; w.see(0.0, 0.0, 0.0, slid); slid += w.nudged - n; beyond = minOf(beyond, slid) }
        println("slip: beyond ${beyond / deg}, left ${slid / deg}"); assertTrue("${beyond / deg}", beyond > -1.5 * deg); assertTrue(abs(slid) < .2 * deg)
    }

    /** Somebody walks with the camera's tracking, that trembles and is put right now and then. */
    private inner class Real(vararg ids: Int, val k: java.util.Random = java.util.Random(1)) {
        val r = Room(*ids); val s = Stroll(0.0); val slip = DoubleArray(3); val at = DoubleArray(3); var t = 1_000_000_000L; private val q = Quat.identity(); private val q2 = Quat.identity(); var held = 0; var blind = false
        init { r.desk.ground = s; s.pins = { p -> held++; val real = DoubleArray(3) { p[it] - slip[it] }; object : Pin { override fun at(out: DoubleArray): Boolean { for (i in 0..2) out[i] = real[i] + slip[i]; return true }; override fun drop() { held-- } } }; go(40) }
        fun step() { t += 33_333_333; Quat.axis(0.0, 1.0, 0.0, r.yaw, q); Quat.axis(1.0, 0.0, 0.0, r.pitch, q2); Quat.mul(q, q2, q); val e = DoubleArray(3); Quat.rotate(q, 0.0, Stroll.UP, 0.0, e)
            if (blind) s.blind(t) else s.look(t, at[0] + slip[0] + e[0] + k.nextGaussian() * .0005, e[1] + k.nextGaussian() * .0005, at[2] + slip[2] + e[2] + k.nextGaussian() * .0005, q, q, q); s.frame(t, t / 1_000_000); s.you.copyInto(r.you); r.go(33) }
        fun go(n: Int) = repeat(n) { step() }
        fun walk(x: Double, z: Double) { val a = at[0]; val b = at[2]; val n = (hypot(x - a, z - b) * 30).toInt().coerceAtLeast(10); for (i in 1..n) { at[0] = a + (x - a) * i / n; at[2] = b + (z - b) * i / n; step() } }
        fun turn(y: Double, p: Double) { val a = r.yaw; val b = r.pitch; for (i in 1..20) { r.yaw = a + (y - a) * i / 20; r.pitch = b + (p - b) * i / 20; step() } }
        fun where(w: WebWindow) = DoubleArray(3) { w.middle[it] + at[it] }
    }
    @Test fun followAndPinAgainAndAgain() {
        val bad = ArrayList<String>()
        for (seed in 1..40) {
            val k = java.util.Random(seed.toLong()); val x = Real(1, 2, 3, k = k); x.r.desk.larger(1.68); x.go(60)
            for (step in 1..25) {
                val all = x.r.desk.windows.toList(); val kept = all.filter { !it.follow }.associateWith { Triple(x.where(it), it.scale, it.turn.copyOf()) }; val what = k.nextInt(5); var did = what.toString(); var touched: WebWindow? = null
                when (what) {
                    0, 1 -> { val w = all[k.nextInt(all.size)]; touched = w; did = (if (w.follow) "pin" else "follow") + w.id; val m = w.middle.copyOf(); val sc = w.scale; x.r.desk.followOrStay(w); x.go(45)
                        if (hypot(hypot(m[0] - w.middle[0], m[1] - w.middle[1]), m[2] - w.middle[2]) > .03) bad += "$seed/$step $did itself moved ${m.toList()} ${w.middle.toList()}"; if (abs(sc - w.scale) > 1e-6) bad += "$seed/$step $did itself size" }
                    2 -> x.turn(k.nextDouble() * 5 - 2.5, k.nextDouble() * .8 - .4)
                    3 -> x.walk(k.nextDouble() * 5 - 2.5, k.nextDouble() * 5 - 2.5)
                    4 -> { x.slip[0] = k.nextDouble() * .3; x.slip[2] = k.nextDouble() * .3; x.go(90) }
                }
                x.go(60)
                for ((w, a) in kept) if (w !== touched) { val n = x.where(w); val d = hypot(hypot(a.first[0] - n[0], a.first[1] - n[1]), a.first[2] - n[2]); if (d > .02) bad += "$seed/$step $did: ${w.id} moved %.3f".format(d); if (abs(a.second - w.scale) > 1e-6) bad += "$seed/$step $did: ${w.id} size"; if (Quat.angle(a.third, w.turn) > .03) bad += "$seed/$step $did: ${w.id} turned %.3f".format(Quat.angle(a.third, w.turn)) }
            }
        }
        println("BAD ${bad.size}"); bad.take(40).forEach { println("BAD $it") }; assertTrue(bad.isEmpty())
    }
    /** As far as you see it: pinned while the camera doesn't know where you are, it stays there when it knows again. */
    @Test fun pinnedWhileTheCameraIsLost() {
        val x = Real(1, 2); val w = x.r.w(1); val other = x.where(x.r.w(2)); x.r.desk.followOrStay(w); x.go(30); x.blind = true; x.walk(1.2, .5); x.r.desk.followOrStay(w); x.go(30); val a = x.where(w)
        x.blind = false; x.go(90); same("where you saw it", a, x.where(w), .02); same("the other is back at its place", other, x.where(x.r.w(2)), .02)
        // opened while lost, and while it's just finding back
        x.blind = true; x.walk(0.0, 1.0); x.r.yaw = 2.5; val n = x.r.desk.open(3); x.go(30); val b = x.where(n); x.blind = false; x.go(90); same("opened while lost", b, x.where(n), .02)
    }
    @Test fun allSortsOfThingsWithFollowing() {
        val bad = ArrayList<String>(); val did = HashMap<String, Int>()
        for (seed in 1..60) {
            val k = java.util.Random(seed.toLong() + 100); val x = Real(1, 2, 3, k = k); val desk = x.r.desk; desk.larger(1.68); x.go(60); var n = 3; val log = ArrayList<String>()
            for (step in 1..25) {
                val all = desk.windows.filter { !it.closing }; val kept = all.filter { !it.follow }.associateWith { Triple(x.where(it), it.scale, it.rooted) }; val touched = HashSet<WebWindow>(); var pushes = false; val w = all[k.nextInt(all.size)]
                val what = when (k.nextInt(9)) {
                    0, 1 -> { touched += w; desk.followOrStay(w); x.go(k.nextInt(10)); "toggle${w.id}" }
                    2 -> { touched += w; desk.followOrStay(w); x.walk(k.nextDouble() * 3 - 1.5, k.nextDouble() * 3 - 1.5); "togglewalk${w.id}" }
                    3 -> { x.turn(k.nextDouble() * 5 - 2.5, k.nextDouble() * .6 - .3); touched += w; desk.followOrStay(w); "turntoggle${w.id}" }
                    4 -> { x.blind = true; x.walk(x.at[0] + k.nextDouble() - .5, x.at[2] + k.nextDouble() - .5); touched += w; desk.followOrStay(w); x.go(5); x.blind = false; "losttoggle${w.id}" }
                    5 -> { x.walk(k.nextDouble() * 5 - 2.5, k.nextDouble() * 5 - 2.5); "walk" }
                    6 -> { pushes = true; if (all.size < 5) desk.open(++n) else { desk.close(w); touched += w }; "open/close" }
                    7 -> { desk.larger(1.0, 1.68); x.go(20); desk.larger(1.68, 1.68); "rocks" }
                    else -> { pushes = true; touched += w; desk.bring(w); "bring${w.id}" }
                }
                x.go(100); log += what; did.merge(what.filter { it.isLetter() }, 1, Int::plus)
                for ((v, a) in kept) if (v !in touched && !v.closing && (a.third || !pushes)) { val p = x.where(v); val d = hypot(hypot(a.first[0] - p[0], a.first[1] - p[1]), a.first[2] - p[2]); if (d > .03) bad += "$seed/$step $what: ${v.id} moved %.3f rooted ${a.third} after ${log.takeLast(4)}".format(d); if (abs(a.second - v.scale) > 1e-6) bad += "$seed/$step $what: ${v.id} size ${a.second} ${v.scale}" }
            }
        }
        println("ALL ${bad.size} $did"); bad.take(25).forEach { println("ALL $it") }; assertTrue(bad.isEmpty())
    }
}
