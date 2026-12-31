package io.github.kashyapdevansh.swapnaut.gallery

import android.content.Context
import android.net.Uri
import android.util.Log
import android.view.Surface
import android.view.TextureView
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.VideoSize
import androidx.media3.common.text.CueGroup
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import io.github.kashyapdevansh.swapnaut.core.Cut
import io.github.kashyapdevansh.swapnaut.core.Shelf

/** One of the user's own videos, playing. */
@OptIn(UnstableApi::class)
class Film(context: Context, private val on: TextureView, private val uri: Uri, from: Long, private var words0: Uri?, private val out: Out) : Player.Listener {
    interface Out {
        fun changed()
        /** round, eyes: what the file says of itself. */
        fun shape(w: Int, h: Int, round: Boolean, eyes: Cut.Eyes?)
        fun failed()
    }
    private val player = ExoPlayer.Builder(context).build(); private val files = context.contentResolver
    /** The subtitles now. */
    var words: String? = null; private set
    init {
        player.addListener(this); player.setVideoTextureView(on); player.setHandleAudioBecomingNoisy(true)
        player.setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        player.setMediaItem(item(), from); player.prepare()
    }
    /** Where it's drawn: on the page, or straight into the room. */
    fun onto(s: Surface?) { if (s == null) player.setVideoTextureView(on) else if (s.isValid) player.setVideoSurface(s) }
    val playing get() = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playbackState != Player.STATE_IDLE
    val at get() = player.currentPosition
    val long get() = player.duration.let { if (it == C.TIME_UNSET) 0 else it }
    val speed get() = player.playbackParameters.speed
    fun play() { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() }
    fun pause() = player.pause()
    fun toggle() = if (playing) pause() else play()
    /** exact: let go; else on the way there, as quickly as it can. */
    fun seek(ms: Long, exact: Boolean) { player.setSeekParameters(if (exact) SeekParameters.EXACT else SeekParameters.CLOSEST_SYNC); player.seekTo(ms.coerceIn(0, maxOf(0, long - 200))) }
    fun jump(ms: Long) = seek(at + ms, true)
    fun faster() { val i = Shelf.SPEEDS.indexOfFirst { it == speed }; player.setPlaybackSpeed(Shelf.SPEEDS[(i + 1) % Shelf.SPEEDS.size]) }

    /** The next subtitles there are, then none. False: this video has none. */
    fun nextWords(): Boolean {
        val all = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }; if (all.isEmpty()) return false
        val i = all.indexOfFirst { it.isSelected } + 1; words = null
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, i >= all.size).apply { if (i < all.size) addOverride(TrackSelectionOverride(all[i].mediaTrackGroup, 0)) }.build()
        out.changed(); return true
    }
    /** Subtitles from a file of their own. */
    fun add(file: Uri) { words0 = file; val p = at; val on = playing; player.setMediaItem(item(), p); player.prepare(); player.playWhenReady = on }
    private fun item(): MediaItem {
        val b = MediaItem.Builder().setUri(uri); val s = words0 ?: return b.build(); val name = (name(s) ?: "").lowercase()
        val kind = when { name.endsWith(".vtt") -> MimeTypes.TEXT_VTT; name.endsWith(".ass") || name.endsWith(".ssa") -> MimeTypes.TEXT_SSA; else -> MimeTypes.APPLICATION_SUBRIP }
        return b.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(s).setMimeType(kind).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build())).build()
    }
    private fun name(u: Uri) = try { files.query(u, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: SecurityException) { null }

    override fun onCues(g: CueGroup) { words = g.cues.mapNotNull { it.text?.toString() }.joinToString("\n").trim().ifEmpty { null }; out.changed() }
    override fun onPlayWhenReadyChanged(on: Boolean, why: Int) = out.changed()
    override fun onPlaybackStateChanged(state: Int) = out.changed()
    override fun onVideoSizeChanged(s: VideoSize) { if (s.width > 0 && s.height > 0) { val f = player.videoFormat; out.shape((s.width * s.pixelWidthHeightRatio).toInt(), s.height, f?.projectionData != null, when (f?.stereoMode) { C.STEREO_MODE_LEFT_RIGHT -> Cut.Eyes.SIDE; C.STEREO_MODE_TOP_BOTTOM -> Cut.Eyes.OVER; else -> null }) } }
    override fun onPlayerError(e: PlaybackException) { Log.w("Swapnaut", "Video: ${e.errorCodeName}"); out.failed() }
    fun close() { player.removeListener(this); player.release() }
}
