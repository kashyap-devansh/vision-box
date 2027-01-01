package io.github.kashyapdevansh.swapnaut

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.ContactsContract
import android.provider.Settings
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import io.github.kashyapdevansh.swapnaut.core.Call
import java.io.IOException
import java.util.Locale
import java.util.concurrent.Executors

/** Phone calls while the box is on: what the phone says about them, and answering and ending them. Main thread. Nothing of it is kept, and no name or number is logged. */
class Calls(private val activity: Activity, private val vr: Boolean, private val hush: Hush, private val out: Out) {
    interface Out {
        fun call(s: Call.State, name: String?, number: String?)
        fun face(b: Bitmap?)
        fun voice(muted: Boolean)
        /** The phone didn't do it. */
        fun not(why: Int)
    }
    private val telecom = activity.getSystemService(TelecomManager::class.java); private val audio = activity.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper()); private val finder = Executors.newSingleThreadExecutor()
    private var listening = false; private var state = Call.State.NONE; private var number: String? = null
    private var answered = false; private var loud = false; private var muted = false; private var ring: Ringtone? = null; private var rung = false
    val on get() = listening
    /** Is our room what's on the screen? */
    var front = false
        set(v) { val was = field; field = v; if (v && !was && SystemClock.elapsedRealtime() < homing) Tests.note(TAG, "call: in the room again") else if (!v && was) main.postDelayed(::back, 300) }
    /** Until then the phone's own call screen may come before ours because of what was pressed here, and we go back. Later it's the user who wants it. */
    private var homing = 0L
    val allowed get() = allowed(activity)

    private val ear = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            // (it comes twice, once without the number: that's no reason to forget it)
            @Suppress("DEPRECATION") val n = i.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)?.takeIf { it.isNotBlank() }
            when (i.getStringExtra(TelephonyManager.EXTRA_STATE)) {
                TelephonyManager.EXTRA_STATE_RINGING -> now(Call.State.RINGING, n)
                TelephonyManager.EXTRA_STATE_OFFHOOK -> now(Call.State.TALKING, n)
                TelephonyManager.EXTRA_STATE_IDLE -> now(Call.State.NONE, null)
            }
        }
    }
    fun start() {
        if (listening || !allowed) return
        listening = true; val f = IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        // (only Android itself may send this one)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) activity.registerReceiver(ear, f, Context.RECEIVER_EXPORTED) else activity.registerReceiver(ear, f)
    }
    fun end() {
        if (listening) { listening = false; activity.unregisterReceiver(ear) }
        main.removeCallbacksAndMessages(null); homing = 0; dot(false); still(); quiet(); if (state != Call.State.NONE) { state = Call.State.NONE; out.call(state, null, null) }
    }

    /** For good. */
    fun close() { finder.shutdownNow() }

    private fun now(s: Call.State, n: String?) {
        val was = state; state = s
        if (s != was) Tests.note(TAG, "call: $s front $front")
        if (s == Call.State.NONE) { number = null; answered = false; dialled = null; quiet() }
        if (s != was) { if (s == Call.State.RINGING) { dialled = null; answered = false; rung = false; main.postDelayed({ sound(null) }, 900) } else still(); if (s == Call.State.RINGING || made) out.face(null); out.call(s, dialled?.second, dialled?.first); if (s == Call.State.TALKING) { out.voice(audio.isMicrophoneMute); dialled?.first?.let { number = it; who(it) } } }
        if (n != null && n != number && !made) { number = n; if (s == Call.State.RINGING) sound(n); who(n) }
        if (s == Call.State.TALKING && was != s && answered) { home(6000); for (wait in longArrayOf(200, 600, 1200, 2000, 3200, 5000)) main.postDelayed(::back, wait); for (wait in longArrayOf(700, 2000)) main.postDelayed({ if (state == Call.State.TALKING) speak() }, wait) }
    }
    /** The name from the contacts; else the number. */
    private fun who(n: String) {
        out.call(state, null, PhoneNumberUtils.formatNumber(n, Locale.getDefault().country) ?: n)
        if (activity.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return
        val all = activity.applicationContext.contentResolver
        if (!finder.isShutdown) finder.execute {
            val name = try { all.query(Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(n)), arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME, ContactsContract.PhoneLookup.PHOTO_URI), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) to it.getString(1) else null } }
                catch (e: RuntimeException) { Log.w(TAG, "call: no name (${e.javaClass.simpleName})"); null }
            if (name == null) return@execute
            main.post { if (number == n && state != Call.State.NONE) out.call(state, name.first, null) }
            val face = try { name.second?.let { u -> all.openInputStream(Uri.parse(u))?.use(BitmapFactory::decodeStream) } } catch (e: IOException) { null } catch (e: RuntimeException) { null }
            if (face != null) main.post { if (number == n && state != Call.State.NONE) out.face(face) }
        }
    }

    /** False: the phone doesn't let us. (No other way for an app that isn't the phone app itself) */
    @Suppress("DEPRECATION")
    fun press(b: Call.Button): Boolean {
        if (b == Call.Button.MUTE) { mute(); return true }
        if (b == Call.Button.DECLINE) still()
        if (activity.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) return false
        return try {
            if (b == Call.Button.ANSWER) { answered = true; home(10_000); telecom.acceptRingingCall(); true } else telecom.endCall().also { Tests.note(TAG, "call: $b $it") }
        } catch (e: SecurityException) { Log.w(TAG, "call: $b", e); false }
    }

    /** Calls somebody. 0: it's on its way; else what to tell the user. */
    @SuppressLint("MissingPermission")
    fun place(to: String, name: String?, sim: Int): Int = start(to, name, sim).also { if (it != 0) Tests.note(TAG, "call: not made, ${activity.resources.getResourceEntryName(it)}") }
    /** The SIMs to choose from, by their names; empty: there's nothing to choose. (Asking telecom for the names would need one more permission) */
    @SuppressLint("MissingPermission")
    fun sims(): List<String> = try {
        if (!allowed || telecom.getDefaultOutgoingPhoneAccount("tel") != null) emptyList()
        else {
            val cards = try { activity.getSystemService(SubscriptionManager::class.java).activeSubscriptionInfoList.orEmpty() } catch (e: RuntimeException) { Log.w(TAG, "call: SIMs without names (${e.javaClass.simpleName})"); emptyList() }
            val all = accounts().map { h -> cards.firstOrNull { it.subscriptionId == number(h) }?.displayName?.toString().orEmpty().trim() }
            if (all.size < 2) emptyList() else all.mapIndexed { i, n -> if (n.isEmpty()) "SIM ${i + 1}" else if (all.count { it == n } > 1) "${i + 1}: $n" else n }
        }
    } catch (e: RuntimeException) { Log.w(TAG, "call: no SIMs (${e.javaClass.simpleName})"); emptyList() }
    @SuppressLint("MissingPermission")
    private fun number(h: PhoneAccountHandle) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) activity.getSystemService(TelephonyManager::class.java).getSubscriptionId(h) else h.id.toIntOrNull() ?: -1
    // (as they lie in the phone: it lists them as it likes)
    @SuppressLint("MissingPermission")
    private fun accounts() = telecom.callCapablePhoneAccounts.filter { it.componentName.packageName == "com.android.phone" }.sortedBy { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) SubscriptionManager.getSlotIndex(number(it)) else number(it) }.take(2)
    @SuppressLint("MissingPermission")
    private fun start(to: String, name: String?, sim: Int): Int {
        if (!listening) return R.string.dial_off
        if (state != Call.State.NONE) return R.string.dial_not
        if (activity.checkSelfPermission(Manifest.permission.CALL_PHONE) != PackageManager.PERMISSION_GRANTED) return R.string.call_in_hand
        return try {
            // (those only the phone's own app may call)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && activity.getSystemService(TelephonyManager::class.java).isEmergencyNumber(to)) return R.string.dial_emergency
            // With two SIMs and none of them chosen the phone would ask, on a screen nobody can touch now
            val by = if (sim >= 0) accounts().getOrNull(sim) else null
            if (vr && by == null && telecom.getDefaultOutgoingPhoneAccount("tel") == null && telecom.callCapablePhoneAccounts.size > 1) return R.string.dial_sim
            // (as after answering: the phone's own screen comes before ours, and we come back)
            answered = true; dialled = to to name; home(10_000)
            telecom.placeCall(Uri.fromParts("tel", to, null), Bundle().apply { if (by != null) putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, by); if (vr && !ears) putBoolean(TelecomManager.EXTRA_START_CALL_WITH_SPEAKERPHONE, true) }); Tests.note(TAG, "call: placed")
            main.postDelayed({ if (state == Call.State.NONE && dialled != null) { dialled = null; answered = false; Tests.note(TAG, "call: never began"); back(); out.not(R.string.dial_not) } }, 10_000); 0
        } catch (e: RuntimeException) { answered = false; dialled = null; Log.w(TAG, "call: not placed (${e.javaClass.simpleName})"); R.string.dial_not }
    }
    /** Did the user make this call? */
    val made get() = dialled != null
    /** Are there earphones? */
    private val ears get() = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { it.type in EARS }
    private var dialled: Pair<String, String?>? = null

    private var dot: View? = null
    /** One see-through dot over everything. With it Android counts us as on the screen, and we may come back. */
    @SuppressLint("InlinedApi")
    private fun dot(on: Boolean) {
        val w = activity.applicationContext.getSystemService(WindowManager::class.java)
        try {
            if (!on) dot?.let { dot = null; w.removeViewImmediate(it) }
            else if (dot == null && Settings.canDrawOverlays(activity)) View(activity.applicationContext).let { v ->
                w.addView(v, WindowManager.LayoutParams(1, 1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }); dot = v }
        } catch (e: RuntimeException) { Log.w(TAG, "call: no dot (${e.javaClass.simpleName})") }
    }
    private fun come(start: Boolean) = try {
        if (start) activity.startActivity(Intent(activity, activity.javaClass).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        else activity.getSystemService(ActivityManager::class.java).appTasks.firstOrNull { it.taskInfo?.topActivity?.className == activity.javaClass.name }?.moveToFront()
    } catch (e: RuntimeException) { Log.w(TAG, "call: no way back", e) }
    /** (test over the cable, without a call: which way back does this phone allow? 1, 2: as we are; 3, 4: with the dot) */
    fun testBack(way: Int) {
        main.postDelayed({ if (way > 2) dot(true); main.postDelayed({ Tests.note(TAG, "back: way $way, before $front, may ${Settings.canDrawOverlays(activity)}, dot ${dot != null}"); come(way % 2 == 0)
            main.postDelayed({ Tests.note(TAG, "back: way $way, after $front"); dot(false) }, 1500) }, 600) }, 6000)
    }
    /** The phone's own call screen may have come before ours. Only after a call answered or made here. Android lets us only if the user
     *  has allowed "display over other apps" (seen on the K13: "Background activity launch blocked"). */
    private fun back() {
        if (front || SystemClock.elapsedRealtime() > homing || state == Call.State.NONE && dialled == null) return
        dot(true); tries++
        Tests.note(TAG, "call: back to the room, try $tries, may ${Settings.canDrawOverlays(activity)}, dot ${dot != null}"); come(tries % 2 == 0)
    }
    private var tries = 0
    /** From here on the phone's call screen may come: be ready to go back, and afterwards take the dot away. */
    private fun home(ms: Long) {
        homing = SystemClock.elapsedRealtime() + ms; tries = 0; dot(true)
        main.postDelayed({ if (SystemClock.elapsedRealtime() >= homing) dot(false) }, ms + 100)
    }
    /** In the box nobody can hold the phone to the ear: the loudspeaker, unless there are earphones. */
    @Suppress("DEPRECATION")
    private fun speak() {
        if (!vr || ears) return
        if (!audio.isSpeakerphoneOn) { audio.isSpeakerphoneOn = true; loud = true }
        main.postDelayed({ Tests.note(TAG, "call: loud ${audio.isSpeakerphoneOn} mode ${audio.mode}") }, 500)
    }
    @Suppress("DEPRECATION")
    private fun quiet() { if (loud) { loud = false; audio.isSpeakerphoneOn = false }; if (muted) { muted = false; audio.isMicrophoneMute = false } }
    /** Asks the phone, then looks whether it did it: not every phone lets an app. */
    private fun mute() {
        val want = !audio.isMicrophoneMute; audio.isMicrophoneMute = want; muted = want
        main.postDelayed({ if (state == Call.State.TALKING) { val did = audio.isMicrophoneMute == want; Tests.note(TAG, "call: mute $want did $did"); out.voice(audio.isMicrophoneMute); if (!did) out.not(R.string.call_voice_not) } }, 250)
    }

    /** With the phone's own banner its ringing is gone too: then we ring, with the user's own tone, unless the phone is silent. */
    private fun sound(from: String?) {
        if (rung || state != Call.State.RINGING || !hush.active || !hush.rings) return
        rung = true; if (from != null && hush.passes(from)) { Tests.note(TAG, "call: the phone rings itself"); return }
        ring = try { RingtoneManager.getRingtone(activity, RingtoneManager.getActualDefaultRingtoneUri(activity, RingtoneManager.TYPE_RINGTONE) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)) } catch (e: RuntimeException) { Log.w(TAG, "call: no tone (${e.javaClass.simpleName})"); null }
        // (as music: ringing is what the phone holds back now)
        ring?.run { audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(); isLooping = true; volume = 0.7f; play() }
        Tests.note(TAG, "call: rings ${ring != null}")
    }
    private fun still() { ring?.stop(); ring = null }

    companion object {
        private const val TAG = "Swapnaut"
        /** What it can't do without; and what it needs to show who it is. */
        private val MUST = arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.READ_PHONE_STATE)
        val NEEDS = MUST + arrayOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_CONTACTS)
        private val EARS = setOf(AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_BLUETOOTH_SCO, AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID) + if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setOf(AudioDeviceInfo.TYPE_BLE_HEADSET) else emptySet()
        fun allowed(c: Context) = MUST.all { c.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        fun possible(c: Context) = c.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
    }
}
