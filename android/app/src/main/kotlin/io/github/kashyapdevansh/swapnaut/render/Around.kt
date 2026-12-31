package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import io.github.kashyapdevansh.swapnaut.core.Quat
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/* Sounds that stay where they are when you turn your head. For each ear: how much later it comes, what the head takes away and adds
   (Brown and Duda's model of a head), and what the outer ear throws back, which tells above from below and before from behind. Far off the
   air dulls it, trees and hills muffle it, and the forest answers. Some go with a part of the T. rex. beds: loops all round (rain).
   Everything is mixed here, on a thread of its own. docs/app/places/film_sound.mjs mixes the films the same way. */
class Around(private val context: Context, private val sounds: IntArray, private val beds: IntArray) {
    private class Pcm(val at: ShortArray, val two: Boolean)
    private class Voice(val pcm: Pcm, var x: Double, var y: Double, var z: Double, val loud: Float, val speed: Float, val near: Double, val hid: Float, val on: Int) { var pos = 0.0; var fresh = true; val ear = Array(2) { Ear() } }
    /** What's kept of a voice for one ear: gain, lateness, the air's filter, the head's two numbers, and what they last had. */
    private class Ear { var gain = 0f; var late = 0f; var clear = 1f; var b0 = 1f; var b1 = 0f; var dull = 0f; var x1 = 0f; var y1 = 0f }
    private val all = arrayOfNulls<Pcm>(sounds.size); private val loops = arrayOfNulls<Pcm>(beds.size); private val new = ConcurrentLinkedQueue<Voice>(); private val head = DoubleArray(4).also { it[3] = 1.0 }
    /** How loud it's to be: 0 silent. It goes there softly. */
    @Volatile var level = 0f
    /** The rain and the trees: softer when something stands before you. */
    @Volatile var bed = 1f
    @Volatile private var over = false; @Volatile private var still = false
    private val thread = Thread(::run, "around").also { it.priority = Thread.MAX_PRIORITY; it.start() }

    /** Which way the head is turned, from the place's own directions. */
    fun turn(q: DoubleArray) = synchronized(head) { q.copyInto(head) }
    private val places = Array(3) { DoubleArray(3) }
    /** Where a part of the T. rex is now (1: mouth, 2: chest): what comes from it goes with it. */
    fun follow(on: Int, x: Double, y: Double, z: Double) = synchronized(places) { places[on][0] = x; places[on][1] = y; places[on][2] = z }
    /** From there (m): loud: 1 as recorded; near: so far away (m) it's as loud as recorded; hid: how much stands before it; on: a part it goes with. */
    fun play(n: Int, x: Double, y: Double, z: Double, loud: Double, speed: Double, near: Double, hid: Double, on: Int) { new.add(Voice(all[n] ?: return, x, y, z, loud.toFloat(), speed.toFloat(), near, hid.toFloat(), on)) }
    fun quiet(on: Boolean) { still = on }
    fun close() { over = true }

    private fun read(id: Int): Pcm? {
        val x = MediaExtractor(); var c: MediaCodec? = null
        try {
            context.resources.openRawResourceFd(id).use { x.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
            val f = x.getTrackFormat(0); x.selectTrack(0); val two = f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) == 2; c = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)!!); c.configure(f, null, null, 0); c.start()
            var out = ShortArray(((f.getLong(MediaFormat.KEY_DURATION) / 1e6 + .5) * RATE * (if (two) 2 else 1)).toInt()); var n = 0; val info = MediaCodec.BufferInfo(); var fed = false
            while (!over) {
                if (!fed) { val i = c.dequeueInputBuffer(5000); if (i >= 0) { val k = x.readSampleData(c.getInputBuffer(i)!!, 0); if (k < 0) { c.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true } else { c.queueInputBuffer(i, 0, k, x.sampleTime, 0); x.advance() } } }
                val o = c.dequeueOutputBuffer(info, 5000); if (o >= 0) { val b = c.getOutputBuffer(o)!!.order(ByteOrder.nativeOrder()); b.position(info.offset); val s = b.asShortBuffer(); val k = info.size / 2; if (n + k > out.size) out = out.copyOf(n + k + RATE); s.get(out, n, k); n += k; c.releaseOutputBuffer(o, false); if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break }
            }
            return Pcm(out.copyOf(n), two)
        } catch (e: java.io.IOException) { Log.w("Swapnaut", "Sound", e); return null } catch (e: IllegalStateException) { Log.w("Swapnaut", "Sound", e); return null } finally { try { c?.stop() } catch (_: IllegalStateException) { }; c?.release(); x.release() }
    }

    private fun run() {
        for (i in beds.indices) loops[i] = read(beds[i]); for (i in sounds.indices) all[i] = read(sounds[i])
        val kind = AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build()
        val t = try { AudioTrack.Builder().setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build()).setAudioFormat(kind).setBufferSizeInBytes(max(AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT), N * 8 * 3)).setTransferMode(AudioTrack.MODE_STREAM).build() } catch (e: UnsupportedOperationException) { Log.w("Swapnaut", "Sound", e); return }
        val out = FloatArray(N * 2); val voices = ArrayList<Voice>(); val q = DoubleArray(4); val back = DoubleArray(4); val d = DoubleArray(3); var loud = 0f; var under = 1f; var at = 0L; var plays = false; val wet = FloatArray(N); val echo = FloatArray(MASK + 1); var spot = 0; var soft = 0f; val taps = DoubleArray(3)
        while (!over || loud > .001f) {
            val to = if (over || still) 0f else level; if (to == 0f && loud < .001f) { if (plays) { t.pause(); t.flush(); plays = false }; voices.clear(); new.clear(); loud = 0f; Thread.sleep(30); continue }
            if (!plays) { t.play(); plays = true }
            while (true) voices.add(new.poll() ?: break); while (voices.size > MOST) voices.removeAt(0); synchronized(head) { head.copyInto(q) }; back[0] = -q[0]; back[1] = -q[1]; back[2] = -q[2]; back[3] = q[3]; out.fill(0f)
            for (b in loops) { val p = b ?: continue; val len = p.at.size / 2; for (i in 0 until N) { val k = ((at + i) % len).toInt() * 2; out[2 * i] += p.at[k] / 32768f * under; out[2 * i + 1] += p.at[k + 1] / 32768f * under } }; under += (bed - under) * .012f
            at += N
            wet.fill(0f)
            for (v in voices) {
                if (v.on > 0) synchronized(places) { v.x = places[v.on][0]; v.y = places[v.on][1]; v.z = places[v.on][2] }
                Quat.rotate(back, v.x, v.y, v.z, d); val far = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]) + 1e-6; val behind = max(0.0, d[2] / far).toFloat(); val high = asin((d[1] / far).coerceIn(-1.0, 1.0)); val a = v.pcm.at; val end = a.size - 2
                val gain = LOUD * v.loud * min(1.0, v.near / max(far, .1)).toFloat() * (1 - .45f * v.hid); val clear = (exp(-far / 45).toFloat() * (1 - .72f * v.hid) * (1 - .30f * behind)).coerceIn(.03f, 1f); val answer = gain * (.10f + .40f * min(1.0, far / 25).toFloat())
                for (e in 0..1) {
                    val o = v.ear[e]; val at = acos((d[0] / far * (if (e == 0) -1 else 1)).coerceIn(-1.0, 1.0)); val shadow = (1.05 + .95 * cos(at * 1.2)).toFloat(); val b0 = (BETA + shadow * FAST) / (BETA + FAST); val b1 = (BETA - shadow * FAST) / (BETA + FAST); val late = (HEAD * (if (at < PI / 2) 1 - cos(at) else 1 + at - PI / 2)).toFloat()
                    if (v.fresh) { o.gain = gain; o.late = late; o.clear = clear; o.b0 = b0; o.b1 = b1 }
                    for (t in 0..2) taps[t] = FOLD[t] * cos(at / 2) * sin(BEND[t] * (PI / 2 - high)) + BASE[t]
                    val dg = (gain - o.gain) / N; val dl = (late - o.late) / N; val dc = (clear - o.clear) / N; val d0 = (b0 - o.b0) / N; val d1 = (b1 - o.b1) / N; var g = o.gain; var l = o.late; var c = o.clear; var c0 = o.b0; var c1 = o.b1; var p = v.pos
                    fun s(q: Double): Float { if (q < 0 || q >= end) return 0f; val j = q.toInt(); val f = (q - j).toFloat(); return a[j] * (1 - f) + a[j + 1] * f }
                    for (i in 0 until N) {
                        val q = p - l * v.speed; val x = (s(q) + .28f * s(q - taps[0] * v.speed) - .34f * s(q - taps[1] * v.speed) + .20f * s(q - taps[2] * v.speed)) / 32768f
                        o.dull += (x - o.dull) * c; val y = c0 * o.dull + c1 * o.x1 - A1 * o.y1; o.x1 = o.dull; o.y1 = y; out[2 * i + e] += y * g; wet[i] += o.dull * answer * .5f; g += dg; l += dl; c += dc; c0 += d0; c1 += d1; p += v.speed
                    }
                    o.gain = gain; o.late = late; o.clear = clear; o.b0 = b0; o.b1 = b1
                }
                v.fresh = false; v.pos += N * v.speed.toDouble()
            }
            // The forest answers: from trunks near and far, each time duller
            for (i in 0 until N) {
                fun was(ms: Int) = echo[(spot - ms * (RATE / 1000)) and MASK]
                soft += (wet[i] + .20f * was(263) - soft) * .30f; echo[spot and MASK] = soft; for (t in 0..3) { out[2 * i] += was(LEFT[t]) * BACK[t]; out[2 * i + 1] += was(RIGHT[t]) * BACK[t] }; spot++
            }
            voices.removeAll { it.pos > it.pcm.at.size + 96 }
            // Never too loud: bent softly instead of cut
            for (i in out.indices) { loud += (to - loud) * SOFT; val x = out[i] * loud; out[i] = if (abs(x) < .6f) x else (if (x < 0) -1 else 1) * (.6f + .39f * (1 - exp(-(abs(x) - .6f) / .39f))) }
            if (t.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING) < 0) break
        }
        try { t.stop() } catch (_: IllegalStateException) { }; t.release()
    }
    private companion object { const val RATE = 48000; const val N = 512; const val MOST = 18; const val HEAD = 12.24; const val BETA = 7840f; const val FAST = 96000f; const val A1 = (BETA - FAST) / (BETA + FAST); const val MASK = 16383; const val LOUD = .55f; const val SOFT = (1 / (RATE * 2 * .6 / 3)).toFloat()
        val FOLD = doubleArrayOf(1.0, 5.0, 5.0); val BASE = doubleArrayOf(2.0, 4.0, 7.0); val BEND = doubleArrayOf(1.0, .5, .5); val LEFT = intArrayOf(53, 97, 171, 263); val RIGHT = intArrayOf(61, 113, 157, 241); val BACK = floatArrayOf(.55f, .40f, .28f, .20f) }
}
