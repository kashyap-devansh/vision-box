package io.github.kashyapdevansh.swapnaut.core

/* What a VR box's lens does, and the picture bent the other way to undo it (js/lens.js has the story). A place on the
   screen, r' from the lens's middle (in lens-to-screen distances), is seen at the tangent r = r' (1 + k1 r'² + k2 r'⁴).
   Lengths in metres. The defaults are those of Google's Cardboard viewer v2; the lens setup (Fit) changes the last three. */
class Lens(
    private val k1: Double = 0.34, private val k2: Double = 0.55,
    val colour: Double = 0.006,        // red is seen this much less far out, blue this much further
    val toScreen: Double = 0.039,
    val apart: Double = 0.063,         // between the middles of the two lenses
    val tilt: Double = 0.0,            // the right lens is so much higher on the screen than the left one (the phone lies askew in the box)
    val bend: Double = 1.0,            // so many times as strong as k1 and k2 say
) {
    /** How many times further out a place is seen than it would be without bending. */
    fun stretch(r2: Double) = 1 + bend * r2 * (k1 + r2 * k2)
    fun with(apart: Double = this.apart, tilt: Double = this.tilt, bend: Double = this.bend) = Lens(k1, k2, colour, toScreen, apart, tilt, bend)

    companion object {
        /** The user's box, the IRUSU Monster: from the code on its paper ("viewer profile", read on 30 December 2026). Its lenses
         *  are much weaker than the Cardboard's: with those numbers everything was a quarter too small. */
        val MONSTER get() = Lens(0.09, 0.03, toScreen = 0.047, apart = 0.059)
    }
}

/* One eye's part of the screen: a mesh of (x, y on this part from -1 to 1; the tangents seen there), row by row. */
class EyeMesh(val cells: Int, tangents: (x: Double, y: Double, out: DoubleArray) -> Unit) {
    val vertices = FloatArray((cells + 1) * (cells + 1) * 4)
    val indices = ShortArray(cells * cells * 6)

    init {
        val t = DoubleArray(2); var v = 0
        for (j in 0..cells) for (i in 0..cells) {
            val x = 2.0 * i / cells - 1; val y = 2.0 * j / cells - 1
            tangents(x, y, t)
            vertices[v++] = x.toFloat(); vertices[v++] = y.toFloat(); vertices[v++] = t[0].toFloat(); vertices[v++] = t[1].toFloat()
        }
        v = 0
        for (j in 0 until cells) for (i in 0 until cells) {
            val a = j * (cells + 1) + i; val c = a + cells + 1
            for (k in intArrayOf(a, a + 1, c, c, a + 1, c + 1)) indices[v++] = k.toShort()
        }
    }
}

/** How the screen is shared out, and how much of the world each eye's picture shows. Width and height in metres. */
class ViewSetup(val vr: Boolean, private val width: Double, private val height: Double, var lens: Lens, handTanX: Double) {
    val eyes = if (vr) 2 else 1
    private val handX = handTanX
    val handY = handTanX * height / width

    /** Everything - room, hand and windows - so many times as large as it is. All by the same, or they'd slide over each other as you turn. */
    var zoom = 1.0

    /** Half the width and height of an eye's picture, as tangents. A little more than is seen: the late correction needs it. */
    private val wholeX = if (vr) reach(1.0, 0.0) else handX * SPARE
    private val wholeY = if (vr) reach(0.0, 1.0) else handY * SPARE
    val tanX get() = wholeX / zoom
    val tanY get() = wholeY / zoom
    /** What the right eye sees at the screen's edge, and a little more. */
    private fun reach(x: Double, y: Double): Double { val o = DoubleArray(2); tangents(1, if (y > 0) lens.apart / width * 2 - 1 else x, y, o); return minOf(VR_TAN, maxOf(o[0], o[1]) * SPARE) }

    /** Pixels for one unit of tangent, so the middle of the view is as sharp as the screen. */
    fun pixelsPerTan(widthPx: Int) = (if (vr) lens.toScreen * widthPx / width else widthPx / (2 * handX)) * zoom

    /** So large must everything be that the camera's picture (half as high as given, a tangent) reaches the screen's upper and lower edge. */
    fun filling(half: Double): Double { val o = DoubleArray(2); tangents(1, lens.apart / width * 2 - 1, 1.0, o); return (o[1] / half * OVER).coerceIn(1.0, MOST) }

    /** The tangents seen at (x, y), -1 to 1, of an eye's part of the screen, as if nothing were larger. Each eye looks through the middle of its lens. */
    fun tangents(eye: Int, x: Double, y: Double, out: DoubleArray) {
        if (!vr) { out[0] = x * handX; out[1] = y * handY; return }
        val half = width / 2; val middle = if (eye == 0) half - lens.apart / 2 else lens.apart / 2
        val px = ((x + 1) / 2 * half - middle) / lens.toScreen; val py = (y * height / 2 - (if (eye == 0) -lens.tilt else lens.tilt) / 2) / lens.toScreen
        val s = lens.stretch(px * px + py * py)
        out[0] = px * s; out[1] = py * s
    }

    fun mesh(eye: Int) = EyeMesh(CELLS) { x, y, out -> tangents(eye, x, y, out) }

    companion object {
        const val VR_TAN = 1.3; private const val OVER = 1.04; private const val MOST = 2.0; const val SPARE = 1.08; const val CELLS = 64 }
}
