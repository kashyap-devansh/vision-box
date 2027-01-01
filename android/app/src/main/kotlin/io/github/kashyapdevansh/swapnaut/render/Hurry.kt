package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.Process
import android.os.WorkDuration
import android.util.Log

/* The phone runs its chips only as fast as they seem to be needed, and a room that takes half its time to draw seems not to need
   much: it was slowed down until every third picture came late (48 a second with one page open, 60 with three busy ones; OPPO K13 Turbo,
   1 January 2027). So Android is told how long a picture may take, and how long it took. On the drawing thread. */
class Hurry private constructor(private val session: PerformanceHintManager.Session, private var goal: Long) {
    private val told = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) WorkDuration() else null

    /** work: our own part; wait: until the graphics chip had taken it; step: from one picture to the next. */
    fun took(work: Long, wait: Long, step: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val most = step * 3 / 4; if (most != goal) { goal = most; session.updateTargetWorkDuration(most) }
        val all = maxOf(1L, work + wait); val w = told
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && w != null) {
            w.workPeriodStartTimestampNanos = maxOf(1L, System.nanoTime() - all); w.actualTotalDurationNanos = all; w.actualCpuDurationNanos = maxOf(1L, work); w.actualGpuDurationNanos = maxOf(0L, wait); session.reportActualWorkDuration(w)
        } else session.reportActualWorkDuration(all)
    }
    fun close() { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) session.close() }

    companion object {
        /** For tests: off, to compare. */
        @Volatile var wanted = true
        /** Null: this phone can't be told. */
        fun make(context: Context): Hurry? {
            if (!wanted || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
            val m = context.getSystemService(PerformanceHintManager::class.java) ?: return null
            return try { m.createHintSession(intArrayOf(Process.myTid()), GOAL)?.let { Hurry(it, GOAL) }.also { Log.i("Swapnaut", "drawing: ${if (it != null) "hurried" else "can't be hurried"}") } } catch (e: RuntimeException) { Log.w("Swapnaut", "No hints", e); null }
        }
        private const val GOAL = 12_500_000L
    }
}
