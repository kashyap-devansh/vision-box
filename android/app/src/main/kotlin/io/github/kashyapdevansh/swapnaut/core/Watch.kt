package io.github.kashyapdevansh.swapnaut.core

/** Is what you see of your room really now? Told of every picture of the camera, asked with every frame. Times in ms, by a clock that only goes forwards. */
class Watch {
    private var began = -1L; private var last = -1L; private var each = 33.0; private var good = 0
    /** The picture stands still: since when. 0: it doesn't. */
    var since = 0L; private set
    val stale get() = since != 0L
    /** The camera begins (again): it gets a while for its first picture. */
    fun anew(now: Long) { began = now; last = -1; good = 0; since = 0 }
    fun came(now: Long) {
        val gap = now - last
        if (last >= 0 && gap <= limit) { if (gap > 0) each += (gap - each) * 0.05; good++ } else good = 1
        last = now; if (stale && good >= ENOUGH) since = 0
    }
    fun frame(now: Long): Boolean { if (!stale && began >= 0 && (if (last < 0) now - began > FIRST else now - last > limit)) { since = now; good = 0 }; return stale }
    private val limit get() = maxOf(LEAST, (each * 5).toLong())
    // (five pictures missing; in the dark a camera takes its time. Good again: several in a row, or it would flicker)
    private companion object { const val LEAST = 250L; const val FIRST = 5000L; const val ENOUGH = 5 }
}

/** A key held down long enough leaves the room: a way out that needs neither hands nor eyes. A short press is what it always was. */
class Hold {
    // (pressed on one thread, drawn on another)
    @Volatile private var key = 0; @Volatile private var at = 0L
    val free get() = key == 0
    /** True: this is the key that counts (a second one meanwhile doesn't). */
    fun down(k: Int, now: Long): Boolean { if (key != 0) return false; key = k; at = now; return true }
    /** The key that was pressed shortly, if it was. */
    fun up(k: Int, now: Long): Int? { if (k != key) return null; key = 0; return k.takeIf { now - at < SHORT } }
    fun cancel() { key = 0 }
    /** How far it is, 0 to 1; null: nothing to show. */
    fun far(now: Long): Double? = if (key == 0 || now - at < SHORT) null else ((now - at - SHORT).toDouble() / (LONG - SHORT)).coerceIn(0.0, 1.0)
    companion object { const val SHORT = 450L; const val LONG = 1600L }
}
