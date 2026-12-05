package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val SingleConnectedButtonShapes = ToggleButtonShapes(
    shape = CircleShape,
    pressedShape = RoundedCornerShape(12.dp),
    checkedShape = CircleShape,
)
private val ScrollableButtonPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
private val EqualButtonPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)

internal data class LarpButtonOption(
    val label: String,
    val checked: Boolean,
    val enabled: Boolean = true,
    val icon: ImageVector? = null,
    val fontFamily: FontFamily? = null,
    val onCheckedChange: (Boolean) -> Unit,
)

@Composable
internal fun <T> LarpOptionGroupRow(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onSelected: (T) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    titleStyle: TextStyle = MaterialTheme.typography.titleMedium,
    icon: ((T) -> ImageVector)? = null,
    enabled: Boolean = true,
    maxButtonsPerRow: Int = Int.MAX_VALUE,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = titleStyle)
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LarpConnectedButtons(
            options = options.map { option ->
                LarpButtonOption(
                    label = label(option),
                    checked = selected == option,
                    enabled = enabled,
                    icon = icon?.invoke(option),
                    onCheckedChange = { onSelected(option) },
                )
            },
            maxButtonsPerRow = maxButtonsPerRow,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun LarpConnectedButtons(
    options: List<LarpButtonOption>,
    modifier: Modifier = Modifier,
    singleSelection: Boolean = true,
    maxButtonsPerRow: Int = Int.MAX_VALUE,
    scrollable: Boolean = false,
) {
    if (options.isEmpty()) return
    val selection = if (singleSelection) Modifier.selectableGroup() else Modifier
    if (scrollable) {
        ConnectedButtonRow(
            options = options,
            modifier = modifier.fillMaxWidth().then(selection).horizontalScroll(rememberScrollState()),
            singleSelection = singleSelection,
            scrollable = true,
        )
        return
    }
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val minButtonWidth = maxOf(48.dp, with(LocalDensity.current) { 52.sp.toDp() })
        val columns = (maxWidth / minButtonWidth).toInt().coerceIn(1, minOf(options.size, maxButtonsPerRow))
        val rowCount = (options.size + columns - 1) / columns
        val buttonsPerRow = (options.size + rowCount - 1) / rowCount
        val rows = remember(options, buttonsPerRow) { options.chunked(buttonsPerRow) }
        Column(
            modifier = selection,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            rows.forEach { row ->
                ConnectedButtonRow(row, Modifier.fillMaxWidth(), singleSelection)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ConnectedButtonRow(
    options: List<LarpButtonOption>,
    modifier: Modifier,
    singleSelection: Boolean,
    scrollable: Boolean = false,
) {
    Row(
        modifier = modifier.height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { index, option ->
            val shapes = when {
                options.size == 1 -> SingleConnectedButtonShapes
                index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                index == options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            val width = if (scrollable) Modifier else Modifier.weight(1f)
            ToggleButton(
                checked = option.checked,
                enabled = option.enabled,
                onCheckedChange = { checked ->
                    option.onCheckedChange(if (singleSelection) true else checked)
                },
                shapes = shapes,
                contentPadding = if (scrollable) ScrollableButtonPadding else EqualButtonPadding,
                modifier = width.fillMaxHeight().then(
                    if (singleSelection) Modifier.semantics { role = Role.RadioButton } else Modifier,
                ),
            ) {
                option.icon?.let {
                    Icon(it, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    text = option.label,
                    fontFamily = option.fontFamily,
                    textAlign = TextAlign.Center,
                    maxLines = if (scrollable) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
