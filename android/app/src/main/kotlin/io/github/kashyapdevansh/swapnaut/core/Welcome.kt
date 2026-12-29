package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot

/* The very first minute: out of the dark a wave of light and the name, as when a new machine is switched on; the light gathers,
   screens fly in and make a turning globe in your own room; it bursts open into windows around you. Only then something is
   asked of you, one thing at a time, and each has a way on for someone whose hand isn't seen. Times in ms, places in metres
   from your eyes. */
class Welcome(private val desk: Desk, halfW: Double, far: Double, private val out: Out) {
    enum class Step { BOOT, QUIET, GLOBE, OPEN, HAND, GRAB, APPS, FIST, TWO, CROSS, NAME, DONE }
    enum class Say { LOGO, UP, HAND, HAND_HELP, GRAB, PALM, FIST, TWO, TWO_BACK, CROSS, NAME }
    enum class Sound { BOOT, COME, LAND, OPEN, TICK, APPS, NAME }
    interface Out {
        /** The windows with the films: before you, to the right, to the left. */
        fun films()
        fun sound(s: Sound)
        fun buzz(strong: Boolean)
        fun done()
    }

    var step = Step.BOOT; private set
    private var since = 0L; private var time = 0L
    /** The room dark and without its colours, until the lesson is over; and at the end the windows too. */
    val dark = Spring(1.0, 1.9); val veil = Spring(0.0, 1.0)
    /** What's written before you; it changes only while nothing of it is to be seen. */
    val sheet = WebWindow(halfW, far, steep = PI / 2).apply { shown.set(0.0) }
    var words: Say? = null; private set
    /** The name: since when its lights fly together, and since when they fly apart again (0: not). */
    var titleAt = 0L; private set
    var leftAt = 0L; private set
    val title get() = words == Say.LOGO || words == Say.NAME
    private var say: Say? = null
    private val drop = 0.16 * halfW
    val globe = Globe(0.6 * halfW, far); private var openAt = 0L
    /** Seconds since the globe burst; under 0: it has not. */
    private fun burst(now: Long) = if (openAt == 0L) -1.0 else (now - openAt) / 1000.0
    /** How much of a window is to be seen: the first ones are still a part of the globe. */
    fun reveal(id: Int): Double = if (id > 0 || -id > 2 || openAt == 0L) 1.0 else globe.window(-id, burst(time))
    val globeSeen get() = globeAt != 0L && burst(time) < 2.4
    private var globeAt = 0L

    /** The light in the middle of the globe. */
    val star get() = globe.middle
    val glow = Spring(0.0, 0.7); val size = Spring(1.0, 0.35)
    /** When it burst, and where. */
    var burstAt = 0L; private set
    private var yaw = 0.0; private var pitch = 0.0; private var seen = 0L; private var near = 0L; private var shown = false; private var upAt = 0L; private var carried = false; private var from = 0.0

    private fun go(s: Step) { step = s; since = time; near = 0; when (s) {
        Step.GLOBE -> { globeAt = time; say = null; globe.place(yaw, pitch); lookYaw = yaw; lookPitch = pitch; gatherAt = time; dark.to = DULL; out.sound(Sound.COME); glow.to = 1.0; size.set(0.3); size.to = 1.3 }
        Step.OPEN -> { openAt = time; burstAt = time + 450; size.to = 2.4; out.sound(Sound.OPEN); out.films() }
        Step.HAND -> Unit
        Step.GRAB -> { desk.allow = Desk.Allow.GRAB; say = Say.GRAB; carried = false }
        Step.APPS -> { desk.allow = Desk.Allow.PALM; out.sound(Sound.TICK); say = Say.PALM; from = 0.0 }
        // The menu is open: a fist closes it. Its cards step back, or nobody could read what's said
        Step.FIST -> { desk.allow = Desk.Allow.FIST; veil.to = 0.6; say = Say.FIST }
        Step.TWO -> { desk.hideMenu(); veil.to = 0.0; desk.allow = Desk.Allow.TWO; out.sound(Sound.TICK); say = Say.TWO }
        Step.CROSS -> { desk.unhide(); desk.allow = Desk.Allow.CROSS; out.sound(Sound.TICK); say = Say.CROSS }
        Step.NAME -> { desk.hideMenu(); desk.unhide(); desk.allow = Desk.Allow.NOTHING; veil.to = 0.62; out.sound(Sound.NAME); say = null }
        Step.DONE -> { veil.to = 0.0; dark.to = 0.0; say = null; out.done() }
        Step.QUIET -> say = null
        Step.BOOT -> Unit
    } }
    /** Since when the light gathers into the star (0: not yet), and since when there is any. */
    var gatherAt = 0L; private set
    var bootAt = 0L; private set
    var lookYaw = 0.0; private set; var lookPitch = 0.0; private set

    /** The box's button or a tap on the screen: on, also without a hand. */
    fun next() { when (step) {
        Step.BOOT -> go(Step.QUIET)
        Step.QUIET -> go(Step.GLOBE)
        Step.GLOBE -> go(Step.OPEN)
        Step.HAND -> go(Step.GRAB)
        Step.GRAB -> go(Step.APPS)
        Step.APPS -> if (desk.menu.open) go(Step.FIST) else desk.showMenu()
        Step.FIST -> go(Step.TWO)
        Step.TWO -> go(Step.CROSS)
        Step.CROSS -> go(Step.NAME)
        Step.NAME -> go(Step.DONE)
        Step.OPEN, Step.DONE -> Unit
    } }

    /** Is there anything left to draw? */
    val over get() = step == Step.DONE && desk.allow == Desk.Allow.ALL && dark.x < 0.01 && veil.x < 0.01 && sheet.shown.x < 0.01

    /** Every frame, after the desk's. head: how the screen is turned. */
    fun frame(now: Long, head: DoubleArray) {
        val dt = if (time == 0L) 16 else (now - time).coerceIn(0, 100)
        if (time == 0L) { since = now; desk.allow = Desk.Allow.NOTHING; bootAt = now; out.sound(Sound.BOOT) }
        time = now
        val gy = Quat.yaw(head); val gp = Quat.pitch(head)
        // What's before you comes along when you turn, but not with every small movement
        if (words == null || off(gy, gp) > FOLLOW) { val first = words == null; yaw = gy; pitch = gp; if (first) sheet.put(yaw, pitch - low()) else sheet.glide(yaw, pitch - low()) }
        if (gatherAt == 0L) { lookYaw = yaw; lookPitch = pitch }
        val h = desk.hand; val age = now - since; if (h.visible) { if (seen == 0L) seen = now } else seen = 0
        when (step) {
            Step.BOOT -> { say = if (age > NAME_IN && age < NAME_OUT) Say.LOGO else null; if (age > BOOT_MS) go(Step.QUIET) }
            Step.QUIET -> {
                // The phone still lies flat: windows open upright, so nobody would see them
                if (abs(gp) < FLAT || age > 12_000) { if (sheet.shown.x < 0.03 || say == null && age > 700) go(Step.GLOBE) else say = null } else if (age > 900) say = Say.UP
            }
            Step.GLOBE -> if (age > Globe.OPEN * 1000) go(Step.OPEN)
            Step.OPEN -> {
                if (age > 450 && !shown) { shown = true; glow.to = 0.0; out.buzz(true) }
                // (time to look around: nothing is asked)
                if (age > 5600) go(Step.HAND)
            }
            Step.HAND -> {
                say = if (age > 8000) Say.HAND_HELP else Say.HAND
                if (age > 900 && seen != 0L && now - seen > 300) { out.sound(Sound.LAND); out.buzz(false); go(Step.GRAB) } else if (age > 25_000) go(Step.GRAB)
            }
            Step.GRAB -> {
                if (desk.carrying) { carried = true; say = null; near = now }
                if (carried && !desk.carrying && now - near > 900 || !carried && age > 16_000) go(Step.APPS)
            }
            Step.APPS -> if (desk.menu.open) { if (from == 0.0) { from = now.toDouble(); out.sound(Sound.APPS); say = null } else if (now - from > 3200) go(Step.FIST) }
                else if (from != 0.0) go(Step.TWO) else if (age > 14_000) desk.showMenu()
            Step.FIST -> if (!desk.menu.open || age > 14_000) go(Step.TWO)
            Step.TWO -> { if (desk.hidden) say = Say.TWO_BACK; if (say == Say.TWO_BACK && !desk.hidden || desk.front == null || age > 22_000) go(Step.CROSS) }
            Step.CROSS -> if (desk.front == null && age > 300 || age > 14_000) go(Step.NAME)
            Step.NAME -> if (age > 8400) go(Step.DONE) else if (age > 750) say = Say.NAME
            // (the name goes first, then the apps come)
            Step.DONE -> if (desk.allow == Desk.Allow.NOTHING && age > 1100) { desk.allow = Desk.Allow.ALL; desk.showMenu() }
        }
        if (globeSeen) globe.frame((now - globeAt) / 1000.0, burst(now)) { c -> desk.windows.firstOrNull { it.id == -c } }
        if (words != say) { sheet.shown.to = 0.0; if (sheet.shown.x < 0.03) { words = say; sheet.put(yaw, pitch - low()); if (title) { titleAt = now; leftAt = 0 } }; if (title && words != say && leftAt == 0L) leftAt = now }
        if (words == say && words != null) sheet.shown.to = 1.0
        dark.step(dt); veil.step(dt); glow.step(dt); size.step(dt); sheet.step(dt)
    }

    private fun off(y: Double, p: Double) = hypot(HandPointer.around((y - yaw) * HandPointer.POINTS, 0.0) / HandPointer.POINTS, p - pitch)
    private fun low() = if ((words ?: say) == Say.LOGO) -0.01 else drop
    companion object { const val FOLLOW = 0.3; const val FLAT = 0.9; /** When the big chord sounds, in seconds: the letters begin with it, LETTERS after their lights. */ const val HIT = 4.4; const val LETTERS = 1.4; const val NAME_IN = 3000L; const val NAME_OUT = 9600L; const val BOOT_MS = 10_600L; const val DULL = 0.8 }
}
