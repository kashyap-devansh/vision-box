package io.github.kashyapdevansh.swapnaut.core

import io.github.kashyapdevansh.swapnaut.core.Cut.Eyes
import io.github.kashyapdevansh.swapnaut.core.Cut.Shape
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CutTest {
    @Test fun whatKindOfVideoItIs() {
        fun check(name: String, w: Int, h: Int, s: Shape, e: Eyes) = assertEquals(name, Cut(s, e), Cut.guess(name, w, h))
        check("Holiday 2024", 1920, 1080, Shape.FLAT, Eyes.ONE); check("VID_20260101_360", 640, 360, Shape.FLAT, Eyes.ONE); check("Old film 720", 2880, 1440, Shape.FLAT, Eyes.ONE)
        check("Avatar.3D.HSBS.1080p", 1920, 1080, Shape.FLAT, Eyes.SIDE); check("Up_3D_Half-OU", 1920, 1080, Shape.FLAT, Eyes.OVER); check("Up 3D HOU", 1920, 1080, Shape.FLAT, Eyes.OVER); check("Alps 3D", 3840, 1080, Shape.FLAT, Eyes.SIDE)
        check("Coaster_360", 3840, 1920, Shape.ROUND, Eyes.ONE); check("Coaster_360_TB", 3840, 3840, Shape.ROUND, Eyes.OVER); check("Dive vr180", 5760, 2880, Shape.HALF, Eyes.SIDE); check("Dive_180_mono", 2880, 2880, Shape.HALF, Eyes.ONE); check("clip", 4096, 4096, Shape.ROUND, Eyes.OVER)
        assertEquals("the file says so itself", Cut(Shape.ROUND, Eyes.ONE), Cut.guess("x", 3840, 1920, true)); assertEquals(Cut(Shape.HALF, Eyes.SIDE), Cut.guess("x", 5760, 2880, true, Eyes.SIDE)); assertEquals(Cut(Shape.FLAT, Eyes.OVER), Cut.guess("x", 1920, 1080, false, Eyes.OVER))
        assertEquals(Cut(Shape.HALF, Eyes.SIDE), Cut.of(Cut(Shape.HALF, Eyes.SIDE).toString())); assertNull(Cut.of("X Y")); assertNull(Cut.of(null)); assertTrue(Cut().plain); assertFalse(Cut(eyes = Eyes.SIDE).plain)
    }
    @Test fun eachEyeItsPart() {
        val p = FloatArray(4); Cut(eyes = Eyes.SIDE).part(false, p); assertArrayEquals(floatArrayOf(0f, 0f, .5f, 1f), p, 0f); Cut(eyes = Eyes.SIDE).part(true, p); assertEquals(.5f, p[0], 0f)
        Cut(eyes = Eyes.OVER).part(false, p); assertArrayEquals("the left eye's on top", floatArrayOf(0f, .5f, 1f, .5f), p, 0f); Cut().part(true, p); assertArrayEquals(floatArrayOf(0f, 0f, 1f, 1f), p, 0f)
        assertEquals("squeezed", 16.0 / 9, Cut(eyes = Eyes.SIDE).wide(1920, 1080), 1e-9); assertEquals("whole", 16.0 / 9, Cut(eyes = Eyes.SIDE).wide(3840, 1080), 1e-9); assertEquals(2.4, Cut(eyes = Eyes.SIDE).wide(1920, 800), 1e-9); assertEquals(16.0 / 9, Cut(eyes = Eyes.OVER).wide(1920, 1080), 1e-9); assertEquals(16.0 / 9, Cut(eyes = Eyes.OVER).wide(1920, 2160), 1e-9)
    }
}
