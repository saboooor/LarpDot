package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import kotlinx.coroutines.Dispatchers

/** Read non-rendering overlay state and registered side effects without a window or service. */
internal class OverlayTestComposition : AutoCloseable {
    private val recomposer = Recomposer(Dispatchers.Main)
    private val applier = object : AbstractApplier<Unit>(Unit) {
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
    private val composition = Composition(applier, recomposer)

    fun setContent(content: @Composable () -> Unit) = composition.setContent(content)

    override fun close() {
        composition.dispose()
        recomposer.cancel()
    }
}
