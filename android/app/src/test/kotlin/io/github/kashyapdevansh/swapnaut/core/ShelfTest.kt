package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ShelfTest {
    private fun shot(id: Long, album: String, video: Boolean = false, long: Long = 3_600_000) = Shot(id, "x:$id", video, "n$id", album, id, if (video) long else 0)
    private val all = listOf(shot(1, "Camera"), shot(9, "Goa"), shot(5, "Camera", true), shot(7, "Films", true), shot(8, "Camera"))

    @Test fun videosFirstThenTheAlbumUsedLast() {
        val s = Shelf(all, "Videos"); assertEquals(listOf("Videos", "Goa", "Camera", "Films"), s.rows.map { it.name }); assertEquals(listOf(7L, 5L), s.rows[0].shots.map { it.id }); assertEquals(listOf(8L, 5L, 1L), s.rows[2].shots.map { it.id })
        assertEquals("nothing begun: the newest", 7L, s.first!!.id); assertTrue(Shelf(emptyList(), "Videos").rows.isEmpty()); assertNull(Shelf(listOf(shot(1, "Camera")), "Videos").first)
    }
    @Test fun itGoesOnWhereItStopped() {
        var seen = Shelf.keep(emptyList(), 5, 600_000); val s = Shelf(all, "Videos", seen); assertEquals(5L, s.first!!.id); assertEquals(600_000, s.stopped(all[2])); assertEquals(0, s.stopped(all[3]))
        seen = Shelf.keep(seen, 7, 3_590_000); assertEquals("that one is over", 5L, Shelf(all, "Videos", seen).first!!.id); assertEquals(0, Shelf(all, "Videos", seen).stopped(all[3]))
        seen = Shelf.keep(seen, 5, 700_000); assertEquals(listOf(5L, 7L), seen.map { it.id }); assertEquals("deleted since", 7L, Shelf(listOf(all[3]), "Videos", Shelf.keep(seen, 99, 60_000)).first!!.id)
        assertFalse(Shelf.goesOn(3_000, 3_600_000)); assertFalse(Shelf.goesOn(28_000, 30_000)); assertTrue(Shelf.goesOn(15_000, 30_000)); for (i in 0..99L) seen = Shelf.keep(seen, i, 1); assertEquals(Shelf.KEPT, seen.size)
    }
    @Test fun timesAndSizes() {
        assertEquals("0:07", Shelf.time(7_400)); assertEquals("27:12", Shelf.time(1_632_000)); assertEquals("1:04:50", Shelf.time(3_890_000)); assertEquals("0:00", Shelf.time(-5))
        val (w, h) = Shelf.fit(1080.0, 1920.0, 1920.0, 1080.0); assertEquals(607.5, w, 0.1); assertEquals(1080.0, h, 0.1); assertEquals(1920.0, Shelf.fit(3840.0, 1600.0, 1920.0, 1080.0).first, 0.1)
    }
}
