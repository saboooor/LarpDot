package ca.saboor.larpdot.ui.overlay

import android.media.AudioAttributes
import android.os.Build
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.View

private const val MIN_RAMP_MS = 40L

internal class HoldWaveform(val timings: LongArray, val amplitudes: IntArray)

internal fun holdWaveform(durationMs: Long, amplitudeControl: Boolean): HoldWaveform {
    require(durationMs >= MIN_RAMP_MS)
    if (amplitudeControl) {
        val steps = (durationMs / 12).toInt().coerceAtLeast(2)
        return HoldWaveform(
            LongArray(steps) { i -> durationMs * (i + 1) / steps - durationMs * i / steps },
            IntArray(steps) { 18 + 78 * it / (steps - 1) },
        )
    }
    // Place the first pulse at touch-down and end the strongest pulse at the hold threshold.
    val firstPulse = 3L
    val lastPulse = 10L
    val intervals = kotlin.math.ceil((durationMs - lastPulse) / 55.0).toInt()
    val timings = LongArray(intervals * 2 + 1)
    val amplitudes = IntArray(timings.size)
    fun start(i: Int) = (durationMs - lastPulse) * i / intervals
    for (i in 0..intervals) {
        val pulse = firstPulse + (lastPulse - firstPulse) * i / intervals
        timings[2 * i] = pulse
        amplitudes[2 * i] = VibrationEffect.DEFAULT_AMPLITUDE
        if (i < intervals) timings[2 * i + 1] = start(i + 1) - start(i) - pulse
    }
    return HoldWaveform(timings, amplitudes)
}

/** Start on down. The caller stops the effect on up, drag, or gesture cancellation. */
@Suppress("DEPRECATION")
internal fun View.startPlayfulHold(deadlineMs: Long): (() -> Unit)? {
    if (!isAttachedToWindow || !isHapticFeedbackEnabled) return null
    val motor = try {
        val vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else context.getSystemService(Vibrator::class.java)
        if (vibrator == null || !vibrator.hasVibrator()) return null
        if (Build.VERSION.SDK_INT < 33 && Settings.System.getInt(
                context.contentResolver, Settings.System.HAPTIC_FEEDBACK_ENABLED, 1,
            ) == 0
        ) return null

        val amplitudeControl = vibrator.hasAmplitudeControl()
        val remaining = deadlineMs - SystemClock.uptimeMillis()
        if (remaining < MIN_RAMP_MS) return null
        val wave = holdWaveform(remaining, amplitudeControl)
        val effect = VibrationEffect.createWaveform(wave.timings, wave.amplitudes, -1)
        if (Build.VERSION.SDK_INT >= 33) {
            vibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH))
        } else {
            vibrator.vibrate(effect, AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
        }
        vibrator
    } catch (_: RuntimeException) {
        // Leave the usual tap or hold confirmation available if the motor is unavailable.
        return null
    }
    return { runCatching { motor.cancel() } }
}
