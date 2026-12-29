package io.github.kashyapdevansh.swapnaut.core

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The website's test/input.mjs: the same scripts must give the same answers. A word: put the cursor on that; down, up; @x,y:
 *  move there; a number: wait so many ms. */
class InputTest {
    private class Made : Input.Actions {
        val log = ArrayList<String>(); val ptr = Input.Pointer().apply { x = 100.0; y = 100.0 }; val input = Input(ptr, this)
        var now = 1000L; var closed = false; var open = 0; var pressed = 0; var alive = true; var inList = true; var t = Input.Target(Input.Kind.NOTHING)
        val w = "window"; val list = "list"; val button = "button"
        val targets = mapOf("button" to Input.Target(Input.Kind.BUTTON, button), "window" to Input.Target(Input.Kind.WINDOW, win = w), "page" to Input.Target(Input.Kind.SCROLL, list, w), "list" to Input.Target(Input.Kind.SCROLL, list),
            "bar" to Input.Target(Input.Kind.GRAB, win = w), "seek" to Input.Target(Input.Kind.SEEK, button), "draw" to Input.Target(Input.Kind.DRAW), "room" to Input.Target(Input.Kind.WINDOW), "site" to Input.Target(Input.Kind.PAGE, "site"))
        private fun hold(n: String): Input.Hold { log.add(n); open++; return object : Input.Hold { override fun move() = Unit; override fun end(cancelled: Boolean) { log.add("$n end" + if (cancelled && n == "site") "ed early" else ""); open-- } } }
        private val follow = object : Input.Hold { override fun move() = Unit }
        override fun target() = t
        override fun page(el: Any?) = hold("site")
        override fun drag(win: Any?) = hold("drag")
        override fun scroll(el: Any?, y0: Double) = follow
        override fun seek(el: Any?) = follow
        override fun draw() = hold("draw")
        override fun resize(win: Any, d: Double) = hold("resize").let { h -> object : Input.Resizing { override fun move(d: Double) = Unit; override fun end() = h.end(false) } }
        override fun box(el: Any?) = if (inList) list else null
        override fun has(win: Any) = alive
        override fun front(win: Any) { log.add("front") }
        override fun down(el: Any?) { pressed++ }
        override fun up(el: Any?) { pressed-- }
        override fun click(el: Any?) { log.add("click") }
        override fun miss() { log.add("miss") }
        fun tick() { now += 16; input.step(now, closed) }
        fun act(c: String) { when {
            c in targets -> { t = targets.getValue(c); input.hover(c != "room") }
            c == "down" -> { closed = true; input.press(now) }
            c == "up" -> { closed = false; input.release(t.el) }
            c[0] == '@' -> { c.drop(1).split(',').map(String::toDouble).let { ptr.x = it[0]; ptr.y = it[1] }; tick() }
            c == "both" -> input.resize(100.0, w); c == "one" -> input.resize(null, null); c == "gone" -> input.cancel(); c == "closes" -> alive = false
            else -> { val end = now + c.toLong(); while (now < end) tick() }
        } }
    }

    private fun run(s: String): String { val m = Made(); val st = ArrayList<String>()
        for (c in s.split(' ')) { m.act(c); m.input.state.name.lowercase().let { if (st.lastOrNull() != it) st.add(it) } }
        return st.joinToString(" ") + " | " + m.log.joinToString(", ") + if (m.open != 0 || m.pressed != 0) " LEFT OPEN" else "" }

    @Test fun eachWayThrough() { for ((script, want) in listOf(
        "button down 100 up" to "hover pressed hover | click",
        "button down @140,100 room up" to "hover pressed idle | click",
        "button down @160,100 room up" to "hover pressed idle | miss",
        "button down @100,60 @100,20 up" to "hover pressed scroll hover | ",
        "window down 500 @200,100 up" to "hover held drag hover | drag, drag end",
        "window down 180 @125,100 up" to "hover held drag hover | drag, drag end",
        "window down 100 up" to "hover held hover | miss",
        "window down 100 up 100 down 50 up" to "hover held hover | miss, front",
        "page down 180 @100,70 600 up" to "hover scroll hover | ",
        "page down 600 up" to "hover scroll drag hover | drag, drag end",
        "page down 180 @140,102 up" to "hover scroll drag hover | drag, drag end",
        "bar down 50 up" to "hover drag hover | drag, drag end",
        "seek down @150,100 up" to "hover seek hover | ",
        "draw down @150,100 @200,120 up" to "hover draw hover | draw, draw end",
        "bar down 50 both 50 one" to "hover drag resize hover | drag, drag end, resize, resize end",
        "button down both one" to "hover pressed resize hover | resize, resize end",
        "button down 50 gone" to "hover pressed hover | ",
        "bar down 50 closes 50" to "hover drag hover | drag, drag end",
        "bar down 50 button down up" to "hover drag pressed hover | drag, drag end, click",
        "site down 50 up" to "hover page hover | site, site end",
        "site down 50 gone" to "hover page hover | site, site ended early",
    )) assertEquals(script, want, run(script)) }

    @Test fun nothingIsEverLeftHeld() {
        val r = Random(7); val m = Made(); val names = m.targets.keys.toList()
        repeat(200_000) { n ->
            m.alive = r.nextInt(200) > 0; m.inList = r.nextInt(3) > 0
            val c = when (r.nextInt(12)) { 0, 1 -> names[r.nextInt(names.size)]; 2, 3, 4 -> "down"; 5, 6 -> "up"; 7 -> "@${r.nextInt(400)},${r.nextInt(400)}"; 8 -> "@${m.ptr.x + r.nextInt(30) - 15},${m.ptr.y + r.nextInt(30) - 15}"; 9 -> "${r.nextInt(500)}"; 10 -> if (r.nextBoolean()) "both" else "one"; else -> "gone" }
            m.act(c)
            val s = m.input.state; val open = if (s in setOf(Input.State.DRAG, Input.State.DRAW, Input.State.RESIZE, Input.State.PAGE)) 1 else 0
            assertTrue("$n after $c in $s: ${m.open} held, ${m.pressed} pressed", m.open == open && m.pressed == if (s == Input.State.PRESSED) 1 else 0)
        }
        assertTrue(m.log.count { it == "click" } > 1000 && m.log.count { it == "drag" } > 1000 && m.log.count { it == "site" } > 1000)
    }
}
