@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.R
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandColor
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.OverlayPreferences.ExpandedBackgroundStyle
import ca.saboor.larpdot.service.OverlayPreferences.IslandBackgroundColorMode
import ca.saboor.larpdot.service.OverlayPreferences.IslandBackgroundColorSetting
import ca.saboor.larpdot.service.ShizukuCompat
import ca.saboor.larpdot.service.ShizukuAccessState
import ca.saboor.larpdot.ui.components.LarpButtonOption
import ca.saboor.larpdot.ui.components.LarpColorPickerButton
import ca.saboor.larpdot.ui.components.LarpConnectedButtons
import ca.saboor.larpdot.ui.components.LarpDivider
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import ca.saboor.larpdot.ui.components.LocalFloatingNavigationPadding
import ca.saboor.larpdot.ui.overlay.image
import ca.saboor.larpdot.ui.overlay.supportedExpandedArtworkStyle
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.rememberIslandMaterialYouBackgroundColor

private val EXPANDED_BG_COLOR_ROW1_BASE = listOf(IslandBackgroundColorMode.DEFAULT, IslandBackgroundColorMode.BLACK)
private val EXPANDED_BG_COLOR_ROW1_DOMINANT = listOf(
    IslandBackgroundColorMode.DEFAULT,
    IslandBackgroundColorMode.BLACK,
    IslandBackgroundColorMode.DOMINANT,
)
private val EXPANDED_BG_COLOR_ROW2 = listOf(IslandBackgroundColorMode.MATERIAL_YOU, IslandBackgroundColorMode.CUSTOM)

private val EXPANDED_BG_STYLE_ROW1_ALL = listOf(
    ExpandedBackgroundStyle.NONE,
    ExpandedBackgroundStyle.BASIC_FADED,
    ExpandedBackgroundStyle.BLENDED,
)
private val EXPANDED_BG_STYLE_ROW2_ALL = listOf(
    ExpandedBackgroundStyle.FULL_BACKGROUND,
    ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND,
)

internal fun resolveAppLabel(context: Context, packageName: String): String =
    NotificationActivityState.getOrLoadAppLabel(context, packageName)

internal fun CustomIsland.representativeIcon(fallback: ImageVector = LarpIcons.Apps): ImageVector =
    left.icon?.image
        ?: right.icon?.image
        ?: expandedLeft.icon?.image
        ?: expandedRight.icon?.image
        ?: fallback

internal fun copyTextToClipboard(context: Context, label: String, text: String): Boolean = runCatching {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
}.isSuccess

internal fun copyTextAndNotify(context: Context, label: String, text: String, @StringRes success: Int) {
    val message = if (copyTextToClipboard(context, label, text)) success else R.string.error_copy_clipboard
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

internal fun readTextFromClipboard(context: Context): String? = runCatching {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    clipboard.primaryClip?.takeIf { it.itemCount > 0 }
        ?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
}.getOrNull()

internal fun pasteTextOrNotify(context: Context): String? {
    val text = readTextFromClipboard(context)
    if (!text.isNullOrBlank()) return text
    val message = if (text == null) R.string.error_read_clipboard else R.string.clipboard_empty
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    return null
}

@Composable
internal fun ExpandedBackgroundColorSettings(
    setting: IslandBackgroundColorSetting,
    onChange: (IslandBackgroundColorSetting) -> Unit,
    sourceLabel: String? = null,
    title: String? = "Expanded background color",
    selected: Boolean = true,
) {
    if (title != null) Text(title, style = MaterialTheme.typography.titleMedium)
    val firstRow = if (sourceLabel != null) EXPANDED_BG_COLOR_ROW1_DOMINANT else EXPANDED_BG_COLOR_ROW1_BASE
    for (row in listOf(firstRow, EXPANDED_BG_COLOR_ROW2)) {
        LarpConnectedButtons(
            options = row.map { mode ->
                LarpButtonOption(
                    label = if (mode == IslandBackgroundColorMode.DOMINANT) sourceLabel.orEmpty() else mode.label,
                    checked = selected && setting.mode == mode,
                    onCheckedChange = { onChange(setting.copy(mode = mode)) },
                )
            },
        )
    }
    if (selected && setting.mode == IslandBackgroundColorMode.CUSTOM) {
        LarpColorPickerButton(
            label = "Custom color",
            selection = CustomIslandColor(mode = CustomColorMode.CUSTOM, rgb = setting.rgb),
            supportsDynamicModes = false,
            materialYouColor = rememberIslandMaterialYouBackgroundColor(),
            onSelectionChange = { onChange(setting.copy(rgb = it.rgb)) },
        )
    }
}

@Composable
internal fun ExpandedBackgroundPicker(
    style: ExpandedBackgroundStyle,
    color: IslandBackgroundColorSetting,
    sourceLabel: String,
    includeParticles: Boolean = false,
    onStyle: (ExpandedBackgroundStyle) -> Unit,
    onColor: (IslandBackgroundColorSetting) -> Unit,
) {
    val selected = supportedExpandedArtworkStyle(style)
    val styleRow1 = remember {
        EXPANDED_BG_STYLE_ROW1_ALL.filter { it != ExpandedBackgroundStyle.NONE && supportedExpandedArtworkStyle(it) == it }
    }
    val styleRow2 = remember { EXPANDED_BG_STYLE_ROW2_ALL.filter { supportedExpandedArtworkStyle(it) == it } }
    Text("Background Style", style = MaterialTheme.typography.titleMedium)
    ExpandedBackgroundColorSettings(
        setting = color, sourceLabel = sourceLabel, title = null,
        selected = style == ExpandedBackgroundStyle.NONE, onChange = onColor,
    )
    for (row in listOf(styleRow1, if (includeParticles) styleRow2 + ExpandedBackgroundStyle.PARTICLES else styleRow2)) {
        LarpConnectedButtons(
            options = row.map { style ->
                LarpButtonOption(
                    label = style.label,
                    checked = selected == style,
                    onCheckedChange = { onStyle(style) },
                )
            },
        )
    }
}

@Composable
internal fun SecondaryBubbleBehaviorSwitches(
    alwaysShowSecondaryInfo: Boolean,
    collapseRightWing: Boolean,
    secondaryInfoSubtitle: String,
    onAlwaysShowSecondaryInfoChange: (Boolean) -> Unit,
    onCollapseRightWingChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    showDividerBetween: Boolean = false,
    titleCase: Boolean = false,
) {
    LarpSwitchRow(
        title = if (titleCase) "Always Show Secondary Info" else "Always show secondary info",
        subtitle = secondaryInfoSubtitle,
        icon = LarpIcons.Info,
        checked = alwaysShowSecondaryInfo,
        enabled = enabled,
        onCheckedChange = onAlwaysShowSecondaryInfoChange,
    )
    if (showDividerBetween) LarpDivider()
    LarpSwitchRow(
        title = if (titleCase) "Collapse Right Wing for Bubbles" else "Collapse right wing for bubbles",
        subtitle = "Hide right-side content when secondary bubbles are shown to give them more space",
        icon = LarpIcons.BubbleChart,
        checked = collapseRightWing,
        enabled = enabled,
        onCheckedChange = onCollapseRightWingChange,
    )
}

@Composable
internal fun AutoAlertModeSelectorRow(
    title: String,
    mode: AutoAlertMode,
    onModeChange: (AutoAlertMode) -> Unit,
    subtitle: String? = null,
    enabled: Boolean = true,
    useMediumTitle: Boolean = false,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.5f),
        verticalArrangement = Arrangement.spacedBy(if (subtitle != null) 6.dp else 8.dp),
    ) {
        Text(
            text = title,
            style = if (useMediumTitle) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        LarpConnectedButtons(
            options = AutoAlertMode.entries.map { option ->
                LarpButtonOption(
                    label = option.label,
                    checked = mode == option,
                    enabled = enabled,
                    onCheckedChange = { if (enabled) onModeChange(option) },
                )
            },
        )
    }
}

@Composable
internal fun ShizukuAccessButton(status: ShizukuAccessState) {
    val context = LocalContext.current
    val requestPermission = status == ShizukuAccessState.NEEDS_PERMISSION
    val launchIntent = remember(context, requestPermission) {
        if (!requestPermission) ShizukuCompat.managerLaunchIntent(context) else null
    }
    if (requestPermission || launchIntent != null) {
        FilledTonalButton(
            shapes = ButtonDefaults.shapes(),
            onClick = {
                if (requestPermission) {
                    ShizukuCompat.requestPermission()
                } else {
                    launchIntent?.let(context::startActivity)
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(LarpIcons.Security, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text(if (requestPermission) "Allow Shizuku" else "Open Shizuku")
        }
    }
}

@Composable
internal fun ScrollToInspectorEffect(
    scrollState: LazyListState,
    selectedKey: Any?,
    inspectorIndex: Int,
) {
    val navigationPadding = LocalFloatingNavigationPadding.current
    val requiredSpace = with(LocalDensity.current) { (56.dp + navigationPadding).roundToPx() }
    LaunchedEffect(selectedKey) {
        if (selectedKey == null) return@LaunchedEffect
        withFrameNanos { }
        val layout = scrollState.layoutInfo
        val inspector = layout.visibleItemsInfo.firstOrNull { it.index == inspectorIndex }
        if (inspector == null || inspector.offset < layout.viewportStartOffset ||
            layout.viewportEndOffset - inspector.offset < requiredSpace
        ) {
            scrollState.animateScrollToItem(inspectorIndex)
        }
    }
}
