package io.github.kashyapdevansh.swapnaut.core

/* Matrices for the graphics chip (column by column). There is no depth buffer: things are drawn from far to near. */
object Projection {
    /** For a flat thing, corners at (-1..1, -1..1): half as wide and high as given, turned by q, middle at (x, y, z), all as
     *  seen from the eye, into a picture showing the given tangents. */
    fun flat(tanX: Double, tanY: Double, q: DoubleArray, x: Double, y: Double, z: Double, halfW: Double, halfH: Double, tmp: DoubleArray, out: FloatArray) {
        out.fill(0f)
        Quat.rotate(q, halfW, 0.0, 0.0, tmp); column(0, tmp[0], tmp[1], tmp[2], tanX, tanY, out)
        Quat.rotate(q, 0.0, halfH, 0.0, tmp); column(4, tmp[0], tmp[1], tmp[2], tanX, tanY, out)
        column(12, x, y, z, tanX, tanY, out)
    }

    /** For things in a room of their own: that one turned by q, its middle at (x, y, z), as seen from the eye. */
    fun space(tanX: Double, tanY: Double, q: DoubleArray, x: Double, y: Double, z: Double, tmp: DoubleArray, out: FloatArray) {
        flat(tanX, tanY, q, x, y, z, 1.0, 1.0, tmp, out)
        Quat.rotate(q, 0.0, 0.0, 1.0, tmp); column(8, tmp[0], tmp[1], tmp[2], tanX, tanY, out)
    }

    /** For a line from a to b (places as seen from the eye), wx, wy to each side across it (given along it: turned here). */
    fun line(tanX: Double, tanY: Double, a: DoubleArray, b: DoubleArray, wx: Double, wy: Double, out: FloatArray) {
        out.fill(0f)
        column(0, (b[0] - a[0]) / 2, (b[1] - a[1]) / 2, (b[2] - a[2]) / 2, tanX, tanY, out)
        column(4, -wy, wx, 0.0, tanX, tanY, out)
        column(12, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2, tanX, tanY, out)
    }

    private fun column(at: Int, x: Double, y: Double, z: Double, tanX: Double, tanY: Double, out: FloatArray) {
        out[at] = (x / tanX).toFloat(); out[at + 1] = (y / tanY).toFloat(); out[at + 3] = (-z).toFloat()
    }

    /** The turn q as a 3 x 3 matrix. */
    fun turn(q: DoubleArray, tmp: DoubleArray, out: FloatArray) {
        for (c in 0..2) {
            Quat.rotate(q, if (c == 0) 1.0 else 0.0, if (c == 1) 1.0 else 0.0, if (c == 2) 1.0 else 0.0, tmp)
            for (r in 0..2) out[c * 3 + r] = tmp[r].toFloat()
        }
    }
}
