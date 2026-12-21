package ca.saboor.larpdot.service

import android.os.Build
import android.view.MotionEvent
import androidx.compose.ui.geometry.Offset

/** Screen-space displacement of the finger that started this window's gesture. */
internal class IslandTouchPointer {
    var id = MotionEvent.INVALID_POINTER_ID
        private set
    private var deviceId = 0
    private var origin = Offset.Zero
    var delta = Offset.Zero
        private set

    fun canResume(event: MotionEvent, slop: Float): Boolean =
        deviceId == event.deviceId && (Offset(event.rawX, event.rawY) - (origin + delta)).getDistance() <= slop

    fun start(event: MotionEvent) {
        deviceId = event.deviceId
        id = event.getPointerId(0)
        origin = Offset(event.rawX, event.rawY)
        delta = Offset.Zero
    }

    fun sample(event: MotionEvent) {
        val index = event.findPointerIndex(id)
        if (index >= 0) delta = event.screenPosition(index) - origin
    }

    /** If the active finger lifts, carry its displacement across to a remaining finger. */
    fun handOff(event: MotionEvent): Boolean {
        val lifted = event.actionIndex
        if (event.getPointerId(lifted) != id || event.pointerCount < 2) return false
        val next = if (lifted == 0) 1 else 0
        id = event.getPointerId(next)
        origin = event.screenPosition(next) - delta
        return true
    }

    private fun MotionEvent.screenPosition(index: Int): Offset = when {
        index == 0 -> Offset(rawX, rawY)
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q -> Offset(getRawX(index), getRawY(index))
        else -> Offset(rawX + (getX(index) - x), rawY + (getY(index) - y))
    }
}
