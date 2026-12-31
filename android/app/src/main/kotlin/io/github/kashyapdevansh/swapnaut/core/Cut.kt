package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.abs

/** How a video's picture is to be seen: on a screen, half or all round you; and whether each eye has a part of its own: side by
 *  side (the left eye's at the left), or one over the other (the left eye's on top). */
data class Cut(val shape: Shape = Shape.FLAT, val eyes: Eyes = Eyes.ONE) {
    enum class Shape { FLAT, HALF, ROUND }
    enum class Eyes { ONE, SIDE, OVER }
    val plain get() = shape == Shape.FLAT && eyes == Eyes.ONE
    val around get() = shape != Shape.FLAT
    fun nextShape() = copy(shape = Shape.entries[(shape.ordinal + 1) % 3]); fun nextEyes() = copy(eyes = Eyes.entries[(eyes.ordinal + 1) % 3])

    /** Which part of the picture an eye sees: left, bottom, width, height (0 to 1, y up). */
    fun part(right: Boolean, out: FloatArray) {
        val k = if (right) 1 else 0
        out[0] = if (eyes == Eyes.SIDE) k * .5f else 0f; out[1] = if (eyes == Eyes.OVER) (1 - k) * .5f else 0f; out[2] = if (eyes == Eyes.SIDE) .5f else 1f; out[3] = if (eyes == Eyes.OVER) .5f else 1f
    }
    /** How wide one eye's picture is meant to be, for its height. (Most 3D films are squeezed to fit two into an ordinary video) */
    fun wide(w: Int, h: Int): Double { if (w <= 0 || h <= 0) return 16.0 / 9; val a = w.toDouble() / h
        return when (eyes) { Eyes.ONE -> a; Eyes.SIDE -> (a / 2).let { if (it < 1.25) it * 2 else it }; Eyes.OVER -> (a * 2).let { if (it > 2.9) it / 2 else it } } }
    override fun toString() = "$shape $eyes"

    companion object {
        private val ROUNDS = setOf("360", "vr360", "360vr", "equirectangular"); private val HALVES = setOf("180", "vr180", "180vr", "180x180")
        private val SIDES = setOf("sbs", "hsbs", "fsbs", "halfsbs", "fullsbs", "lr", "3dh", "sidebyside"); private val OVERS = setOf("tb", "ou", "hou", "tab", "htab", "halfou", "topbottom", "overunder", "3dv")
        /** From what the file says itself (round: all or half round; eyes), else its name, else its size. */
        fun guess(name: String, w: Int, h: Int, round: Boolean = false, eyes: Eyes? = null): Cut {
            val words = name.lowercase().split(Regex("[^a-z0-9]+")).toSet(); val a = if (h > 0) w.toDouble() / h else 0.0; fun near(x: Double) = abs(a / x - 1) < .03
            val twice = eyes ?: if (words.any { it in SIDES }) Eyes.SIDE else if (words.any { it in OVERS }) Eyes.OVER else null
            val shape = if (words.any { it in HALVES }) Shape.HALF else if (words.any { it in ROUNDS } && h != 360) Shape.ROUND else if (round) if (twice == Eyes.SIDE) Shape.HALF else Shape.ROUND else if (near(1.0) && w >= 2800) Shape.ROUND else Shape.FLAT
            return Cut(shape, twice ?: when { shape == Shape.HALF && near(2.0) -> Eyes.SIDE; shape == Shape.ROUND && near(1.0) -> Eyes.OVER; shape == Shape.FLAT && "3d" in words && a > 3.2 -> Eyes.SIDE; else -> Eyes.ONE })
        }
        fun of(s: String?): Cut? { val p = (s ?: return null).split(' '); return Cut(Shape.entries.find { it.name == p[0] } ?: return null, Eyes.entries.find { it.name == p.getOrNull(1) } ?: return null) }
    }
}

/** The video that has a picture for each eye, or is all round you: in which window it plays, and where its middle is. */
class Reel(val id: Int, var cut: Cut) {
    /** One eye's picture, wide for its height. */
    var wide = 16.0 / 9
    /** How far it has come up round you; its middle. */
    val show = Spring(0.0, 0.5); val turn = Quat.identity(); var placed = false
    /** Are the player's buttons to be seen? */
    var controls = true
    /** On its way out. */
    var over = false
    private val q = Quat.identity()
    fun put(yaw: Double, pitch: Double) { Quat.axis(0.0, 1.0, 0.0, yaw, turn); Quat.axis(1.0, 0.0, 0.0, pitch, q); Quat.mul(turn, q, turn); placed = true }
    fun step(dt: Long) { show.to = if (cut.around && !over) 1.0 else 0.0; show.step(dt) }
}
