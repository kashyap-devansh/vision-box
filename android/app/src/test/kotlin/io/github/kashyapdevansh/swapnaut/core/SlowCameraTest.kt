package io.github.kashyapdevansh.swapnaut.core
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertTrue
import org.junit.Test

/** The user's recorded pinches, seen by a slower camera: what gets lost, what comes late? */
class SlowCameraTest {
    private class L(val t: Long, val mm: Int, val f: Double)
    private fun looks(file: String): List<L> { var t = 1000L; val out = ArrayList<L>()
        for (row in javaClass.getResource("/$file.txt")!!.readText().trim().lines()) for (x in row.split(' ').drop(1)) { if (x == "[" || x == "]" || x.isEmpty()) continue
            val mm = x.substringBefore('/').toInt(); out.add(L(t, mm, x.substringAfter('/', "").toIntOrNull()?.div(100.0) ?: (mm * 0.0135))); t += 33 }
        return out }
    private fun run(l: List<L>): List<LongArray> { val g = PinchGate(); val out = ArrayList<LongArray>(); var since = 0L
        for (x in l) { val w = Fake.shape("pinch"); for (k in 0..2) w[12 + k] = w[24 + k]; w[14] += x.mm / 1000.0
            val p = Fake.look(0, "pinch").points!!; p[8] = p[16] + x.f * hypot(p[0] - p[18], p[1] - p[19]); p[9] = p[17]
            g.sliding = g.on && x.t - since > 330
            when (g.step(p, w, x.t)) { PinchGate.Turn.DOWN -> { since = x.t; out.add(longArrayOf(x.t, x.t)) }; PinchGate.Turn.UP -> out.last()[1] = x.t; null -> if (g.on) out.last()[1] = x.t } }
        return out }
    @Test fun pinches() { for ((name, n, d) in listOf(Triple("30/s", 1, 1), Triple("20/s", 3, 2), Triple("15/s", 2, 1), Triple("10/s", 3, 1))) {
        var all = 0; var missed = 0; var extra = 0; val down = ArrayList<Long>(); val up = ArrayList<Long>()
        for (file in listOf("pinches", "pinches2", "pinches3")) { val l = looks(file); val ref = run(l)
            for (phase in 0 until n) { val got = run(l.filterIndexed { i, _ -> if (d == 1) i % n == phase else i % 3 != phase }).toMutableList(); all += ref.size
                // one to one: the pinch that begins nearest
                for (r in ref) { val m = got.minByOrNull { abs(it[0] - r[0]) }?.takeIf { abs(it[0] - r[0]) <= 200 }; if (m == null) missed++ else { got.remove(m); down.add(m[0] - r[0]); up.add(m[1] - r[1]) } }
                extra += got.size } }
        down.sort(); up.sort()
        println("$name: $all pinches, missed $missed, extra $extra; down later avg ${down.average().toInt()} p90 ${down[down.size * 9 / 10]} ms; up avg ${up.average().toInt()} p90 ${up[up.size * 9 / 10]} ms")
        if (n == 2) { assertTrue("15 a second: $missed of $all missed", missed <= 78); assertTrue("$extra not meant", extra <= 16) } } }

    /** A hand that rests, sweeps, stops: how far behind is the cursor, and how large are its steps at 60 pictures a second? */
    @Test fun cursor() { for (every in listOf(33, 50, 67, 100)) { val f = TipFilter(1.2, 0.05, lead = 50.0); val rnd = java.util.Random(4)
        fun x(t: Double): Double { val s = (t / 1000) % 3.0; return if (s < 1) 0.0 else if (s < 2) 300 * (s - 1) * (s - 1) * (3 - 2 * (s - 1)) else 300.0 - 300 * (s - 2).let { it * it * (3 - 2 * it) } }
        val age = 105.0; var next = 0.0; var last = Double.NaN; var lastStep = 0.0; var jerk = 0.0; var rest = 0.0; var err = 0.0; var n = 0; var m = 0
        var t = 0.0; while (t < 30000) { if (t >= next) { val taken = t - age; f.push(x(maxOf(0.0, taken)) + rnd.nextGaussian() * 1.5, 0.0, taken, t); next += every }
            f.at(t, 60.0); val o = f.outX; val s = (t / 1000) % 3.0
            if (!last.isNaN() && t > 500) { val st = o - last; if (s > 1.15) { jerk += (st - lastStep) * (st - lastStep); err += (o - x(t)) * (o - x(t)); n++ } else if (s > .5 && s < 1) { rest += st * st; m++ }; lastStep = st }
            last = o; t += 1000.0 / 60 }
        println("cursor, a look every $every ms: unevenness %.2f, behind %.1f, trembling at rest %.2f points".format(kotlin.math.sqrt(jerk / n), kotlin.math.sqrt(err / n), kotlin.math.sqrt(rest / m)))
        if (every == 67) assertTrue("it jumps", kotlin.math.sqrt(jerk / n) < 3.2) } }
}
