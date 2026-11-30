package ca.saboor.larpdot.ui.overlay

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.ui.theme.LarpIcons

private val LEADING_BATTERY_PERCENT_REGEX = Regex("""^\d+%(?:\s+remaining|\s+reached)?\s*•\s*""", RegexOption.IGNORE_CASE)
private val PURE_PERCENT_REGEX = Regex("""^\d+%$""")

private val earbudTitleMinWidth = 56.dp

private fun expandedActivityGaugeDiameter(spanIconLeftOfCutout: Boolean): Dp =
    if (spanIconLeftOfCutout) 44.dp else 42.dp

private fun earbudCardChrome(spanIconLeftOfCutout: Boolean): Dp =
    if (spanIconLeftOfCutout) 116.dp else 90.dp

private fun shouldStackEarbudGauges(cardWidth: Dp, spanIconLeftOfCutout: Boolean): Boolean {
    val diameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
    return cardWidth < earbudCardChrome(spanIconLeftOfCutout) +
        expandedEarbudPairSize(diameter, stacked = false).width + earbudTitleMinWidth
}

internal fun activitySubtitle(activity: NotificationActivityInfo): String {
    if (activity.kind == NotificationActivityKind.BLUETOOTH) {
        val isDisconnected = activity.text?.contains("Disconnected", ignoreCase = true) == true
        if (isDisconnected) return "Disconnected"
        val deviceType = activity.bluetoothDeviceType
            ?.takeIf {
                it.isNotBlank() &&
                    !it.equals("Bluetooth", ignoreCase = true) &&
                    !it.equals("Earbuds", ignoreCase = true) &&
                    !it.equals("Audio", ignoreCase = true)
            }
        return deviceType.orEmpty()
    }
    val raw = activity.text?.takeIf { it.isNotBlank() } ?: activity.appName
    if (batteryPercentOf(activity) != null) {
        val stripped = raw.replace(LEADING_BATTERY_PERCENT_REGEX, "").trim()
        if (PURE_PERCENT_REGEX.matches(stripped)) return ""
        return stripped
    }
    return raw
}

internal fun activityButtonContentColor(containerColor: Color): Color =
    if (containerColor.luminance() > 0.42f) Color(0xFF141416) else Color.White

@Composable
internal fun activityTextStyle(title: Boolean): TextStyle {
    return MaterialTheme.typography.bodyMedium.copy(
        fontWeight = if (title) FontWeight.SemiBold else FontWeight.Normal,
        fontSize = if (title) 20.sp else 12.sp,
        lineHeight = if (title) 25.sp else 17.sp,
    )
}

internal fun shouldSpanActivityIconLeftOfCutout(
    isLandscape: Boolean,
    topInsetDp: Float,
    cutoutCenterXDp: Float,
    cutoutDiameterDp: Float,
): Boolean {
    if (isLandscape || topInsetDp <= 0f) return false
    val cutoutLeftOnScreen = cutoutCenterXDp - (cutoutDiameterDp / 2f)
    return cutoutLeftOnScreen >= 88f
}

internal fun inlineNavigationAction(activity: NotificationActivityInfo): NotificationActivityAction? {
    if (activity.kind != NotificationActivityKind.NAVIGATION || activity.actions.isEmpty()) return null
    return activity.actions.firstOrNull { action ->
        val t = action.title
        t.contains("end", ignoreCase = true) ||
            t.contains("exit", ignoreCase = true) ||
            t.contains("stop", ignoreCase = true)
    } ?: activity.actions.first()
}

private data class ExpandedActivityLayoutModel(
    val subtitle: String,
    val isNavigation: Boolean,
    val radialProgress: Pair<Int, Color>?,
    val hasRadialGauge: Boolean,
    val navigationEta: String?,
    val inlineAction: NotificationActivityAction?,
    val footerActions: List<NotificationActivityAction>,
    val hasNavRightContent: Boolean,
    val isSoundMode: Boolean,
    val showProgressBar: Boolean,
    val hasFooter: Boolean,
) {
    val bottomPadding: Dp get() = if (isNavigation) 14.dp else 22.dp
}

private fun buildExpandedActivityLayoutModel(
    activity: NotificationActivityInfo,
    progressOutlineEnabled: Boolean,
    primaryColor: Color,
): ExpandedActivityLayoutModel {
    val isNavigation = activity.kind == NotificationActivityKind.NAVIGATION
    val isSoundMode = activity.kind == NotificationActivityKind.SOUND_MODE
    val radialProgress = activityRadialProgress(activity, progressOutlineEnabled, primaryColor)
    val hasRadialGauge = radialProgress != null
    val navigationEta = if (isNavigation) compactStatusFallback(activity).takeIf { it.isNotBlank() } else null
    val inlineAction = inlineNavigationAction(activity)
    val footerActions = if (inlineAction != null) {
        activity.actions.filterNot { it == inlineAction }.take(3)
    } else {
        activity.actions.take(3)
    }
    val showProgressBar = !isNavigation && activity.progressFraction != null && !hasRadialGauge
    val hasFooter = showProgressBar || isSoundMode || footerActions.isNotEmpty()
    return ExpandedActivityLayoutModel(
        subtitle = activitySubtitle(activity),
        isNavigation = isNavigation,
        radialProgress = radialProgress,
        hasRadialGauge = hasRadialGauge,
        navigationEta = navigationEta,
        inlineAction = inlineAction,
        footerActions = footerActions,
        hasNavRightContent = navigationEta != null || inlineAction != null,
        isSoundMode = isSoundMode,
        showProgressBar = showProgressBar,
        hasFooter = hasFooter,
    )
}

/** Measure the same text styles and wrapping limits used by the activity card. */
@Composable
internal fun expandedActivitySize(
    activity: NotificationActivityInfo?,
    maxWidth: Dp,
    maxHeight: Dp,
    topInset: Dp,
    cutoutDiameterDp: Dp = 26.dp,
    spanIconLeftOfCutout: Boolean = false,
): DpSize {
    if (activity == null) return DpSize(maxWidth, 80.dp)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val primaryColor = MaterialTheme.colorScheme.primary
    val model = buildExpandedActivityLayoutModel(activity, activitySettings.progressOutline, primaryColor)
    val titleStyle = activityTextStyle(true)
    val subtitleStyle = activityTextStyle(false)
    val buttonStyle = MaterialTheme.typography.labelLarge
    val etaStyle = subtitleStyle.copy(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    val hasEarbudLevels = activity.pairedEarbudBatteryLevels != null
    val stackEarbudGauges = hasEarbudLevels && shouldStackEarbudGauges(maxWidth, spanIconLeftOfCutout)
    val gaugeDiameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
    val earbudLevelsSize = if (hasEarbudLevels) expandedEarbudPairSize(gaugeDiameter, stackEarbudGauges) else DpSize.Zero
    return with(density) {
        val titleNatural = measurer.measure(activity.title, titleStyle, softWrap = false).size.width.toDp()
        val subtitleNatural = if (model.subtitle.isNotEmpty()) {
            measurer.measure(model.subtitle, subtitleStyle, softWrap = false).size.width.toDp()
        } else 0.dp
        val etaWidth = model.navigationEta?.let {
            measurer.measure(it, etaStyle, softWrap = false).size.width.toDp()
        } ?: 0.dp
        val inlineButtonWidth = model.inlineAction?.let {
            maxOf(64.dp, measurer.measure(it.title, buttonStyle, softWrap = false).size.width.toDp() + 32.dp)
        } ?: 0.dp
        val navRightWidth = maxOf(etaWidth, inlineButtonWidth)
        val etaHeight = model.navigationEta?.let {
            measurer.measure(it, etaStyle, maxLines = 1).size.height.toDp()
        } ?: 0.dp
        val actionHeight = if (model.inlineAction != null) {
            maxOf(48.dp, measurer.measure(model.inlineAction.title, buttonStyle, maxLines = 1).size.height.toDp() + 12.dp)
        } else 0.dp
        val navRightHeight = etaHeight + actionHeight +
            (if (etaHeight > 0.dp && actionHeight > 0.dp) 6.dp else 0.dp) +
            (if (spanIconLeftOfCutout && model.hasNavRightContent) 16.dp else 0.dp)
        val buttonWidths = model.footerActions.map {
            maxOf(64.dp, measurer.measure(it.title, buttonStyle, softWrap = false).size.width.toDp() + 48.dp)
        }
        val actionsWidth = buttonWidths.fold(0.dp) { sum, width -> sum + width } + (8.dp * (buttonWidths.size - 1).coerceAtLeast(0))
        val horizontalChrome = when {
            hasEarbudLevels -> earbudCardChrome(spanIconLeftOfCutout) + earbudLevelsSize.width
            spanIconLeftOfCutout && model.hasRadialGauge -> 160.dp
            spanIconLeftOfCutout && navRightWidth > 0.dp -> 116.dp + navRightWidth
            spanIconLeftOfCutout -> 100.dp
            model.hasRadialGauge -> 134.dp
            navRightWidth > 0.dp -> 92.dp + navRightWidth
            else -> 78.dp
        }
        val minCardWidth = if (spanIconLeftOfCutout) {
            maxOf(184.dp, 152.dp + cutoutDiameterDp)
        } else {
            160.dp
        }
        val rightSlotHeight = maxOf(navRightHeight, earbudLevelsSize.height)
        val textNaturalWidth = maxOf(titleNatural, subtitleNatural, if (hasEarbudLevels) earbudTitleMinWidth else 0.dp)
        val width = maxOf(minCardWidth, textNaturalWidth + horizontalChrome, actionsWidth + 44.dp).coerceAtMost(maxWidth)
        val textWidthPx = (width - horizontalChrome).coerceAtLeast(1.dp).roundToPx()
        val titleMaxLines = if (model.isNavigation) 3 else 2
        val titleHeight = measurer.measure(
            activity.title,
            titleStyle,
            maxLines = titleMaxLines,
            constraints = Constraints(maxWidth = textWidthPx),
        ).size.height.toDp()
        val subtitleHeight = if (model.subtitle.isNotEmpty()) {
            measurer.measure(
                model.subtitle,
                subtitleStyle,
                maxLines = 4,
                constraints = Constraints(maxWidth = textWidthPx),
            ).size.height.toDp()
        } else 0.dp
        val textHeight = titleHeight + subtitleHeight
        var rows = if (buttonWidths.isEmpty()) 0 else 1
        var rowWidth = 0.dp
        buttonWidths.forEach { button ->
            val next = if (rowWidth == 0.dp) button else rowWidth + 8.dp + button
            if (rowWidth > 0.dp && next > width - 44.dp) {
                rows++
                rowWidth = button
            } else {
                rowWidth = next
            }
        }
        val soundModeSectionHeight = if (model.isSoundMode) 54.dp else 0.dp
        val bottomPadding = model.bottomPadding
        val headerBlockHeight = if (spanIconLeftOfCutout) {
            if (model.hasFooter) {
                maxOf(48.dp, rightSlotHeight, topInset + textHeight) + bottomPadding
            } else {
                maxOf(64.dp, rightSlotHeight, topInset + textHeight + bottomPadding)
            }
        } else {
            (if (topInset > 0.dp) topInset else 16.dp) + maxOf(
                if (model.hasRadialGauge) 44.dp else 24.dp,
                rightSlotHeight,
                textHeight,
            ) + bottomPadding
        }
        val height = headerBlockHeight +
            (if (model.showProgressBar) 20.dp else 0.dp) +
            soundModeSectionHeight +
            (if (rows > 0) 14.dp + 48.dp * rows + 8.dp * (rows - 1) else 0.dp)
        val effectiveWidth = if (model.isSoundMode) {
            maxOf(width, 280.dp).coerceAtMost(maxWidth)
        } else {
            width
        }
        DpSize(effectiveWidth, height.coerceAtMost(maxHeight))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ExpandedNotificationActivityContent(
    activity: NotificationActivityInfo,
    cardWidth: Dp,
    modifier: Modifier = Modifier,
    onCollapse: () -> Unit = {},
    onAppLaunched: ((packageName: String?) -> Unit)? = null,
    topContentInset: Dp = 0.dp,
    spanIconLeftOfCutout: Boolean = false,
    iconAnchor: IslandElementAnchor? = null,
    progressAnchor: IslandElementAnchor? = null,
) {
    val context = LocalContext.current
    val openApp = {
        val launched = when {
            activity.kind == NotificationActivityKind.AUDIO_OUTPUT || activity.kind == NotificationActivityKind.BLUETOOTH -> {
                AudioOutputTracker.openOutputSwitcher(context)
                true
            }
            activity.kind == NotificationActivityKind.DND -> {
                SystemEventManager.openDoNotDisturbSettings(context)
                true
            }
            else -> NotificationActivityState.open(context, activity)
        }
        if (launched && onAppLaunched != null) {
            onAppLaunched(activity.packageName)
        } else {
            onCollapse()
        }
    }

    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val accentColor = rememberActivityAccentColor(activity)
    val buttonVisuals = resolveActionButtonVisuals(
        style = activitySettings.buttonStyle,
        materialYouPrimary = MaterialTheme.colorScheme.primary,
        appColor = accentColor,
    )
    val actionButtonColors = ButtonDefaults.buttonColors(
        containerColor = buttonVisuals.containerColor,
        contentColor = buttonVisuals.contentColor,
    )
    val model = buildExpandedActivityLayoutModel(activity, activitySettings.progressOutline, accentColor)
    val startPadding = if (spanIconLeftOfCutout) 18.dp else 22.dp
    val hasTrailingContent = model.hasRadialGauge || model.hasNavRightContent || activity.pairedEarbudBatteryLevels != null
    val endPadding = if (spanIconLeftOfCutout) (if (hasTrailingContent) 18.dp else 20.dp) else 22.dp
    val bottomPadding = model.bottomPadding
    val columnTopPadding = when {
        spanIconLeftOfCutout -> 0.dp
        topContentInset > 0.dp -> topContentInset
        else -> 16.dp
    }
    val columnBottomPadding = if (spanIconLeftOfCutout && !model.hasFooter) 0.dp else bottomPadding

    val scrollState = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .verticalScroll(scrollState, enabled = scrollState.maxValue > 0)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = openApp,
            )
            .padding(start = startPadding, end = endPadding, top = columnTopPadding, bottom = columnBottomPadding),
    ) {
        ExpandedActivityHeaderRow(
            activity = activity,
            model = model,
            primaryColor = accentColor,
            buttonColors = actionButtonColors,
            buttonVisuals = buttonVisuals,
            topContentInset = topContentInset,
            bottomPadding = bottomPadding,
            spanIconLeftOfCutout = spanIconLeftOfCutout,
            stackEarbudGauges = activity.pairedEarbudBatteryLevels != null &&
                shouldStackEarbudGauges(cardWidth, spanIconLeftOfCutout),
            iconAnchor = iconAnchor,
            progressAnchor = progressAnchor,
        )

        if (model.showProgressBar) activity.progressFraction?.let { fraction ->
            Spacer(Modifier.height(14.dp))
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape),
                color = accentColor,
                trackColor = Color.White.copy(alpha = 0.2f),
            )
        }

        if (model.isSoundMode) {
            ExpandedSoundModeSection(
                activity = activity,
                buttonStyle = activitySettings.buttonStyle,
                buttonVisuals = buttonVisuals,
            )
        }

        if (model.footerActions.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalArrangement = Arrangement.spacedBy(buttonVisuals.spacing, Alignment.End),
            ) {
                model.footerActions.forEachIndexed { index, action ->
                    Button(
                        modifier = Modifier.heightIn(min = 48.dp),
                        shape = buttonVisuals.shapeFor(index, model.footerActions.size),
                        colors = actionButtonColors,
                        onClick = { NotificationActivityState.perform(action) },
                    ) {
                        Text(action.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpandedActivityHeaderRow(
    activity: NotificationActivityInfo,
    model: ExpandedActivityLayoutModel,
    primaryColor: Color,
    buttonColors: ButtonColors,
    buttonVisuals: ActionButtonVisuals,
    topContentInset: Dp,
    bottomPadding: Dp,
    spanIconLeftOfCutout: Boolean,
    stackEarbudGauges: Boolean,
    iconAnchor: IslandElementAnchor?,
    progressAnchor: IslandElementAnchor?,
) {
    val rowModifier = if (spanIconLeftOfCutout) {
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .then(if (!model.hasFooter) Modifier.heightIn(min = 64.dp) else Modifier)
    } else {
        Modifier.fillMaxWidth()
    }
    Row(
        modifier = rowModifier,
        horizontalArrangement = Arrangement.spacedBy(if (spanIconLeftOfCutout) 14.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val earbudLevels = activity.pairedEarbudBatteryLevels
        val appIconAnchor = if (earbudLevels == null) iconAnchor else null
        if (spanIconLeftOfCutout) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                ActivityIcon(
                    activity = activity,
                    modifier = Modifier.size(44.dp).morphingElement(appIconAnchor),
                    iconShape = RoundedCornerShape(12.dp),
                )
            }
        } else {
            ActivityIcon(
                activity = activity,
                modifier = Modifier.size(24.dp).morphingElement(appIconAnchor),
                iconShape = RoundedCornerShape(6.dp),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (spanIconLeftOfCutout) {
                        Modifier.padding(
                            top = topContentInset,
                            bottom = if (model.hasFooter) 0.dp else bottomPadding,
                        )
                    } else {
                        Modifier
                    }
                ),
        ) {
            Text(
                text = activity.title,
                color = Color.White,
                style = activityTextStyle(true),
                maxLines = if (model.isNavigation) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (model.subtitle.isNotEmpty()) {
                Text(
                    text = model.subtitle,
                    color = Color.White.copy(alpha = 0.7f),
                    style = activityTextStyle(false),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        val gaugeDiameter = expandedActivityGaugeDiameter(spanIconLeftOfCutout)
        if (earbudLevels != null) {
            ExpandedEarbudBatteryContent(
                levels = earbudLevels,
                diameter = gaugeDiameter,
                stacked = stackEarbudGauges,
                leftAnchor = iconAnchor,
                rightAnchor = progressAnchor,
                modifier = Modifier.padding(start = 2.dp, end = if (spanIconLeftOfCutout) 2.dp else 0.dp),
            )
        } else if (model.radialProgress != null) {
            val (percent, ringColor) = model.radialProgress
            if (spanIconLeftOfCutout) {
                Box(
                    modifier = Modifier
                        .width(48.dp)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    ExpandedActivityGauge(
                        percent = percent,
                        color = ringColor,
                        diameter = gaugeDiameter,
                        modifier = Modifier.morphingElement(progressAnchor),
                    )
                }
            } else {
                Spacer(Modifier.width(2.dp))
                ExpandedActivityGauge(
                    percent = percent,
                    color = ringColor,
                    diameter = gaugeDiameter,
                    modifier = Modifier.morphingElement(progressAnchor),
                )
            }
        } else if (model.hasNavRightContent) {
            ExpandedNavigationTrailingSlot(
                navigationEta = model.navigationEta,
                inlineAction = model.inlineAction,
                primaryColor = primaryColor,
                buttonColors = buttonColors,
                buttonShape = buttonVisuals.shapeFor(0, 1),
                modifier = if (spanIconLeftOfCutout) {
                    Modifier.fillMaxHeight().padding(vertical = 8.dp)
                } else {
                    Modifier
                },
            )
        }
    }
}

@Composable
private fun ExpandedNavigationTrailingSlot(
    navigationEta: String?,
    inlineAction: NotificationActivityAction?,
    primaryColor: Color,
    buttonColors: ButtonColors,
    buttonShape: RoundedCornerShape,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
    ) {
        if (navigationEta != null) {
            Text(
                text = navigationEta,
                color = primaryColor,
                style = activityTextStyle(false).copy(
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (inlineAction != null) {
            Button(
                onClick = { NotificationActivityState.perform(inlineAction) },
                shape = buttonShape,
                colors = buttonColors,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.heightIn(min = 38.dp),
            ) {
                Text(inlineAction.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun ExpandedSoundModeSection(
    activity: NotificationActivityInfo,
    buttonStyle: OverlayPreferences.PlaybackControlsStyle,
    buttonVisuals: ActionButtonVisuals,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val activeMode = parseSoundModeFromTitle(activity.title)
    val choices = listOf(
        Triple(android.media.AudioManager.RINGER_MODE_NORMAL, "Ring", LarpIcons.VolumeUp),
        Triple(android.media.AudioManager.RINGER_MODE_VIBRATE, "Vibrate", LarpIcons.Vibration),
        Triple(android.media.AudioManager.RINGER_MODE_SILENT, "Silent", LarpIcons.VolumeOff),
    )
    val selectedColors = when {
        buttonStyle.buttonColorMode == OverlayPreferences.ButtonColorMode.DEFAULT -> {
            if (buttonStyle.skipBackground) {
                ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.92f),
                    contentColor = Color.Black,
                )
            } else {
                ButtonDefaults.buttonColors(
                    containerColor = Color.White.copy(alpha = 0.18f),
                    contentColor = Color.White,
                )
            }
        }
        !buttonStyle.skipBackground -> ButtonDefaults.buttonColors(
            containerColor = buttonVisuals.contentColor.copy(alpha = 0.18f),
            contentColor = buttonVisuals.contentColor,
        )
        else -> ButtonDefaults.buttonColors(
            containerColor = buttonVisuals.containerColor,
            contentColor = buttonVisuals.contentColor,
        )
    }
    val unselectedColors = ButtonDefaults.buttonColors(
        containerColor = if (buttonStyle.skipBackground) Color.White.copy(alpha = 0.14f) else Color.Transparent,
        contentColor = Color.White.copy(alpha = 0.85f),
    )
    Spacer(Modifier.height(10.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(buttonVisuals.spacing),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        choices.forEachIndexed { index, (mode, label, icon) ->
            val selected = activeMode == mode
            val onClick = {
                haptic.performIslandHaptic(HapticFeedbackType.TextHandleMove)
                SystemEventManager.setRingerMode(context, mode)
                Unit
            }
            Button(
                onClick = onClick,
                shape = buttonVisuals.shapeFor(index, choices.size),
                colors = if (selected) selectedColors else unselectedColors,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f).heightIn(min = 40.dp),
            ) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun parseSoundModeFromTitle(title: String): Int = when {
    title.contains("Silent", ignoreCase = true) -> android.media.AudioManager.RINGER_MODE_SILENT
    title.contains("Vibrate", ignoreCase = true) -> android.media.AudioManager.RINGER_MODE_VIBRATE
    else -> android.media.AudioManager.RINGER_MODE_NORMAL
}
