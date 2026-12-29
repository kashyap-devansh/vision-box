package io.github.kashyapdevansh.swapnaut.render

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager

/** A short buzz: you feel that a pinch counted. */
class Tick(context: Context) {
    private val v: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        else @Suppress("DEPRECATION") context.getSystemService(Vibrator::class.java)
    private val short = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK) else VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE)
    private val heavy = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK) else VibrationEffect.createOneShot(35, VibrationEffect.DEFAULT_AMPLITUDE)
    private val light = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK) else VibrationEffect.createOneShot(6, VibrationEffect.DEFAULT_AMPLITUDE)
    /** As in the settings: 0 not at all, 1 soft, 2 as usual, 3 strong. */
    @Volatile var strength = 2
    fun thud() { if (strength > 0) v?.vibrate(if (strength == 1) short else heavy) }
    fun buzz() { if (strength > 0) v?.vibrate(when (strength) { 1 -> light; 2 -> short; else -> heavy }) }
}
