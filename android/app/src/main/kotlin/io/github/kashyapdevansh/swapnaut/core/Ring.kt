package io.github.kashyapdevansh.swapnaut.core

/* Where the windows stand (chosen by the user, 29 December 2026): in their full size around you, side by side. low: 0 is before
   you, 1 and 3 to the right, 2 and 4 to the left. When all five are taken the next ones make a second row above, in the middle
   of it all: high, in the order they came. */
class Ring<T : Any> {
    private val spots = MutableList<T?>(SPOTS) { null }
    val low: List<T?> get() = spots
    val high = ArrayList<T>()
    val middle get() = spots[0]

    /** To the first free place around you; if there's none, above. */
    fun add(w: T) { val i = spots.indexOf(null); if (i >= 0) spots[i] = w else high.add(w) }
    /** Before you; what was there goes aside. */
    fun open(w: T) { val was = middle; spots[0] = w; if (was != null) add(was) }
    fun swap(a: T, b: T) {
        val i = spots.indexOf(a); val j = spots.indexOf(b); val k = high.indexOf(a); val l = high.indexOf(b)
        if (a === b || i < 0 && k < 0 || j < 0 && l < 0) return
        if (i >= 0) spots[i] = b else high[k] = b
        if (j >= 0) spots[j] = a else high[l] = a
    }
    /** Gone; the others move up. next: which one comes before you, if it was the one there. */
    fun remove(w: T, next: T?) {
        val was = middle; high.remove(w); val i = spots.indexOf(w); if (i >= 0) spots[i] = null
        if (was === w && next != null) { high.remove(next); val j = spots.indexOf(next); if (j >= 0) spots[j] = null; spots[0] = next }
        for (k in 1 until SPOTS) if (spots[k] == null) {
            // from above, else the outer one of the same side, else the outermost
            if (high.isNotEmpty()) { spots[k] = high.removeAt(high.size - 1); continue }
            val from = if (spots.getOrNull(k + 2) != null) k + 2 else (SPOTS - 1 downTo k + 1).firstOrNull { spots[it] != null } ?: break
            spots[k] = spots[from]; spots[from] = null
        }
    }
    /** The upper row from right to left: new ones come at its ends. */
    fun row(): List<T> = high.filterIndexed { i, _ -> i % 2 == 0 }.asReversed() + high.filterIndexed { i, _ -> i % 2 == 1 }
    /** All of them, so that add() one after the other gives the same again. */
    fun all(): List<T> = spots.filterNotNull() + high

    companion object { const val SPOTS = 5 }
}
