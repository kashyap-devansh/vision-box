package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.min

/** Where the edges of the camera's picture are, as tangents, with the phone upright and seen from behind its screen. */
class CameraAngle(val left: Double, val right: Double, val bottom: Double, val top: Double) {
    /** A place in the sensor's picture (0 to 1, from its top left) as tangents x to the right, y down, with the screen's
     *  picture upright. rotation: how that's turned in the phone. */
    fun onScreen(sx: Double, sy: Double, orientation: Int, rotation: Int, out: DoubleArray, at: Int) {
        val x: Double; val y: Double      // on the upright phone, y up
        when (orientation) {
            90 -> { x = right - sy * (right - left); y = top - sx * (top - bottom) }
            180 -> { x = right - sx * (right - left); y = bottom + sy * (top - bottom) }
            270 -> { x = left + sy * (right - left); y = bottom + sx * (top - bottom) }
            else -> { x = left + sx * (right - left); y = top - sy * (top - bottom) }
        }
        when (rotation) {
            90 -> { out[at] = -y; out[at + 1] = -x }
            180 -> { out[at] = -x; out[at + 1] = y }
            270 -> { out[at] = y; out[at + 1] = x }
            else -> { out[at] = x; out[at + 1] = -y }
        }
    }

    /** The same picture as your eyes would see it, from behind the camera. It sits in front of them, so it sees all a little too large:
     *  exactly right for things as far away as a desk. (Headsets measure how far each thing is; with one camera it's one distance for all) */
    fun fromEyes(behind: Double = BEHIND, desk: Double = DESK): CameraAngle { val k = desk / (desk + behind); return CameraAngle(left * k, right * k, bottom * k, top * k) }

    companion object {
        /** From the camera to your eyes in the box, and from the camera to what your hands do (m). */
        const val BEHIND = 0.085; const val DESK = 0.5
        /** From the camera's own numbers: focal length and middle in pixels of its sensor (w x h px), how the sensor sits in
         *  the phone (0, 90, 180, 270), and the shape of the picture asked for (long side / short side, cut from the middle). */
        fun of(fx: Double, fy: Double, cx: Double, cy: Double, w: Double, h: Double, orientation: Int, shape: Double): CameraAngle {
            val cw = min(w, h * shape); val ch = min(h, w / shape)
            val x0 = ((w - cw) / 2 - cx) / fx; val x1 = ((w + cw) / 2 - cx) / fx      // to the right on the sensor
            val y0 = ((h - ch) / 2 - cy) / fy; val y1 = ((h + ch) / 2 - cy) / fy      // down on the sensor
            return when (orientation) {
                90 -> CameraAngle(-y1, -y0, -x1, -x0)
                180 -> CameraAngle(-x1, -x0, y0, y1)
                270 -> CameraAngle(y0, y1, x0, x1)
                else -> CameraAngle(x0, x1, -y1, -y0)
            }
        }
    }
}

object Clock {
    /** A picture's or reading's time on the clock that also counts sleep (now: `real`). Some phones stamp by the one that
     *  stands still in sleep (now: `awake`). Neither fits: about the usual delay ago. */
    fun toReal(t: Long, real: Long, awake: Long): Long {
        if (real - t in 0..SENSIBLE) return t
        if (awake - t in 0..SENSIBLE) return t + (real - awake)
        return real - USUAL
    }
    /** So far the clock that counts sleep is ahead of the other. real was read between the two looks at the other one (before, after). */
    fun ahead(before: Long, real: Long, after: Long) = real - (before + (after - before) / 2)
    private const val SENSIBLE = 1_000_000_000L
    private const val USUAL = 60_000_000L
}
