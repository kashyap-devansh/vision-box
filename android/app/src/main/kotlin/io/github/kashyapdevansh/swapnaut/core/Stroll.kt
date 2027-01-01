package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sqrt

/* Where you are in the room, in metres from where you began, for windows that stay where they are while you walk. It comes from
   the camera (ARCore), some 30 times a second, each for the moment a picture was taken. Which way you look still comes from our
   own sensors: quicker. ARCore's world is turned against ours, by an angle found at the beginning; what it changes by later is
   our own direction sliding, and that's put right slowly, or quicker while you turn or walk: then nobody sees it. The place is that of your neck: turning the head is no walking.
   All on the drawing thread. Times in ns. */
class Stroll(private val reach: Double) {
    /** Where you are. Stays as it was while nothing is known. */
    val you = DoubleArray(3)
    /** It's known at the moment. */
    var sure = false; private set
    /** Something else is all round you (cinema, a place): walking moves nothing there. */
    var hold = false
    /** For the numbers: so often it was lost, and how far our direction was off at the last look (radians). */
    var losses = 0; private set
    var off = 0.0; private set
    /** So fast our own direction slides (radians a second, to the right), as learned from the looks: worn on a head the motion sensor slid by half a
     *  degree a second (1 January 2027), more than can be put right unseen once it's wrong. Taken away all the time it never gets wrong. */
    var creep = 0.0; private set
    /** A moment without knowing anything: what's learned goes on. Gives back how far to turn. */
    fun blind(t: Long): Double { val dt = since(t); lost(); return creep * dt }
    private var nudgedAt = 0L
    private fun since(t: Long): Double { val dt = if (nudgedAt == 0L) 0.0 else ((t - nudgedAt) / 1e9).coerceIn(0.0, .2); nudgedAt = t; return dt }
    /** How far the two disagree about up (radians): must be next to nothing. */
    var lean = 0.0; private set

    /** Another one: points from before mean nothing any more. */
    var era = 0; private set
    /** Makes a pin at a point of the tracking's world (see Stay). */
    var pins: ((DoubleArray) -> Pin?)? = null
    /** From the tracking's world into ours, and back. */
    fun here(p: DoubleArray) { Quat.axis(0.0, 1.0, 0.0, -turned, d); Quat.rotate(d, p[0], p[1], p[2], p); for (i in 0..2) p[i] -= zero[i] }
    fun there(p: DoubleArray) { Quat.axis(0.0, 1.0, 0.0, turned, d); Quat.rotate(d, p[0] + zero[0], p[1] + zero[1], p[2] + zero[2], p) }

    private val before = Quat.identity(); private var odd = 0
    private var turned = 0.0; private var known = false
    private val d = Quat.identity(); private val v = DoubleArray(3); private val back = Quat.identity()
    private val old = DoubleArray(3); private val new = DoubleArray(3); private var oldAt = 0L; private var newAt = 0L; private var looks = 0
    /** From where it says you are to where we still show you: shrinks to nothing, so nothing ever jumps. */
    private val slack = DoubleArray(3)
    /** So far you were put right by now, without having gone anywhere (m, all added up). */
    val fixed = DoubleArray(3)
    /** What we show is where you are. Otherwise you'll be put right soon. */
    val settled get() = sure && !hold && abs(slack[0]) < .003 && abs(slack[1]) < .003 && abs(slack[2]) < .003
    private var time = 0L

    /** A look: at time t the camera was at (x, y, z), the phone turned by q (both ARCore's); ours: how it was turned by our own sensors;
     *  eyes: the same as you look through it. Gives back how far to turn our own direction round (radians, to the left). */
    fun look(t: Long, x: Double, y: Double, z: Double, q: DoubleArray, ours: DoubleArray, eyes: DoubleArray): Double {
        if (t <= newAt && looks > 0) return 0.0
        val dt = since(t)
        back[0] = -ours[0]; back[1] = -ours[1]; back[2] = -ours[2]; back[3] = ours[3]; Quat.mul(q, back, d)
        lean = 2 * atan2(sqrt(d[0] * d[0] + d[2] * d[2]), sqrt(d[1] * d[1] + d[3] * d[3])); val a = 2 * atan2(d[1], d[3]); var nudge = 0.0
        if (!known) { turned = a; known = true; off = 0.0 } else {
            off = Leash.turn(a - turned)
            // (once may be a slip, and isn't believed; for a second: it has begun another world, and you're still where you were)
            if (abs(off) > ANEW) { if (++odd < SURELY) { lost(); newAt = t; return creep * dt } else { odd = 0; turned = a; off = 0.0; begun = false; era++ } }
            else { odd = 0; val most = MOST + TURNING * Quat.angle(before, ours) + WALKING * pace; creep = (creep + off.coerceIn(-SMALL, SMALL) * LEARNS * dt).coerceIn(-FAST, FAST); nudge = creep * dt + (off * GAIN).coerceIn(-most, most) }
        }
        ours.copyInto(before)
        Quat.axis(0.0, 1.0, 0.0, -turned, d); Quat.rotate(d, x, y, z, v)
        Quat.rotate(eyes, 0.0, UP, -reach, d3); for (i in 0..2) v[i] -= d3[i]
        // (the very first look: you are where you are)
        if (!begun) { begun = true; for (i in 0..2) zero[i] = v[i] - you[i]; looks = 0 }
        for (i in 0..2) v[i] -= zero[i]
        // Standing still nobody stands quite still, and it isn't measured to the millimetre: small steps count less
        var far = 0.0; for (i in 0..2) far += (v[i] - new[i]) * (v[i] - new[i]); far = sqrt(far)
        val jump = looks == 0 || !sure || far > JUMP + FASTEST * (t - newAt) / 1e9
        if (jump) { for (i in 0..2) { slack[i] = you[i] - v[i]; new[i] = v[i]; old[i] = v[i] }; oldAt = t; looks = 1; pace = 0.0 }
        else { pace = far; val k = (far / CALM).coerceIn(.12, 1.0); for (i in 0..2) { old[i] = new[i]; new[i] += (v[i] - new[i]) * k }; oldAt = newAt; looks++ }
        newAt = t; sure = true; return nudge
    }
    private val d3 = DoubleArray(3); private val zero = DoubleArray(3); private var begun = false; private var pace = 0.0

    /** The camera sees nothing it knows (dark, a bare wall, too fast). */
    fun lost() { if (sure) { sure = false; losses++ } }
    /** It starts again, perhaps with another world. */
    fun anew() { lost(); known = false; looks = 0; begun = false; odd = 0; era++ }

    /** Every frame. picture: when the picture of the room that's shown was taken: windows then stand still against that. now: ms. */
    fun frame(picture: Long, now: Long) {
        val dt = if (time == 0L) 0L else (now - time).coerceIn(0, 100); time = now
        if (!sure || looks == 0) return
        // Between the last two looks, or a little beyond the newest
        val k = if (newAt == oldAt) 0.0 else ((minOf(picture, newAt + AHEAD) - newAt).toDouble() / (newAt - oldAt)).coerceIn(-1.0, 2.0)
        for (i in 0..2) v[i] = new[i] + (new[i] - old[i]) * k
        if (hold) { for (i in 0..2) slack[i] = you[i] - v[i]; return }
        val s = exp(-dt / SOFT); for (i in 0..2) { val was = slack[i]; slack[i] *= s; if (abs(slack[i]) < 1e-5) slack[i] = 0.0; fixed[i] += slack[i] - was; you[i] = v[i] + slack[i] }
    }

    companion object {
        /** From the neck up to the eyes. */
        const val UP = 0.075
        private const val GAIN = .03; private const val MOST = .2 * PI / 180 / 30      // a fifth of a degree a second: nobody sees it
        private const val TURNING = .05; private const val WALKING = .02               // a twentieth of your own turn, about a degree for each metre you go
        private const val LEARNS = .12; private const val SMALL = .6 * PI / 180; private const val FAST = 1.5 * PI / 180
        private const val SURELY = 30
        private const val ANEW = 20 * PI / 180                                         // further off: it's ARCore that turned
        private const val JUMP = .02; private const val FASTEST = 2.5; private const val CALM = .012; private const val AHEAD = 50_000_000L; private const val SOFT = 220.0
    }
}
