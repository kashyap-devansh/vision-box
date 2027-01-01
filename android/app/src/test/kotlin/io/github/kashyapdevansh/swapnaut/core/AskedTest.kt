package io.github.kashyapdevansh.swapnaut.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Pictures asked for on one thread and made on another; and the gallery looked through again. */
class AskedTest {
    @Test fun onceMadeAndOnlyWhileWanted() {
        val a = Asked(1500); assertTrue(a.ask("x", 0)); assertFalse("already being made", a.ask("x", 1000)); assertTrue("asked for again since", a.wanted("x", 2400)); assertFalse("scrolled away", a.wanted("x", 2500))
        a.done("x"); assertFalse(a.wanted("x", 2500)); assertTrue("can be asked for again", a.ask("x", 2600))
    }

    /** As it was (audit G01): the painter waits for the main thread, the gallery closes, and nobody catches what comes of it. */
    @Test fun closingInterruptsWhoWaits() {
        fun close(work: (CountDownLatch) -> Unit): Throwable? {
            var fell: Throwable? = null; val begun = CountDownLatch(1); val never = CountDownLatch(1)
            val pool = Executors.newFixedThreadPool(1) { r -> Thread(r).also { it.setUncaughtExceptionHandler { _, e -> fell = e } } }
            pool.execute { begun.countDown(); work(never) }; begun.await(); pool.shutdownNow(); assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); Thread.sleep(50); return fell
        }
        val old = close { it.await() }; assertTrue("the old way", old is InterruptedException)
        val a = Asked(); a.ask("x", 0); repeat(100) { assertNull("the new way", close { a.wanted("x", 1) }) }
    }

    @Test fun lookedThroughAgain() {
        fun shot(id: Long, album: String) = Shot(id, "u$id", false, "n$id", album, id)
        val old = Shelf(listOf(shot(1, "A"), shot(2, "A"), shot(3, "B")), "Videos"); val a = old.rows.first { it.name == "A" }
        val more = Shelf(listOf(shot(1, "A"), shot(2, "A"), shot(9, "A")), "Videos"); val same = more.same(a)!!
        assertSame(more.rows.first { it.name == "A" }, same); assertEquals("the same photo, one further along", 2, Shelf.place(same, a.shots[1])); assertNull("its album is gone", more.same(old.rows.first { it.name == "B" }))
        assertNull("may not be looked at any more", Shelf.place(Shelf(listOf(shot(2, "A")), "Videos").same(a)!!, a.shots[1])); assertTrue(more.has("u9")); assertFalse(more.has("u3"))
    }
}
