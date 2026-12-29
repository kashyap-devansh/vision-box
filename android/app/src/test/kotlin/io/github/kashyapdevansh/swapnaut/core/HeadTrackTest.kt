package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeadTrackTest {
    private val deg = PI / 180
    private val ms = 1_000_000L
    private fun yaw(a: Double) = Quat.identity().also { Quat.axis(0.0, 1.0, 0.0, a, it) }

    /** Looking left and right, 40° each way, up to 100°/s: 200 readings a second. */
    private fun swing(t: Long) = 40 * deg * sin(2.5 * t / 1e9)
    private fun swinging(until: Long) = HeadTrack().also { h ->
        for (t in 0..until step 5 * ms) { h.add(t, yaw(swing(t))); h.gyro(t, 0.0, 40 * deg * 2.5 * cos(2.5 * t / 1e9), 0.0) }
    }

    @Test fun aPictureIsPutWhereThePhonePointedWhenItWasTaken() {
        val h = swinging(5000 * ms); val q = Quat.identity(); var worst = 0.0
        for (t in 4600 * ms..4990 * ms step 7 * ms) { assertTrue(h.at(t, q)); worst = maxOf(worst, Quat.angle(q, yaw(swing(t)))) }
        assertTrue("${worst / deg}° off", worst < 0.11 * deg)
    }

    @Test fun looksAheadWhileTurning() {
        val h = swinging(5000 * ms); val q = Quat.identity(); val seen = 5025 * ms
        h.predict(seen, q); val with = Quat.angle(q, yaw(swing(seen)))
        h.at(seen, q); val without = Quat.angle(q, yaw(swing(seen)))
        assertTrue("with ${with / deg}°, without ${without / deg}°", with < 0.25 * deg && without > 1.5 * deg)
    }

    @Test fun neverGuessesFarAhead() {
        val h = swinging(5000 * ms); val a = Quat.identity(); val b = Quat.identity()
        h.predict(5030 * ms, a); h.predict(5200 * ms, b); assertEquals(0.0, Quat.angle(a, b), 1e-9)
        h.predict(5300 * ms, a); h.at(5300 * ms, b); assertEquals("sensor gone quiet", 0.0, Quat.angle(a, b), 1e-9)
    }

    @Test fun aStillHeadGivesAStillPicture() {
        val h = HeadTrack(); val r = Random(1); val q = Quat.identity(); val first = Quat.identity()
        for (i in 1..400) {
            h.add(i * 5 * ms, yaw(0.04 * deg * r.nextDouble(-1.0, 1.0))); h.gyro(i * 5 * ms, 0.0, r.nextDouble(-0.01, 0.01), 0.0)
            h.predict(i * 5 * ms + 20 * ms, q)
            if (i == 1) q.copyInto(first) else assertEquals(0.0, Quat.angle(first, q), 1e-9)
        }
    }

    /** real: how the head really turns; creep: what the sensor adds, a second. Gives the error at the end, and the most the picture moved wrongly after `from`. */
    private fun creeping(seconds: Int, creep: (Double) -> Double, from: Double, noise: Double = 0.012, real: (Double) -> Double): Double {
        val d = Drift(); val r = Random(4); val q = Quat.identity(); val p = Quat.identity(); var extra = 0.0; var start = Double.NaN; var worst = 0.0; val dt = 0.005
        Quat.axis(1.0, 0.0, 0.0, -0.5, p)
        for (i in 0..(seconds / dt).toInt()) {
            val s = i * dt; val t = i * 5 * ms; extra += creep(s) * dt; val speed = (real(s + dt) - real(s)) / dt
            d.gyro(t, r.nextDouble(-noise, noise), (speed + creep(s)) * cos(0.5) + r.nextDouble(-noise, noise), (speed + creep(s)) * sin(0.5) + r.nextDouble(-noise, noise))
            Quat.mul(yaw(real(s) + extra), p, q); d.correct(t, q)
            if (s >= from) { val e = Quat.yaw(q) - real(s); if (start.isNaN()) start = e; worst = maxOf(worst, abs(e - start)) }
        }
        return worst / deg
    }

    @Test fun creepIsFoundAndTakenAway() {
        // half a degree a second, on a table: 30° a minute without this
        val e = creeping(70, { 0.5 * deg }, 10.0, 0.003) { 0.0 }; assertTrue("$e° in a minute", e < 1.0)
        // it starts later
        val f = creeping(100, { s -> if (s < 30) 0.0 else 0.8 * deg }, 40.0, 0.003) { 0.0 }; assertTrue("$f°", f < 1.5)
    }

    @Test fun aHandsSlowTurnsAreNeverTakenForCreep() {
        for (speed in listOf(0.2, 0.5, 1.0)) { val e = creeping(30, { 0.0 }, 0.0, 0.03) { s -> speed * deg * s }; assertTrue("$speed: $e°", e < 0.01) }
    }

    @Test fun realTurnsStayReal() {
        val e = creeping(60, { 0.0 }, 0.0) { s -> 40 * deg * sin(maxOf(0.0, s % 14 - 6) * PI / 4) }; assertTrue("$e°", e < 2.5)
        val slow = creeping(20, { 0.0 }, 0.0) { s -> 5 * deg * s }; assertTrue("slowly but really: $slow°", slow < 1.0)
    }

    @Test fun aShortRestTeachesLittle() {
        // turning really but very slowly for two seconds, then looking around for a minute: none of it may be taken for creep
        val e = creeping(62, { 0.0 }, 0.0, 0.03) { s -> if (s < 2) 0.2 * deg * s else 0.4 * deg + 40 * deg * sin((s - 2) * 0.8) }; assertTrue("$e°", e < 2.0)
    }

    @Test fun oldAndDoubleReadingsAreLeftOut() {
        val h = HeadTrack(); val q = Quat.identity()
        assertFalse(h.at(0, q)); assertFalse(h.predict(0, q))
        h.add(10, yaw(1.0)); h.add(10, yaw(2.0)); h.add(5, yaw(2.0))
        assertEquals(1, h.readings); h.at(20, q); assertEquals(0.0, Quat.angle(q, yaw(1.0)), 1e-9)
    }

    @Test fun turnsAddUpAndRotateRight() {
        val r = Random(2); val v = DoubleArray(3); val u = DoubleArray(3); val ab = Quat.identity(); val back = Quat.identity()
        repeat(200) {
            val a = DoubleArray(4) { r.nextDouble(-1.0, 1.0) }.also(Quat::normalize); val b = DoubleArray(4) { r.nextDouble(-1.0, 1.0) }.also(Quat::normalize)
            Quat.mul(a, b, ab); Quat.rotate(ab, 1.0, 2.0, 3.0, v)
            Quat.rotate(b, 1.0, 2.0, 3.0, u); Quat.rotate(a, u[0], u[1], u[2], u)
            for (i in 0..2) assertEquals(v[i], u[i], 1e-9)
            Quat.between(a, ab, back); assertEquals(0.0, Quat.angle(back, b), 1e-7)
        }
    }

    @Test fun facingIsKnownWhenLookingUpOrDownToo() {
        val q = Quat.identity(); val p = Quat.identity()
        for (y in -170..170 step 20) for (pitch in -89..89 step 1) {
            Quat.axis(1.0, 0.0, 0.0, pitch * deg, p); Quat.mul(yaw(y * deg), p, q)
            assertEquals("yaw $y pitch $pitch", y * deg, Quat.yaw(q), 1e-6); assertEquals(pitch * deg, Quat.pitch(q), 1e-6)
        }
    }

    @Test fun eitherClockIsUnderstood() {
        val real = 9_000_000 * ms; val awake = 2_000_000 * ms
        assertEquals(real - 50 * ms, Clock.toReal(real - 50 * ms, real, awake))
        assertEquals(real - 50 * ms, Clock.toReal(awake - 50 * ms, real, awake))
        assertTrue(abs(real - Clock.toReal(123, real, awake)) < 100 * ms)
    }
}
