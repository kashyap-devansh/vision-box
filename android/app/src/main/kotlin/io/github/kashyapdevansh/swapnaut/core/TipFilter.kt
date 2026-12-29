package io.github.kashyapdevansh.swapnaut.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/* The fingertip: smoothed while it rests, free when it moves, and moved on between two camera results at its own speed
   (js/util.js, TipFilter). Times in ms. */
class TipFilter(private val minCutoff: Double = 1.0, private val beta: Double = 0.02, private val dCutoff: Double = 3.0, private val lead: Double = 33.0) {
    var on = false; private set
    var x = 0.0; private set
    var y = 0.0; private set
    var t = 0.0; private set
    private var dx = 0.0; private var dy = 0.0; private var sx = 0.0; private var sy = 0.0; private var vx = 0.0; private var vy = 0.0; private var came = 0.0
    var outX = 0.0; private set
    var outY = 0.0; private set

    fun reset() { on = false; dx = 0.0; dy = 0.0; sx = 0.0; sy = 0.0; vx = 0.0; vy = 0.0 }

    fun push(px: Double, py: Double, taken: Double, arrived: Double) {
        if (!on) { reset(); on = true; x = px; y = py; t = taken; came = arrived; return }
        val dt = max(1e-3, (taken - t) / 1000); val kd = alpha(dCutoff, dt)
        dx += kd * ((px - x) / dt - dx); dy += kd * ((py - y) / dt - dy)
        val k = alpha(minCutoff + beta * hypot(dx, dy), dt)
        val mx = k * (px - x); val my = k * (py - y)
        x += mx; y += my
        vx = agree(mx / dt, sx); vy = agree(my / dt, sy); sx = mx / dt; sy = my / dt; t = taken; came = arrived
    }

    /** Where it is now, in outX and outY. room: how much newer the camera picture on the screen is than this result's. */
    fun at(now: Double, room: Double) {
        val ms = min(now - came, room).coerceIn(0.0, lead)
        val k = ((hypot(vx, vy) - 40) / 80).coerceIn(0.0, 1.0) * ms / 1000
        outX = x + vx * k; outY = y + vy * k
    }

    private fun alpha(cut: Double, dt: Double): Double { val r = 2 * PI * cut * dt; return r / (r + 1) }
    private fun agree(now: Double, before: Double) = if (now * before <= 0) 0.0 else if (abs(now) < abs(before)) now * now / before else before
}
