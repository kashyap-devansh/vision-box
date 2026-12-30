package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.atan2

/* A hall of the cinema. Its measures are those it was drawn with, in metres (docs: cinema/bake5.cpp, cosy.cpp, big.cpp): the screen, so far
   from the usual seat and bent around it, so wide along its curve; so much lower is each row; so many rows in the small hall; its seats
   to the side: how far, and the numbers of the three; half its width, and half the small one's screen; a small one's chair, half. */
class Hall private constructor(val number: Int, val far: Double, val wide: Double, val rise: Double, val rows: Int, side: Double, places: IntArray, width: Double, val small: Double, val chairX: Double, val chairZ: Double,
    /** How high its projector stands (over the usual seat's floor); how many rows ahead the near seats are (always an even number: every second row stands half a seat to the side). */
    val beam: Double, near: Int, /** From one row to the next: more for recliners. */ val pitch: Double = 1.2) {
    /** On the left, in the middle, on the right: near, as usual, at the back. */
    val seats = listOf(near to 1, 0 to 0, -2 to 2).flatMap { (row, v) -> List(3) { k -> Seat(this, row, (k - 1) * side, places[k], if (k == 1) v else v + 3, width) } }

    companion object {
        /** The user's favourite: walnut, light between its boards. And the small, cosy one: grey cloth, red seats, lamps on its walls.
         *  The giant one: tall felt walls, lines of light, blue seats. The biggest: a screen larger than the largest real ones (at 38.8 m the giant hall felt larger: user), arches of timber with light between them, green recliners. */
        val BLACK = Hall(0, 13.0, 16.0, 0.36, 11, 3.76, intArrayOf(3, 7, 11), 9.8, 0.290, 0.0205, 0.0190, 5.2, 4)
        val RED = Hall(1, 14.0, 12.6, 0.27, 12, 3.40, intArrayOf(4, 9, 14), 9.2, 0.250, 0.0160, 0.0172, 4.5, 4)
        val GIANT = Hall(2, 20.0, 24.5, 0.50, 16, 5.46, intArrayOf(8, 15, 22), 14.5, 0.310, 0.0117, 0.0129, 8.6, 6)
        val BIGGEST = Hall(3, 31.0, 52.0, 1.20, 15, 10.20, intArrayOf(18, 28, 38), 29.0, 0.330, 0.0077, 0.0138, 17.0, 4, 1.8)
        val ALL = listOf(BLACK, RED, GIANT, BIGGEST)
    }
}

/* A seat you can sit on. Each has a view of its own, worked out beforehand; those on the left are the ones on the right, mirrored.
   row: counted from the usual one, forward; side: metres to the right of the middle; view: 0 the usual one, 1 near, 2 at the back;
   3 to 5 the same from the side. */
class Seat(hall: Hall, val row: Int, val side: Double, val number: Int, val view: Int, width: Double) {
    /** From the front, as on a ticket. */
    val ticket = hall.rows - 3 - row
    /** From your eyes to the middle of the screen's curve: right, up, back. */
    val shift = doubleArrayOf(-side, hall.rise * row, hall.pitch * row)
    /** Turned so far (to the left) the hall has the screen's middle before you. */
    val aim = atan2(-side, hall.far - hall.pitch * row)
    /** In the small hall: across, above its floor, along it. And where that's on the sheet. */
    // (in a hall with many small rows those to choose stand further apart than they are, or a hand couldn't tell them apart)
    private val shown = if (hall.rows < 14) row + 3 else if (row < 0) 1 else if (row == 0) 5 else 11
    val x = side * 0.440 / width; val y = 0.065 / hall.rows * (hall.rows - 1 - shown); val z = 0.030 + 0.415 / hall.rows * (shown + 0.5)
    val pixel = DoubleArray(3).let { Booth.lean(x, y + 0.02, z, it); Booth.pixel(it) }

    companion object { const val USUAL = 4; const val COUNT = 9 }
}
