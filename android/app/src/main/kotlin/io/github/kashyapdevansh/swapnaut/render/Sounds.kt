package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import io.github.kashyapdevansh.swapnaut.R
import io.github.kashyapdevansh.swapnaut.core.Welcome

/** The first minute's sounds: the switch-on, a hardly heard ground under it all, and one sound for each thing that happens. */
class Sounds(context: Context) {
    private val kind = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
    private val pool = SoundPool.Builder().setMaxStreams(5).setAudioAttributes(kind).build()
    private val ids = listOf(R.raw.first_come, R.raw.first_land, R.raw.first_open, R.raw.first_tick, R.raw.first_apps, R.raw.first_name).map { pool.load(context, it, 1) }
    // (these two are long, or needed at once: a pool loads too late for that)
    private val boot: MediaPlayer? = MediaPlayer.create(context, R.raw.first_boot, kind, AudioManager.AUDIO_SESSION_ID_GENERATE)
    private val pad: MediaPlayer? = MediaPlayer.create(context, R.raw.first_pad, kind, AudioManager.AUDIO_SESSION_ID_GENERATE)
    private val main = Handler(Looper.getMainLooper()); private var level = 0f; private var to = 0f; private var over = false; private var still = false; private var fading = false
    private fun release() { pad?.release(); boot?.release(); pool.release() }

    init { pad?.isLooping = true; pad?.setVolume(0f, 0f) }

    private fun fade() {
        fading = true
        level += (to - level).coerceIn(-0.02f, 0.012f); pad?.setVolume(level, level)
        if (over && level <= 0f) release() else main.postDelayed(::fade, 40)
    }
    fun play(s: Welcome.Sound) { main.post {
        if (still || over) return@post
        if (s == Welcome.Sound.BOOT) { boot?.start(); fade() } else pool.play(ids[s.ordinal - 1], 1f, 1f, 1, 0, 1f)
        if (s == Welcome.Sound.COME) { pad?.start(); to = 1f } else if (s == Welcome.Sound.NAME) to = 0.3f
    } }
    fun quiet(on: Boolean) { main.post {
        if (over || still == on) return@post
        still = on; if (on) { if (boot?.isPlaying == true) boot.pause(); if (pad?.isPlaying == true) pad.pause(); pool.autoPause() } else { if (level > 0f) pad?.start(); if (boot != null && boot.currentPosition in 1..boot.duration - 300) boot.start(); pool.autoResume() }
    } }
    /** Fades out; if nothing ever played there's nothing to fade. */
    fun end() { main.post { if (over) return@post; over = true; to = 0f; if (!fading) release() } }
}
