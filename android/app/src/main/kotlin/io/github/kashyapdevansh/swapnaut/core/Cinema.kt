package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.exp

/* The cinema (chosen by the user, 30 December 2026: the black hall first): a hall around you, and the window you use as its
   screen. The opening ("the wave", chosen by the user from three): your window goes out like an old television, blades of light
   race past you to the screen, faster each time; a moment of nothing; then the film bursts open and its light rolls back over you.
   Times in ms. The hall's own measures, in metres, are those it was drawn with (docs: cinema/bake2.cpp). */
class Cinema {
    /** The window that's the screen. Null: no cinema. */
    var film: WebWindow? = null; private set
    val on get() = film != null
    /** On the way out. */
    var leaving = false; private set
    private var began = 0L; private var time = 0L; private var quick = false; private var left = 0L; private var from = 0.0
    private val t get() = time - began

    fun start(w: WebWindow, now: Long, opening: Boolean) { film = w; leaving = false; began = now; time = now; quick = !opening }
    fun leave() { if (on && !leaving) { from = dark; leaving = true; left = time } }

    /** Every frame. yaw: where you look. True: over now, the window goes back to its place. */
    fun frame(now: Long, yaw: Double): Boolean {
        val w = film ?: return false; time = now
        if (leaving && now - left >= OUT) { w.stand(); film = null; leaving = false; return true }
        if (!leaving && !w.seated && t >= SEAT) w.sit(FAR, WIDE, yaw, 0.0)
        return false
    }

    /** How much of the room has gone: 1: only the hall is there. */
    val dark get() = if (!on) 0.0 else if (leaving) from * (1 - soft(0, OUT, time - left)) else soft(0, SEAT, t)
    /** The hall's own lamps: hardly any beside a film. */
    val lamps get() = GLOW * (if (quick) 1.0 else soft(BURST + 600, BURST + 2600, t))
    /** One of the waves: how far ahead of you it is (metres), and how strong; 0: it isn't there. */
    fun front(i: Int) = -6 + 24 * ((t - STARTS[i]).toDouble() / LONG[i])
    fun strength(i: Int): Double {
        if (quick || leaving || t >= CUT) return 0.0
        val x = (t - STARTS[i]).toDouble() / LONG[i]; return if (x < 0 || x > 1.3) 0.0 else (0.8 + 0.2 * i) * (1 - soft(1000, 1300, (x * 1000).toLong()))
    }
    /** How much of the film is open, across and in height. */
    val wide get() = if (quick) 1.0 else if (t < BURST) 0.0 else 0.02 + 0.98 * out(BURST, 520, t)
    val open get() = if (quick) 1.0 else if (t < BURST) 0.0 else 0.012 + 0.988 * out(BURST + 60, 900, t)
    /** The burst: so many times brighter the film shines on the hall. */
    val flash get() = if (quick || t < BURST) 1.0 else 1 + 2.0 * exp(-(t - BURST) / 620.0)
    /** So far from the screen its light has come (metres). */
    val reach get() = if (quick) 99.0 else if (t < BURST) 0.0 else (t - BURST) / 1000.0 * 26
    /** The window as it goes out: its height and width. */
    val high get() = if (!on || quick || leaving || film?.seated == true) 1.0 else 1 - 0.988 * soft(0, 420, t)
    val broad get() = if (!on || quick || leaving || film?.seated == true) 1.0 else 1 - soft(380, 680, t)
    /** Before it's the screen it goes, as the room. */
    val shown get() = when { !on -> 1.0; film?.seated != true -> if (quick) 1 - dark else if (t < SEAT - 40) 1.0 else 0.0; quick -> dark * soft(SEAT, SEAT + 500, t); t < BURST -> 0.0; else -> dark }

    companion object {
        /** The screen: so far away, so wide along its curve. */
        const val FAR = 13.0; const val WIDE = 16.0
        const val SEAT = 720L; const val OUT = 600L; const val GLOW = 0.12
        /** The waves: when each begins, how long it takes; then nothing; then the film. (The sound is cut to these.) */
        val STARTS = longArrayOf(800, 1750, 2450, 2950, 3300); val LONG = longArrayOf(1250, 950, 700, 500, 360); const val CUT = 3720L; const val BURST = 4050L
        /** Fast at first, then ever slower. */
        fun out(a: Long, long: Long, t: Long): Double { val x = 1 - ((t - a).toDouble() / long).coerceIn(0.0, 1.0); return 1 - x * x * x * x }
        /** 0 before a, 1 after b, softly between. */
        fun soft(a: Long, b: Long, t: Long): Double { val x = ((t - a).toDouble() / (b - a)).coerceIn(0.0, 1.0); return x * x * (3 - 2 * x) }
    }
}
