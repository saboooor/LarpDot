@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.ui.components.LocalFloatingNavigationPadding
import ca.saboor.larpdot.ui.components.withFloatingNavigationPadding
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion
import kotlin.math.roundToInt

@Composable
internal fun IslandPreviewSettingsList(
    preview: (@Composable (showHiddenElements: Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(12.dp),
    allowHiddenElements: Boolean = false,
    expandPreviewForTour: Boolean = false,
    previewControls: (@Composable () -> Unit)? = null,
    previewInitiallyCollapsed: Boolean = false,
    content: LazyListScope.() -> Unit,
) {
    val navigationPadding = LocalFloatingNavigationPadding.current
    Column(modifier.fillMaxSize()) {
        if (preview != null) {
            var collapsed by rememberSaveable { mutableStateOf(previewInitiallyCollapsed) }
            var showHiddenElements by rememberSaveable { mutableStateOf(false) }
            val previewState = rememberSaveableStateHolder()
            val expanded = !collapsed || expandPreviewForTour
            FlowRow(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(shapes = ButtonDefaults.shapes(), onClick = { collapsed = expanded }, enabled = !expandPreviewForTour) {
                    Icon(
                        if (expanded) LarpIcons.KeyboardArrowUp else LarpIcons.KeyboardArrowDown,
                        contentDescription = null,
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (expanded) "Hide preview" else "Show preview")
                }
                if (expanded && allowHiddenElements) {
                    Row(
                        modifier = Modifier.toggleable(
                            value = showHiddenElements,
                            role = Role.Switch,
                            onValueChange = { showHiddenElements = it },
                        ).padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        Text(
                            "Show hidden elements",
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Switch(checked = showHiddenElements, onCheckedChange = null)
                    }
                }
            }
            AnimatedVisibility(visible = expanded, enter = LarpMotion.reveal, exit = LarpMotion.conceal) {
                Layout(
                    modifier = Modifier.fillMaxWidth().clipToBounds(),
                    content = {
                        if (previewControls != null) {
                            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp)) {
                                previewControls()
                            }
                        }
                        Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                            previewState.SaveableStateProvider("preview") { preview(showHiddenElements) }
                        }
                    },
                ) { measurables, constraints ->
                    val controls = if (previewControls != null) {
                        measurables.first().measure(constraints.copy(minHeight = 0))
                    } else null
                    val controlsHeight = controls?.height ?: 0
                    val panel = measurables.last().measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
                    // Reserve room for the controls above the floating navigation bar.
                    val availableHeight = (constraints.maxHeight - controlsHeight - navigationPadding.roundToPx()).coerceAtLeast(0)
                    val height = minOf(panel.height, availableHeight / 2)
                    val scale = height.toFloat() / panel.height.coerceAtLeast(1)
                    val left = ((panel.width - panel.width * scale) / 2).roundToInt()
                    layout(panel.width, controlsHeight + height) {
                        controls?.placeRelative(0, 0)
                        panel.placeWithLayer(left, controlsHeight) {
                            transformOrigin = TransformOrigin(0f, 0f)
                            scaleX = scale
                            scaleY = scale
                        }
                    }
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().clipToBounds(),
            state = state,
            contentPadding = contentPadding.withFloatingNavigationPadding(),
            verticalArrangement = verticalArrangement,
            content = content,
        )
    }
}
