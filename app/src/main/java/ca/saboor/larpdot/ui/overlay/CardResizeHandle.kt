package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp

@Composable
internal fun CardResizeHandle(
    modifier: Modifier, current: Float, limit: Float, inverted: Boolean,
    onDrag: (Float) -> Unit, onCommit: (Float) -> Unit,
) {
    val latest by rememberUpdatedState(current)
    val drag by rememberUpdatedState(onDrag)
    val commit by rememberUpdatedState(onCommit)
    val min = minOf(96f, limit)
    Box(modifier.size(72.dp, 22.dp).semantics {
        contentDescription = "Card height"
        progressBarRangeInfo = ProgressBarRangeInfo(current.coerceIn(min, limit), min..limit)
        setProgress { commit(it.coerceIn(min, limit)); true }
        customActions = listOf(CustomAccessibilityAction("Automatic height") { commit(0f); true })
    }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { commit(0f) }) }.pointerInput(limit, inverted) {
        var initial = 0f
        var height = 0f
        detectDragGesturesAfterLongPress(
            onDragStart = { initial = latest; height = latest },
            onDragEnd = { commit(height) },
            onDragCancel = { commit(initial) },
        ) { change, delta ->
            change.consume()
            height = (height + delta.y.toDp().value * if (inverted) -1 else 1).coerceIn(min, limit)
            drag(height)
        }
    }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(34.dp, 4.dp).background(Color.LightGray.copy(alpha = .75f), CircleShape))
    }
}
