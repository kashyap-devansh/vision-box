package io.github.kashyapdevansh.swapnaut.core

import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DinosaursTest {
    private class Heard(val at: Double, val n: Dinosaurs.Noise, val x: Double, val z: Double, val loud: Double, val doing: String)
    private class World(seed: Int) {
        val heard = ArrayList<Heard>(); var shaken = 0.0
        val d: Dinosaurs = Dinosaurs(stage, listOf("rex", "raptor", "brachio").map { Beast(file("$it.bin")) }, object : Dinosaurs.Out {
            override fun sound(n: Dinosaurs.Noise, x: Double, y: Double, z: Double, loud: Double, speed: Double, hid: Double, on: Int) { heard.add(Heard(w().time, n, x, z, loud, w().doing)); assertTrue("$n", x.isFinite() && y.isFinite() && z.isFinite() && speed in .5..1.5 && hid in 0.0..1.0) }
            override fun follow(on: Int, x: Double, y: Double, z: Double) = assertTrue(x.isFinite() && y.isFinite() && z.isFinite())
            override fun shake(k: Double) { shaken = maxOf(shaken, k); assertTrue(k in 0.0..1.0) } }, Random(seed))
        private fun w() = d
        fun go(s: Double, look: (Double) -> Double = { 0.0 }, each: () -> Unit = {}) { repeat((s * 60).toInt()) { d.frame(if (it % 3 == 0) 16 else 17, look(d.time)); each() } }
    }
    companion object {
        private fun file(n: String): ByteBuffer = ByteBuffer.wrap((File("src/main/assets/places/$n").takeIf { it.exists() } ?: File("app/src/main/assets/places/$n")).readBytes()); private val stage by lazy { Stage(file("stage.bin")) }
        /** How much of it the fog leaves (as in render/PlaceLook.kt). */
        fun clear(r: Double) = exp(-(r / 40).pow(1.5))
    }

    /** The heart of it: a foot that's down doesn't move, isn't in the air and isn't in the ground, whatever the body does. */
    @Test fun aFootThatIsDownStays() { for (seed in 1..2) {
        val w = World(seed); w.d.call(false); val p = DoubleArray(3); var most = 0.0; var worst = ""; var air = 0.0; var downs = 0; var both = 0; var n = 0; val was = HashMap<Int, Pair<Double, Double>>(); var skin = 0.0; var sunk = 0.0; var quick = 0.0; var before = 0.0; var where = ""
        w.go(62.0) { if (w.d.rex.here) w.d.legs.feet.forEachIndexed { i, f ->
            w.d.legs.find(13 + 7 * i, w.d.rex.shape.home(13 + 7 * i, 0), w.d.rex.shape.home(13 + 7 * i, 1), w.d.rex.shape.home(13 + 7 * i, 2), p)
            if (f.down) { downs++; val o = was[i]; if (o != null) skin = maxOf(skin, hypot(p[0] - o.first, p[2] - o.second)); was[i] = p[0] to p[2]; val off = hypot(p[0] - f.atX, p[2] - f.atZ); if (off > most) { most = off; worst = "${w.d.doing} v=${w.d.legs.v} foot $i since ${f.since}" }; air = maxOf(air, abs(p[1] - f.y - w.d.rex.shape.home(13, 1) * Dinosaurs.BIG)) } else was.remove(i) }
            if (w.d.rex.here) { sunk = maxOf(sunk, w.d.legs.sunk); if (abs(w.d.legs.sunk - before) > quick) { quick = abs(w.d.legs.sunk - before); where = "%.2f %s v=%.1f a=%.1f %s".format(w.d.time, w.d.doing, w.d.legs.v, w.d.legs.a, w.d.legs.feet.joinToString { g -> "%s %.2f heel %.2f ahead %.2f h %.2f".format(g.down, g.since, g.heel, (g.x - w.d.legs.x) * kotlin.math.sin(w.d.legs.turn) + (g.z - w.d.legs.z) * kotlin.math.cos(w.d.legs.turn), g.y - w.d.legs.y) }) }; before = w.d.legs.sunk; n++; if (w.d.legs.feet.none { it.down }) both++ } }
        assertTrue("slides ${most} m: $worst", most < .02); assertTrue("off the ground $air", air < .03); assertTrue("sinks $sunk, at once $quick $where", sunk < .55 && quick < .08); assertTrue("a jump in a stance: $skin", skin < .02); assertTrue(downs > 3000); assertTrue("never both feet in the air for long: $both of $n", both < n * .02)
    } }
    /** The small ones run on their legs, not on their bellies, and their feet stay where they come down. */
    @Test fun theSmallOnesRunOnTheirLegs() { val low = ArrayList<Double>(); var slid = 0.0; for (seed in 1..4) {
        val w = World(seed); val was = HashMap<Int, Pair<Double, Double>>(); val p = DoubleArray(3)
        w.go(120.0) { w.d.raptors.forEachIndexed { i, r -> val q = w.d.quick[i]; if (r.here) low.add(minOf(stage.height(q.x, q.z), q.feet.minOf { it.y }) - q.y + q.sunk); q.feet.forEachIndexed { j, f ->
            q.find(13 + 7 * j, r.shape.home(13 + 7 * j, 0), r.shape.home(13 + 7 * j, 1), r.shape.home(13 + 7 * j, 2), p); val o = was[i * 2 + j]
            if (r.here && f.down) { if (o != null && f.since in .02.. .9) slid = maxOf(slid, hypot(p[0] - o.first, p[2] - o.second)); was[i * 2 + j] = p[0] to p[2] } else was.remove(i * 2 + j) } } }
    }; low.sort(); val n = low.size; assertTrue("$n", n > 1000); assertTrue("hips ${low[n / 2]} m down, ${low[n * 95 / 100]}, ${low.last()}", low[n / 2] < .12 && low[n * 95 / 100] < .32 && low.last() < .65); assertTrue("slides $slid", slid < .02) }
    @Test fun nobodyAppearsOrVanishesInSight() { for (seed in 1..6) {
        val w = World(seed); val was = HashMap<Int, Boolean>(); val at = HashMap<Int, Triple<Double, Double, Double>>()
        fun seen(a: Dinosaurs.Animal, x: Double, y: Double, z: Double): Double { val high = if (a.kind == Dinosaurs.Kind.RAPTOR) 1.0 else if (a.kind == Dinosaurs.Kind.REX) 6.8 else 11.0; val r = hypot(x, z); return clear(r) * (if (stage.covered(x, y + high, z)) 0.0 else 1.0) }
        w.go(400.0) { w.d.all.forEachIndexed { i, a -> if (was[i] != null && was[i] != a.here) { val (x, y, z) = if (a.here) Triple(a.x, a.y, a.z) else at[i]!!; val s = seen(a, x, y, z); assertTrue("${a.kind} ${if (a.here) "appears" else "vanishes"} at %.1f %.1f in sight: %.2f".format(x, z, s), s < .13) }; was[i] = a.here; at[i] = Triple(a.x, a.y, a.z)
            } }
    } }
    @Test fun oneEncounterFromBeginningToEnd() { for (seed in 1..8) {
        val w = World(seed); val acts = LinkedHashMap<String, Double>(); var last: Triple<Double, Double, Double>? = null; var jaw = 0.0; w.d.call(false); var fast = 0.0; var nearest = 9.0
        w.go(75.0) { val r = w.d.rex; if (r.here && w.d.doing !in acts) acts[w.d.doing] = w.d.time; fast = maxOf(fast, w.d.legs.v); if (r.here) { jaw = maxOf(jaw, w.d.legs.jaw.x); nearest = minOf(nearest, long(w.d.mouth[0], w.d.mouth[1], w.d.mouth[2])); last?.let { (x, y, z) -> assertTrue("a jump of ${hypot(r.x - x, r.z - z)}, ${r.y - y} up, at ${w.d.doing} ${w.d.time}, ${r.x} ${r.z}, slope ${stage.height(r.x, r.z) - stage.height(x, z)}, v ${w.d.legs.v}", hypot(r.x - x, r.z - z) < .18 && abs(r.y - y - (stage.height(r.x, r.z) - stage.height(x, z))) < .05) }; last = Triple(r.x, r.y, r.z) } else last = null }
        assertEquals("$seed", listOf("COMES", "SEARCHES", "CHARGES", "LOOKS", "STILL", "ROARS", "HEARS", "BACKS", "LEAVES"), acts.keys.toList()); assertTrue("$acts", acts["SEARCHES"]!! in 11.0..16.5 && acts["CHARGES"]!! in 16.0..21.5 && acts["LOOKS"]!! in 19.5..26.0); assertTrue("fast $fast", fast > 7); assertTrue(jaw > .6); assertTrue("its mouth stays out of your head: $nearest", nearest in .9..2.6); assertEquals(1, w.heard.count { it.n == Dinosaurs.Noise.ROAR }); assertTrue(w.shaken > .8)
        println("seed $seed fast %.1f nearest %.2f $acts".format(fast, nearest))
    } }
    @Test fun thePathIsFree() { for (t in stage.trees) for (p in listOf(stage.come, stage.go)) if (hypot(t.x, t.z) > 9) assertTrue("${t.x} ${t.z}", p.near(t.x, t.z) - t.r > 2.0) }
    /** Its head and neck never go through a tree. */
    @Test fun itsHeadIsFree() {
        val w = World(2); w.d.call(false); val m = w.d.mouth; val c = w.d.chest; var least = 9.0; var where = ""
        w.go(62.0) { if (w.d.rex.here) for (k in listOf(-.1, .15, .5)) { val x = m[0] + (c[0] - m[0]) * k; val z = m[2] + (c[2] - m[2]) * k; for (t in stage.trees) { val d = hypot(x - t.x, z - t.z) - t.r; if (d < least) { least = d; where = "${w.d.doing} at ${w.d.time}: ${t.x} ${t.z}" } } } }
        assertTrue("$least $where", least > .9)
    }
    /** Its steps: quicker and louder as it runs at you, softer and softer as it goes. Each comes from where the foot is. */
    @Test fun itsStepsComeAndDieAway() {
        val w = World(4); w.d.call(false); w.go(75.0); val steps = setOf(Dinosaurs.Noise.STEP, Dinosaurs.Noise.STEP2, Dinosaurs.Noise.STEP3, Dinosaurs.Noise.STEP_FAR); fun of(a: String) = w.heard.filter { it.doing == a && it.n in steps }.groupBy { it.at }.map { (t, l) -> t to l.sumOf { it.loud * minOf(1.0, 14 / hypot(it.x, it.z)) } }
        val run = of("CHARGES"); assertTrue("${run.size}", run.size in 5..12); assertTrue("$run", run.maxOf { it.second } > run.first().second * 1.8); val go = of("LEAVES"); assertTrue("${go.size}", go.size > 14); assertTrue("$go", go.last().second < go.first().second * .12)
        assertTrue(w.d.prints.isNotEmpty())
    }
    @Test fun turningAwayMakesItCome() {
        fun waits(startled: Boolean): Double { val w = World(3); w.d.call(false); while (w.d.doing != "SEARCHES") w.go(.1); val t = w.d.time; while (w.d.doing == "SEARCHES") w.go(.05, if (startled) { x -> (x - t) * 3 } else { _ -> 0.0 }); return w.d.time - t }
        assertTrue(waits(true) < 3.2); assertTrue(waits(false) > 4.5)
    }
    @Test fun neverTheSameTwice() {
        val a = World(1); val b = World(2); a.go(300.0); b.go(300.0); assertTrue(a.heard.map { it.n } != b.heard.map { it.n })
        val all = (a.heard + b.heard).map { it.n }.toSet(); for (n in Dinosaurs.Noise.entries) if (n != Dinosaurs.Noise.THUNDER && n != Dinosaurs.Noise.BITE && n != Dinosaurs.Noise.SNIFF) assertTrue("$n", n in all); assertFalse(a.heard.any { !it.x.isFinite() })
    }
    @Test fun lightningIsShort() { val w = World(5); var lit = 0; var n = 0; w.go(200.0) { n++; if (w.d.flash > .15) lit++; assertTrue(w.d.flash in 0.0..1.0) }; assertTrue("${lit.toDouble() / n}", lit.toDouble() / n in .001..0.05) }
}
