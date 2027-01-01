package io.github.kashyapdevansh.swapnaut

import android.annotation.SuppressLint
import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlin.math.abs

/** Speaking in place of typing. Only services that have the language on the phone may listen, so no voice goes anywhere. We record
 *  ourselves and hand the sound over: on the OPPO K13 the service itself gets nothing from the microphone (30 December 2026).
 *  Main thread. out: what was said; or null and what to tell the user. test: a recording to take in place of the microphone. */
class Ear(private val activity: Activity, private val test: File? = null, private val out: (String?, Int) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var ear: SpeechRecognizer? = null; private var sound: Sound? = null
    /** Which attempt this is: answers to an older one say nothing. hears: it has begun to listen. */
    private var attempt = 0; private var hears = false
    val busy get() = ear != null

    /** Null: the one Android names as its own; then Google's, if it's another. */
    private fun services(): List<ComponentName?> {
        val own = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && SpeechRecognizer.isOnDeviceRecognitionAvailable(activity)
        val google = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) null else activity.packageManager.queryIntentServices(Intent(RecognitionService.SERVICE_INTERFACE), 0).firstOrNull { it.serviceInfo.packageName == "com.google.android.tts" }?.serviceInfo
        return (if (own) listOf(null) else emptyList()) + listOfNotNull(google?.let { ComponentName(it.packageName, it.name) })
    }
    val possible get() = services().isNotEmpty()

    fun listen(hindi: Boolean) = next(hindi, services(), 0, 0)
    /** That's all you say: now write it. */
    fun stop() { if (hears) { sound?.stop(); ear?.stopListening() } else end() }
    fun end() { attempt++; hears = false; sound?.stop(); sound = null; ear?.destroy(); ear = null }
    private fun say(text: String?, why: Int = 0) { end(); out(text, why) }

    private fun next(hindi: Boolean, all: List<ComponentName?>, n: Int, again: Int) {
        end(); val mine = attempt
        if (n >= all.size || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return say(null, if (all.isEmpty()) R.string.voice_none else R.string.voice_not)
        val e = all[n]?.let { SpeechRecognizer.createSpeechRecognizer(activity, it) } ?: SpeechRecognizer.createOnDeviceSpeechRecognizer(activity); ear = e
        val want = if (hindi) "hi-IN" else "en-IN"
        val how = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, want).putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true).putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        fun on() { if (mine == attempt) next(hindi, all, n + 1, 0) }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return start(e, how, mine, ::on)
        var told = false      // (some say it twice)
        main.postDelayed({ if (mine == attempt && !told) { Tests.note(TAG, "voice: $n no answer"); on() } }, 4000)
        e.checkRecognitionSupport(how, activity.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(s: RecognitionSupport) {
                if (told || mine != attempt) return
                told = true
                fun best(l: List<String>) = l.firstOrNull { it.equals(want, true) } ?: l.firstOrNull { it.startsWith(want.take(2), true) }
                val have = best(s.installedOnDeviceLanguages); val soon = best(s.pendingOnDeviceLanguages); val could = best(s.supportedOnDeviceLanguages)
                Tests.note(TAG, "voice: $n has $have could $could soon $soon")
                if (have != null) start(e, how.putExtra(RecognizerIntent.EXTRA_LANGUAGE, have), mine, ::on)
                else if (soon != null || could != null) { if (soon == null) e.triggerModelDownload(how.putExtra(RecognizerIntent.EXTRA_LANGUAGE, could)); ear = null; main.postDelayed({ e.destroy() }, 5000); say(null, R.string.voice_load) }
                else on()
            }
            override fun onError(code: Int) {
                if (told || mine != attempt) return
                told = true; Tests.note(TAG, "voice: $n can't say ($code)")
                // (just woken it may not know yet)
                if (again < 2) main.postDelayed({ if (mine == attempt) next(hindi, all, n, again + 1) }, 500) else on()
            }
        })
    }

    private fun start(e: SpeechRecognizer, how: Intent, mine: Int, on: () -> Unit) {
        hears = true; if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) sound = Sound(test, how) { if (mine == attempt) { Tests.note(TAG, "voice: you stopped"); ear?.stopListening() } }
        e.setRecognitionListener(object : RecognitionListener {
            // (with our own sound the last answer may be empty: then what came before it counts)
            private var done = ""; private var now = ""
            private fun text(r: Bundle?) = r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
            private fun finish(last: String) {
                val t = last.ifEmpty { "$done $now".trim() }; Tests.note(TAG, "voice: ${t.length} letters (last ${last.length}, before ${done.length} + ${now.length})${if (test != null) ": $t" else ""}, loudest ${sound?.loudest}")
                if (t.isEmpty()) say(null, R.string.voice_not) else say(t)
            }
            override fun onPartialResults(r: Bundle?) { if (mine == attempt) text(r).let { if (it.isNotEmpty()) now = it } }
            override fun onSegmentResults(r: Bundle) { if (mine == attempt) { done = "$done ${text(r).ifEmpty { now }}".trim(); now = "" } }
            override fun onEndOfSegmentedSession() { if (mine == attempt) finish("") }
            override fun onResults(r: Bundle?) { if (mine == attempt) finish(text(r)) }
            override fun onError(code: Int) {
                if (mine != attempt) return
                Tests.note(TAG, "voice: error $code, loudest ${sound?.loudest}")
                if (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) finish("") else on()
            }
            override fun onReadyForSpeech(b: Bundle?) { Tests.note(TAG, "voice: ready") }
            override fun onBeginningOfSpeech() { Tests.note(TAG, "voice: speech") }
            override fun onRmsChanged(v: Float) = Unit
            override fun onBufferReceived(b: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(t: Int, b: Bundle?) = Unit
        })
        e.startListening(how); sound?.start()
    }

    /** The microphone, into a pipe the service reads from. Kept nowhere. quiet: you spoke, and have stopped. */
    @SuppressLint("InlinedApi")      // (only made from Android 13 on)
    private class Sound(private val file: File?, how: Intent, private val quiet: () -> Unit) {
        private val pipe = ParcelFileDescriptor.createPipe(); @Volatile private var going = true; @Volatile var loudest = 0; private set
        init {
            how.putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, pipe[0]).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT).putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, RATE)
        }
        fun stop() { going = false }
        fun start() = Thread({ run() }, "ear").start()
        @SuppressLint("MissingPermission")
        private fun run() {
            val mic = if (file == null) AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(4 * PART, AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT))) else null
            val from: InputStream? = file?.inputStream(); val part = ByteArray(PART); var still = 0; var spoke = 0; var floor = 400; var told = false; val end = System.nanoTime() + LONGEST
            try {
                if (mic != null) { if (mic.state != AudioRecord.STATE_INITIALIZED) { Log.w(TAG, "voice: no microphone"); return }; mic.startRecording() }
                ParcelFileDescriptor.AutoCloseOutputStream(pipe[1]).use { to ->
                    while (going && System.nanoTime() < end) {
                        var n = mic?.read(part, 0, PART) ?: from!!.read(part)
                        if (mic == null) { Thread.sleep(50); if (n <= 0) { part.fill(0); n = PART } } else if (n <= 0) break
                        to.write(part, 0, n)
                        var top = 0; for (i in 0 until n - 1 step 2) top = maxOf(top, abs((part[i + 1].toInt() shl 8) or (part[i].toInt() and 255)))
                        loudest = maxOf(loudest, top)
                        // (what's always there isn't speech: a fan, the street)
                        if (top < floor) floor = maxOf(top, 200) else floor += 4
                        if (top > 3 * floor) { spoke++; still = 0 } else still++
                        if (!told && spoke >= 4 && still >= ENOUGH) { told = true; break }
                    }
                }
                if (told) Handler(Looper.getMainLooper()).post(quiet)
            } catch (_: IOException) { /* the service has heard enough */ } catch (e: RuntimeException) { Log.w(TAG, "voice: microphone (${e.javaClass.simpleName})") }
            finally { mic?.release(); from?.close(); try { pipe[1].close() } catch (_: IOException) { }; try { pipe[0].close() } catch (_: IOException) { } }
        }
    }

    private companion object {
        const val TAG = "Swapnaut"; const val RATE = 16000
        /** A twentieth of a second; so many of them quiet mean you've finished. */
        const val PART = RATE / 20 * 2; const val ENOUGH = 30; const val LONGEST = 30_000_000_000L
    }
}
