package io.github.kashyapdevansh.swapnaut.web

import android.view.Surface
import io.github.kashyapdevansh.swapnaut.core.Keyboard
import io.github.kashyapdevansh.swapnaut.core.PageTouch

/** What fills a window: a website, or the gallery. Everything on the main thread. */
interface Page {
    /** Where to draw. Null: nowhere for now. */
    fun attach(surface: Surface?)
    fun touch(a: PageTouch.Action, x: Double, y: Double, time: Long)
    fun back()
    fun reload()
    fun pause()
    fun resume()
    /** Not used now: it stands still, once it has drawn itself. */
    fun sleep()
    fun close()
    val url: String
    val name: String
    fun type(e: Keyboard.Edit, n: Int) = Unit
    fun enter() = Unit
    fun typed(leave: Boolean) = Unit
    /** Its video waits, or goes on if it was running. */
    fun hold(on: Boolean) = Unit
    /** So much of what's behind shows through its plain background (0: none; see WindowLook.KEYED). */
    fun glass(see: Double) = Unit
    /** Its player's buttons come or go. */
    fun stir(on: Boolean) = Unit
}
