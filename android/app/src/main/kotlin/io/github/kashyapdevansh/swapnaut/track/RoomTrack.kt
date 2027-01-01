package io.github.kashyapdevansh.swapnaut.track

import android.content.Context
import android.media.Image
import android.util.Log
import android.util.Size
import com.google.ar.core.CameraConfig
import com.google.ar.core.CameraConfigFilter
import com.google.ar.core.Config
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.SharedCamera
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.CameraNotAvailableException
import com.google.ar.core.exceptions.NotYetAvailableException
import com.google.ar.core.exceptions.UnavailableException
import io.github.kashyapdevansh.swapnaut.core.Pin
import java.util.EnumSet

/* Where the phone is in the room, from Google Play Services for AR (ARCore), all on the phone. It shares our camera: the room's picture
   stays ours. The camera's thread starts and ends it, the drawing thread asks it; one at a time. */
class RoomTrack private constructor(private val session: Session) {
    val camera: SharedCamera = session.sharedCamera
    private var going = false; private var over = false; private var named = false; private var seen = 0L; private var said = ""
    /** It broke off while it ran: from then on it only says that it doesn't know. Called once, on the drawing thread. */
    @Volatile var onBroken: () -> Unit = {}; private var broken = false
    private fun broke(e: Exception): Long { Log.w(TAG, "Tracking broke off", e); if (!broken) { broken = true; onBroken() }; return -1 }
    /** For the numbers: looks it gave, and ms each took. */
    var looks = 0L; private set
    var spent = 0.0; private set
    /** The hands have no picture of their own: they get this one. */
    @Volatile var lends = true
    val place = FloatArray(3); val turn = FloatArray(4); private val sensor = FloatArray(4)

    /** False: it refuses. */
    @Synchronized fun begin(): Boolean {
        if (over) return false; if (going) return true
        return try { session.resume(); going = true; true } catch (e: CameraNotAvailableException) { refused(e) } catch (e: RuntimeException) { refused(e) }
    }
    private fun refused(e: Exception): Boolean { Log.w(TAG, "No tracking", e); return false }
    /** Stands still; close() once the camera is closed too. */
    @Synchronized fun end() { if (over) return; over = true; try { if (going) session.pause() } catch (e: RuntimeException) { Log.w(TAG, e) }; going = false }
    private var closed = false
    @Synchronized fun close() { end(); if (!closed) { closed = true; session.close() } }

    /** On the drawing thread, every frame. texture: for its own picture, which nobody looks at. image: gets the small picture for the hands and its time by the camera's clock (the one on it is another), and has to close it.
     *  Gives back when its newest picture was taken (the camera's clock), if that's a new one; 0: nothing new; below 0: new, but it doesn't know where it is. */
    @Synchronized fun look(texture: Int, image: (Image, Long) -> Unit): Long {
        if (!going || over) return 0; if (broken) return -1
        val t0 = System.nanoTime()
        try {
            if (!named) { named = true; session.setCameraTextureName(texture) }
            val f = session.update(); val t = f.androidCameraTimestamp; if (t == seen || t == 0L) return 0
            if (seen == 0L) f.camera.imageIntrinsics.let { Log.i(TAG, "Small picture: focal ${it.focalLength.toList()} middle ${it.principalPoint.toList()} of ${it.imageDimensions.toList()}, clock off by ${(f.timestamp - t) / 1000} us") }
            seen = t; if (lends) try { image(f.acquireCameraImage(), t) } catch (e: NotYetAvailableException) { Log.v(TAG, "No small picture yet: $e") }
            val c = f.camera; val now = if (c.trackingState == TrackingState.TRACKING) "knows" else "${c.trackingState} ${c.trackingFailureReason}"
            if (now != said) { said = now; Log.i(TAG, "Room: $now") }
            if (c.trackingState != TrackingState.TRACKING) return -1
            c.pose.getTranslation(place, 0); f.androidSensorPose.getRotationQuaternion(sensor, 0); sensor.copyInto(turn)
            looks++; spent += (System.nanoTime() - t0) / 1e6; return t
        } catch (e: CameraNotAvailableException) { return broke(e) } catch (e: RuntimeException) { return broke(e) }
    }

    /** A point that stays where it is in the real room (x, y, z by the numbers of now), however it's understood later. Drawing thread, after look(). */
    @Synchronized fun pin(p: DoubleArray): Pin? {
        if (!going || over || broken) return null
        val a = try { session.createAnchor(Pose.makeTranslation(p[0].toFloat(), p[1].toFloat(), p[2].toFloat())) } catch (e: RuntimeException) { Log.w(TAG, "No pin", e); return null }
        val lock = this
        return object : Pin {
            private val f = FloatArray(3)
            override fun at(out: DoubleArray): Boolean = synchronized(lock) { if (over || a.trackingState != TrackingState.TRACKING) return false; a.pose.getTranslation(f, 0); for (i in 0..2) out[i] = f[i].toDouble(); return true }
            override fun drop() = synchronized(lock) { if (!over) a.detach() }
        }
    }

    companion object {
        private const val TAG = "Swapnaut"
        /** Null: this phone can't, or its part from the Play Store is missing. */
        fun make(context: Context, id: String, small: Size): RoomTrack? {
            val s = try { Session(context, EnumSet.of(Session.Feature.SHARED_CAMERA)) } catch (e: UnavailableException) { Log.w(TAG, "No tracking", e); return null } catch (e: RuntimeException) { Log.w(TAG, "No tracking", e); return null }
            try {
                val all = s.getSupportedCameraConfigs(CameraConfigFilter(s).setTargetFps(EnumSet.of(CameraConfig.TargetFps.TARGET_FPS_30)).setDepthSensorUsage(EnumSet.of(CameraConfig.DepthSensorUsage.DO_NOT_USE))).filter { it.cameraId == id }
                // (the hands want the same small picture as without it; its own large one as small as can be)
                val c = all.filter { it.imageSize == small }.minByOrNull { it.textureSize.width * it.textureSize.height }
                if (c == null) { Log.w(TAG, "No tracking: camera $id with $small not among its own: ${all.map { it.imageSize }}"); s.close(); return null }
                s.cameraConfig = c
                s.configure(Config(s).apply { planeFindingMode = Config.PlaneFindingMode.DISABLED; lightEstimationMode = Config.LightEstimationMode.DISABLED; updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE; focusMode = Config.FocusMode.AUTO; depthMode = Config.DepthMode.DISABLED; cloudAnchorMode = Config.CloudAnchorMode.DISABLED })
                Log.i(TAG, "Tracking: small ${c.imageSize}, own ${c.textureSize}"); return RoomTrack(s)
            } catch (e: RuntimeException) { Log.w(TAG, "No tracking", e); s.close(); return null }
        }
    }
}
