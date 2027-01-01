package io.github.kashyapdevansh.swapnaut.core

import java.util.concurrent.ConcurrentHashMap

/* Pictures asked for again and again, as long as they're seen, and made once, on another thread. That thread can look here itself
   whether one is still wanted: when it waited for the main thread to tell, closing the gallery interrupted it, and the app with it. */
class Asked(private val patience: Long = 1500) {
    private val at = ConcurrentHashMap<String, Long>()
    /** True: for the first time, so it's to be made. Times in ms. */
    fun ask(key: String, now: Long) = at.put(key, now) == null
    fun wanted(key: String, now: Long) = at[key]?.let { now - it < patience } == true
    fun done(key: String) { at.remove(key) }
}
