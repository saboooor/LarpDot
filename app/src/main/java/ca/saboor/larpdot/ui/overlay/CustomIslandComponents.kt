package ca.saboor.larpdot.ui.overlay

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityKind
import ca.saboor.larpdot.service.AudioOutputTracker
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomComponentKind
import ca.saboor.larpdot.service.CustomIslandComponent
import ca.saboor.larpdot.service.CustomIslandSlot
import ca.saboor.larpdot.service.CustomTextAlignment
import ca.saboor.larpdot.service.CustomTextStyle
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomNotification
import ca.saboor.larpdot.service.CustomNotificationField
import ca.saboor.larpdot.service.IslandAnnouncement
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.SystemEventManager
import ca.saboor.larpdot.service.formatConversationHistory
import ca.saboor.larpdot.service.latestConversationSender
import ca.saboor.larpdot.service.performCurrentNotificationAction
import ca.saboor.larpdot.service.sendCurrentQuickReply
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.ui.components.WidgetProviderPreview
import ca.saboor.larpdot.ui.components.resolveCustomIslandColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val componentSpacing = 6.dp
internal val expandedCustomWingSpacing = 12.dp
private val customSkipWidth = 48.dp
private val customPlayWidth = 60.dp
private val customActionPadding = 12.dp
private val previewActionLabels = listOf("Reply", "Mark read")

private fun customButtonSpacing(style: OverlayPreferences.PlaybackControlsStyle): Dp =
    if (style.material3ButtonGroup) 3.dp else 6.dp

private val placeholder = Regex("""\{([a-zA-Z0-9_]+)\}""")
private val STANDARD_NOTIFICATION_PLACEHOLDERS = setOf("title", "description", "app", "sender", "conversation")

internal val CUSTOM_ISLAND_SYSTEM_PLACEHOLDERS = listOf(
    "battery",
    "watts",
    "bt_device",
    "audio_output",
    "dnd_mode",
    "time",
    "date",
)

internal data class SystemPlaceholderSnapshot(
    val batteryPercent: Int? = null,
    val chargingWatts: Int? = null,
    val bluetoothDevice: String? = null,
    val audioOutput: String? = null,
    val dndMode: String? = null,
    val timeText: String = "",
    val dateText: String = "",
)

internal fun resolveSystemPlaceholderValues(
    snapshot: SystemPlaceholderSnapshot,
    preview: Boolean,
): Map<String, String> = mapOf(
    "battery" to (snapshot.batteryPercent?.let { "$it%" } ?: if (preview) "{battery}" else ""),
    "watts" to (snapshot.chargingWatts?.takeIf { it > 0 }?.let { "${it}W" } ?: if (preview) "{watts}" else ""),
    "bt_device" to (snapshot.bluetoothDevice?.takeIf(String::isNotBlank) ?: if (preview) "{bt_device}" else ""),
    "audio_output" to (snapshot.audioOutput?.takeIf(String::isNotBlank) ?: if (preview) "{audio_output}" else ""),
    "dnd_mode" to (snapshot.dndMode?.takeIf(String::isNotBlank) ?: if (preview) "{dnd_mode}" else ""),
    "time" to (snapshot.timeText.takeIf(String::isNotBlank) ?: if (preview) "{time}" else ""),
    "date" to (snapshot.dateText.takeIf(String::isNotBlank) ?: if (preview) "{date}" else ""),
)

private fun CustomIsland.usesClockPlaceholder(): Boolean {
    val candidates = sequenceOf(
        left.text,
        right.text,
        expandedLeft.text,
        expandedRight.text,
    ) + expandedComponents.asSequence().map { it.text }
    return candidates.any { text -> text != null && ("{time}" in text || "{date}" in text) }
}

internal fun customIslandPlaceholders(island: CustomIsland): List<String> {
    if (island.visibility != CustomIslandVisibility.CONDITIONAL) return emptyList()
    return when (island.condition) {
        CustomIslandCondition.MUSIC -> listOf("song_title", "artist", "album", "app")
        CustomIslandCondition.NOTIFICATION -> buildList {
            addAll(listOf("title", "description", "app", "sender", "conversation"))
            island.notificationRule.declaredCapturePlaceholders().forEach { name ->
                if (name !in this) add(name)
            }
        }
        CustomIslandCondition.LIVE_ACTIVITY -> buildList {
            addAll(listOf("title", "description", "app", "progress"))
            if (island.activityKind == null || island.activityKind == NotificationActivityKind.BATTERY_CHARGING ||
                island.activityKind == NotificationActivityKind.BATTERY_LOW) add("battery_percentage")
            if (island.activityKind == null || island.activityKind == NotificationActivityKind.BLUETOOTH ||
                island.activityKind == NotificationActivityKind.AUDIO_OUTPUT) add("device_battery")
        }
        CustomIslandCondition.FLASHLIGHT -> emptyList()
    }
}

internal fun customIslandText(template: String, values: Map<String, String>) =
    placeholder.replace(template) { values[it.groupValues[1]] ?: it.value }

internal fun customIslandAnnouncementText(
    announcement: IslandAnnouncement,
    island: CustomIsland,
    notification: CustomNotification,
): CompactAnnouncementText {
    fun wingPlaceholders(slot: CustomIslandSlot): Set<String> =
        if (slot.widgetId != null) emptySet()
        else placeholder.findAll(slot.text.orEmpty()).map { it.groupValues[1] }.toSet()

    val leftPlaceholders = wingPlaceholders(island.left)
    val rightPlaceholders = wingPlaceholders(island.right)
    val captures = island.notificationRule.extractCaptureValues(notification)
    val titleOnRight = when {
        announcement.title.isNotBlank() && announcement.subtitle.isBlank() -> true
        announcement.title.isBlank() && announcement.subtitle.isNotBlank() -> false
        else -> "title" in rightPlaceholders || rightPlaceholders.any {
            it != "description" && it != "app" && captures[it]?.field == CustomNotificationField.TITLE
        }
    }
    fun revealRange(text: String, field: CustomNotificationField, names: Set<String>): IntRange? {
        val source = if (field == CustomNotificationField.TITLE) notification.title else notification.text
        if (text.isEmpty() || source.trim() != text) return null
        val start = source.indexOfFirst { !it.isWhitespace() }
        val ranges = names.mapNotNull { name ->
            if (name in STANDARD_NOTIFICATION_PLACEHOLDERS) return@mapNotNull null
            captures[name]?.takeIf { it.field == field }?.range?.takeUnless { it.isEmpty() }
        }
        if (ranges.isEmpty()) return null
        val first = (ranges.minOf { it.first } - start).coerceAtLeast(0)
        val last = (ranges.maxOf { it.last } - start).coerceAtMost(text.lastIndex)
        return (first..last).takeIf { !it.isEmpty() && (first > 0 || last < text.lastIndex) }
    }

    val titleField = if (notification.title.isBlank()) CustomNotificationField.TEXT else CustomNotificationField.TITLE
    val titlePlaceholders = if (titleOnRight) rightPlaceholders else leftPlaceholders
    val subtitlePlaceholders = if (titleOnRight) leftPlaceholders else rightPlaceholders
    val allPlaceholders = leftPlaceholders + rightPlaceholders
    return CompactAnnouncementText(
        announcement.title,
        announcement.subtitle,
        titleOnRight,
        titleRange = revealRange(announcement.title, titleField, titlePlaceholders)
            ?: revealRange(announcement.title, titleField, allPlaceholders),
        subtitleRange = revealRange(announcement.subtitle, CustomNotificationField.TEXT, subtitlePlaceholders)
            ?: revealRange(announcement.subtitle, CustomNotificationField.TEXT, allPlaceholders),
    )
}

@Composable
internal fun rememberCustomIslandPlaceholderValues(
    island: CustomIsland,
    sources: CustomIslandSources,
    preview: Boolean,
): Map<String, String> {
    val media = sources.media
    val source = island.condition.takeIf { island.visibility == CustomIslandVisibility.CONDITIONAL }
    val activity = sources.activity
    val notification = sources.notification
    val context = LocalContext.current
    val systemData by SystemEventManager.placeholderData.collectAsState()
    val audioOutput by AudioOutputTracker.activeOutput.collectAsState()
    val usesClock = remember(island) { island.usesClockPlaceholder() }
    val clockTexts by produceState(initialValue = "" to "", key1 = usesClock, key2 = preview) {
        if (!usesClock) {
            value = "" to ""
            return@produceState
        }
        val timeFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        val dateFmt = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
        while (true) {
            val now = System.currentTimeMillis()
            val d = Date(now)
            value = timeFmt.format(d) to dateFmt.format(d)
            val delayMs = (60_000L - (now % 60_000L)).coerceIn(1_000L, 60_000L)
            delay(delayMs)
        }
    }
    val systemValues = resolveSystemPlaceholderValues(
        snapshot = SystemPlaceholderSnapshot(
            batteryPercent = systemData.batteryPercent,
            chargingWatts = systemData.chargingWatts,
            bluetoothDevice = systemData.bluetoothDevice,
            audioOutput = audioOutput.name,
            dndMode = systemData.dndMode,
            timeText = clockTexts.first,
            dateText = clockTexts.second,
        ),
        preview = preview,
    )
    val notificationApp = remember(notification?.packageName, context) {
        notification?.packageName?.let { name ->
            ca.saboor.larpdot.notification.NotificationActivityState.getOrLoadAppLabel(context, name)
        }
    }
    val notificationCaptures = remember(island.notificationRule, notification, source) {
        if (source == CustomIslandCondition.NOTIFICATION && notification != null) {
            island.notificationRule.extractCaptures(notification)
        } else {
            emptyMap()
        }
    }
    val baseValues = customIslandPlaceholders(island).associateWith { name ->
        when (name) {
            "song_title" -> media.title
            "artist" -> media.artist
            "album" -> media.album
            "title" -> notification?.title ?: activity?.title.orEmpty()
            "description" -> notification?.text ?: activity?.text.orEmpty()
            "sender" -> latestConversationSender(sources.notificationMessages)
            "conversation" -> formatConversationHistory(sources.notificationMessages)
            "app" -> notificationApp ?: activity?.appName
                ?: if (source == CustomIslandCondition.MUSIC) media.appName.orEmpty() else ""
            "progress" -> activity?.progressFraction?.let { "${(it * 100).roundToInt()}%" }.orEmpty()
            "battery_percentage" -> activity?.takeIf {
                it.kind == NotificationActivityKind.BATTERY_CHARGING || it.kind == NotificationActivityKind.BATTERY_LOW
            }?.progress?.let { "$it%" }.orEmpty()
            "device_battery" -> activity?.bluetoothBatteryPercent?.let { "$it%" }.orEmpty()
            else -> notificationCaptures[name].orEmpty()
        }.ifBlank { if (preview) "{$name}" else "" }
    }
    return buildMap {
        putAll(systemValues)
        putAll(baseValues)
        if (source == CustomIslandCondition.NOTIFICATION) {
            // Also populate groupN aliases (e.g. {group1}) in addition to {1} and named groups.
            val declared = island.notificationRule.declaredCapturePlaceholders()
            declared.forEach { name ->
                val index = name.toIntOrNull()
                if (index != null) {
                    val alias = "group$index"
                    put(alias, notificationCaptures[alias].orEmpty().ifBlank { if (preview) "{$alias}" else "" })
                }
            }
        }
    }
}

@Composable
private fun rememberExpandedComponentText(
    component: CustomIslandComponent,
    values: Map<String, String>,
    preview: Boolean,
): AnnotatedString = remember(component.text, component.textStyle, values, preview) {
    val sourceText = component.text.ifBlank { if (preview) "Text" else "" }
    if (component.textStyle == null) renderCustomIslandMarkdown(sourceText, values)
    else AnnotatedString(customIslandText(sourceText, values))
}

private fun expandedComponentTextStyle(base: TextStyle, style: CustomTextStyle): TextStyle = base.copy(
    fontSize = style.size.sp,
    lineHeight = (style.size * 1.4f).sp,
    fontWeight = if (style.bold) FontWeight.Bold else FontWeight.Normal,
    fontStyle = if (style.italic) FontStyle.Italic else FontStyle.Normal,
    textDecoration = if (style.underline) TextDecoration.Underline else TextDecoration.None,
    textAlign = when (style.alignment) {
        CustomTextAlignment.START -> TextAlign.Start
        CustomTextAlignment.CENTER -> TextAlign.Center
        CustomTextAlignment.END -> TextAlign.End
    },
)

internal data class CustomExpandedWidths(
    val card: Dp,
    val leftWing: Dp = Dp.Unspecified,
    val rightWing: Dp = Dp.Unspecified,
)

internal fun fitCustomExpandedWidths(
    contentWidth: Dp,
    leftWingWidth: Dp,
    rightWingWidth: Dp,
    horizontalPadding: Dp,
    cameraDiameter: Dp,
    maxWidth: Dp,
): CustomExpandedWidths {
    val wingCount = listOf(leftWingWidth, rightWingWidth).count { it > 0.dp }
    val spacing = expandedCustomWingSpacing * wingCount
    val chrome = horizontalPadding * 2 + spacing
    val wings = leftWingWidth + rightWingWidth
    val centerWidth = if (wingCount == 2) maxOf(contentWidth, cameraDiameter) else contentWidth
    val cardWidth = maxOf(64.dp, cameraDiameter, centerWidth + chrome + wings).coerceAtMost(maxWidth)
    val wingSpace = (cardWidth - chrome - minOf(centerWidth, 56.dp)).coerceAtLeast(0.dp)
    val wingScale = if (wings > wingSpace) wingSpace / wings else 1f
    return CustomExpandedWidths(cardWidth, leftWingWidth * wingScale, rightWingWidth * wingScale)
}

@Composable
internal fun rememberCustomExpandedWidths(
    island: CustomIsland,
    maxWidth: Dp,
    cameraDiameter: Dp,
    preview: Boolean = false,
    previewSources: CustomIslandSources? = null,
): CustomExpandedWidths {
    val slot = island.main
    if (!slot.autoWidth) {
        return CustomExpandedWidths((slot.width.dp + slot.paddingX.dp * 2).coerceAtMost(maxWidth))
    }

    val sources = previewSources ?: customIslandSources(island)
    val values = rememberCustomIslandPlaceholderValues(island, sources, preview)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val bodyStyle = MaterialTheme.typography.bodyMedium
    val wingStyle = MaterialTheme.typography.labelMedium
    val buttonStyle = LocalTextStyle.current
    val constraints = Constraints(maxWidth = with(density) { maxWidth.roundToPx() })
    fun measure(text: AnnotatedString, style: TextStyle): Dp = with(density) {
        measurer.measure(text, style, softWrap = false, constraints = constraints).size.width.toDp()
    }
    fun wingWidth(wing: CustomIslandSlot): Dp = when {
        !wing.hasContent -> 0.dp
        wing.text == null -> 48.dp
        else -> (measure(
            AnnotatedString(resolveCustomWingText(wing, values)),
            customWingTextStyle(wing, wingStyle, compact = false),
        ) + 4.dp).coerceIn(24.dp, 140.dp)
    }
    var contentWidth = 0.dp
    for (component in island.expandedComponents) {
        val width = key(component.id) {
            when (component.kind) {
                CustomComponentKind.TEXT -> measure(
                    rememberExpandedComponentText(component, values, preview),
                    expandedComponentTextStyle(bodyStyle, component.textStyle ?: CustomTextStyle()),
                )
                CustomComponentKind.WIDGET -> {
                    val id = component.widgetId
                    if (id == null) 0.dp else {
                        val minWidth = remember(id) { CustomIslandWidgets.info(id)?.minWidth }
                        minWidth?.takeIf { it > 0 }?.let { with(density) { it.toDp() } } ?: slot.width.dp
                    }
                }
                CustomComponentKind.ALBUM_ART, CustomComponentKind.APP_ICON, CustomComponentKind.NOTIFICATION_ICON ->
                    component.height.dp
                CustomComponentKind.NOTIFICATION_IMAGE -> {
                    val aspectRatio = sources.image?.picture?.takeUnless { it.isRecycled }?.let { it.width.toFloat() / it.height }
                    component.height.dp * (aspectRatio ?: 1f)
                }
                CustomComponentKind.NOTIFICATION_CONTENT -> {
                    // RemoteViews can be responsive. Give them the configured width when there is no intrinsic size.
                    if (sources.notificationContentView != null || preview) slot.width.dp else 0.dp
                }
                CustomComponentKind.BUTTONS -> {
                    val spacing = customButtonSpacing(component.buttonStyle)
                    if (island.visibility == CustomIslandVisibility.CONDITIONAL && island.condition == CustomIslandCondition.MUSIC) {
                        customSkipWidth * 2 + customPlayWidth + spacing * 2
                    } else {
                        val labels = if (sources.notificationActions.isNotEmpty()) sources.notificationActions.map { it.title }
                            else if (preview) previewActionLabels else emptyList()
                        labels.fold(0.dp) { total, label ->
                            total + maxOf(48.dp, measure(AnnotatedString(label), buttonStyle) + customActionPadding * 2)
                        } + spacing * (labels.size - 1).coerceAtLeast(0)
                    }
                }
            }
        }
        contentWidth = maxOf(contentWidth, width)
    }
    return fitCustomExpandedWidths(
        contentWidth,
        wingWidth(island.expandedLeft),
        wingWidth(island.expandedRight),
        slot.paddingX.dp,
        cameraDiameter,
        maxWidth,
    )
}

@Composable
internal fun CustomExpandedComponents(
    island: CustomIsland,
    modifier: Modifier,
    interactive: Boolean,
    preview: Boolean,
    selectedComponentId: String? = null,
    onSelectComponent: ((String) -> Unit)? = null,
) {
    val sources = customIslandSources(island)
    val needsDominant = island.expandedComponents.any {
        (it.kind == CustomComponentKind.TEXT && it.textStyle?.colorMode == CustomColorMode.DOMINANT) ||
            it.kind == CustomComponentKind.NOTIFICATION_ICON
    }
    val dominantColor = if (needsDominant) rememberCustomIslandDominantColor(island, sources).first else null
    val appOverride = remember(island) {
        island.associatedAppPackage { widgetId -> CustomIslandWidgets.info(widgetId)?.provider?.packageName }
    }
    val media = sources.media
    val source = island.condition.takeIf { island.visibility == CustomIslandVisibility.CONDITIONAL }
    val values = rememberCustomIslandPlaceholderValues(island, sources, preview)
    val actions = sources.notificationActions

    Column(
        modifier = modifier.verticalScroll(rememberScrollState(), enabled = interactive || preview),
        verticalArrangement = Arrangement.spacedBy(componentSpacing),
    ) {
        island.expandedComponents.forEach { component ->
            key(component.id) {
                val content: @Composable () -> Unit = {
                    when (component.kind) {
                        CustomComponentKind.TEXT -> {
                            val format = component.textStyle
                            val text = rememberExpandedComponentText(component, values, preview)
                            val style = format ?: CustomTextStyle()
                            val textColor = resolveCustomIslandColor(
                                style.colorChoice,
                                MaterialTheme.colorScheme.primary,
                                dominantColor,
                            )
                            val speedMultiplier by OverlayPreferences.animationSpeedFlow.collectAsState()
                            val rollDuration = ca.saboor.larpdot.ui.components.rollingDurationMs(230, speedMultiplier.durationMultiplier)
                            val resolvedTextStyle = expandedComponentTextStyle(MaterialTheme.typography.bodyMedium, style)
                            androidx.compose.animation.AnimatedContent(
                                targetState = text,
                                contentKey = { it.text },
                                modifier = Modifier.fillMaxWidth().clipToBounds(),
                                transitionSpec = {
                                    ca.saboor.larpdot.ui.components.rollingVerticalTransition(
                                        direction = 1,
                                        durationMs = rollDuration,
                                        travelFraction = 0.42f,
                                        withSubtleScale = true,
                                    )
                                },
                                label = "custom_component_text",
                            ) { animatedText ->
                                Text(
                                    animatedText,
                                    style = resolvedTextStyle,
                                    color = textColor,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        CustomComponentKind.WIDGET -> component.widgetId?.let { id ->
                            val widgetModifier = Modifier.fillMaxWidth().height(component.height.dp)
                            if (preview) {
                                val provider = remember(id) { CustomIslandWidgets.info(id) }
                                if (provider != null) WidgetProviderPreview(provider, widgetModifier, component.colorKey)
                                else Text("Widget unavailable", color = Color.White, modifier = widgetModifier)
                            } else {
                                CustomIslandWidget(id, interactive, widgetModifier, component.colorKey)
                            }
                        }
                        CustomComponentKind.ALBUM_ART,
                        CustomComponentKind.NOTIFICATION_IMAGE,
                        CustomComponentKind.APP_ICON,
                        CustomComponentKind.NOTIFICATION_ICON -> {
                            val image = requireNotNull(component.kind.image)
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                val isNotificationIcon = component.kind == CustomComponentKind.NOTIFICATION_ICON
                                val imageModifier = when (component.kind) {
                                    CustomComponentKind.NOTIFICATION_IMAGE -> Modifier.fillMaxWidth().height(component.height.dp)
                                    CustomComponentKind.NOTIFICATION_ICON -> if (sources.notificationIcon != null) {
                                        Modifier.heightIn(max = component.height.dp)
                                    } else {
                                        Modifier.size(component.height.dp)
                                    }
                                    else -> Modifier.size(component.height.dp)
                                }
                                val resolvedApp = if (island.visibility == CustomIslandVisibility.CONDITIONAL && sources.appPackage != null) {
                                    sources.appPackage
                                } else appOverride ?: sources.appPackage
                                CustomIslandImageContent(
                                    source = image,
                                    sources = sources,
                                    modifier = imageModifier,
                                    compact = false,
                                    preview = preview,
                                    appOverride = resolvedApp,
                                    tint = if (isNotificationIcon) {
                                        dominantColor ?: MaterialTheme.colorScheme.primary
                                    } else null,
                                    preserveAspectRatio = isNotificationIcon && sources.notificationIcon != null,
                                )
                            }
                        }
                        CustomComponentKind.NOTIFICATION_CONTENT -> {
                            CustomNotificationContentView(
                                remoteViews = sources.notificationContentView,
                                interactive = interactive && !preview,
                                preview = preview,
                                modifier = Modifier.fillMaxWidth().wrapContentHeight(),
                            )
                        }
                        CustomComponentKind.BUTTONS -> {
                            val style = component.buttonStyle
                            val accent = if (media.albumArt != null) media.dominantColor else MaterialTheme.colorScheme.primary
                            val controlActions = LocalIslandControlFeedback.current
                            if (source == CustomIslandCondition.MUSIC) {
                                BoxWithConstraints(Modifier.fillMaxWidth()) {
                                    val spacing = customButtonSpacing(style)
                                    val skipWidth = minOf(customSkipWidth, (maxWidth - spacing * 2).coerceAtLeast(0.dp) / 3)
                                    val playWidth = minOf(customPlayWidth, (maxWidth - spacing * 2 - skipWidth * 2).coerceAtLeast(0.dp))
                                    ExpandedPlaybackControlsRow(
                                        isPlaying = media.isPlaying,
                                        accentColor = accent,
                                        style = style,
                                        skipWidth = skipWidth,
                                        skipHeight = 44.dp,
                                        skipIconSize = 20.dp,
                                        playWidth = playWidth,
                                        playHeight = 44.dp,
                                        playIconSize = 24.dp,
                                        defaultSpacing = 6.dp,
                                        bpmPulseScale = { 1f },
                                        onPrevious = MediaPlaybackState::skipPrevious,
                                        onPlayPause = {
                                            controlActions?.togglePlayback() ?: MediaPlaybackState.togglePlayPause()
                                        },
                                        onNext = MediaPlaybackState::skipNext,
                                        enabled = interactive,
                                    )
                                }
                            } else {
                                val context = LocalContext.current
                                val materialPrimary = MaterialTheme.colorScheme.primary
                                val appColor = rememberCustomIslandDominantColor(island, sources).first ?: materialPrimary
                                val actionVisuals = resolveActionButtonVisuals(
                                    style = style,
                                    materialYouPrimary = materialPrimary,
                                    appColor = appColor,
                                    defaultSpacing = 6.dp,
                                )
                                val quickReplies = sources.notificationQuickReplies
                                var sentReply by remember(sources.notificationKey) { mutableStateOf<String?>(null) }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (quickReplies.isNotEmpty()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), enabled = interactive),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            quickReplies.forEach { replyText ->
                                                val wasSent = sentReply == replyText
                                                Surface(
                                                    enabled = interactive && sentReply == null,
                                                    shape = RoundedCornerShape(50),
                                                    color = if (wasSent) appColor.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.14f),
                                                    onClick = {
                                                        if (island.sendCurrentQuickReply(context, sources.notificationKey, replyText)) {
                                                            sentReply = replyText
                                                        } else controlActions?.replyFailed()
                                                    },
                                                ) {
                                                    Text(
                                                        text = if (wasSent) "Sent: $replyText" else replyText,
                                                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                                                        color = Color.White,
                                                        style = MaterialTheme.typography.labelMedium,
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    if (actions.isNotEmpty() || (preview && quickReplies.isEmpty())) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState(), enabled = interactive),
                                            horizontalArrangement = Arrangement.spacedBy(actionVisuals.spacing),
                                        ) {
                                            if (actions.isNotEmpty()) {
                                                actions.forEachIndexed { index, action ->
                                                    Surface(
                                                        enabled = interactive,
                                                        shape = actionVisuals.shapeFor(index, actions.size),
                                                        color = actionVisuals.containerColor,
                                                        onClick = {
                                                            island.performCurrentNotificationAction(
                                                                key = sources.notificationKey,
                                                                action = action,
                                                                onUnavailable = controlActions?.let { it::notificationActionUnavailable },
                                                            )
                                                        },
                                                    ) {
                                                        Text(
                                                            action.title,
                                                            modifier = Modifier.padding(horizontal = customActionPadding, vertical = 10.dp),
                                                            color = actionVisuals.contentColor,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            } else if (preview) {
                                                previewActionLabels.forEachIndexed { index, label ->
                                                    Surface(
                                                        enabled = false,
                                                        shape = actionVisuals.shapeFor(index, previewActionLabels.size),
                                                        color = actionVisuals.containerColor,
                                                        onClick = {},
                                                    ) {
                                                        Text(
                                                            label,
                                                            modifier = Modifier.padding(horizontal = customActionPadding, vertical = 10.dp),
                                                            color = actionVisuals.contentColor,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (preview && onSelectComponent != null) {
                    val selected = selectedComponentId == component.id
                    val border = if (selected) MaterialTheme.colorScheme.primary else Color(0x33FFFFFF)
                    Box(Modifier.fillMaxWidth().border(if (selected) 2.dp else 1.dp, border, RoundedCornerShape(8.dp))) {
                        content()
                        Box(
                            Modifier.matchParentSize()
                                .clickable(role = Role.Button) { onSelectComponent(component.id) }
                                .semantics { contentDescription = "Edit ${component.kind.label.lowercase()}" },
                        )
                    }
                } else {
                    content()
                }
            }
        }
    }
}

@Composable
internal fun CustomNotificationContentView(
    remoteViews: RemoteViews?,
    interactive: Boolean,
    preview: Boolean,
    modifier: Modifier = Modifier,
) {
    if (remoteViews == null) {
        if (preview) {
            Box(
                modifier = modifier
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "Notification content",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        return
    }
    val baseContext = LocalContext.current
    val themedContext = remember(baseContext) { darkNotificationViewContext(baseContext) }
    AndroidView(
        factory = { FrameLayout(it) },
        update = { container ->
            if (container.tag === remoteViews) return@AndroidView
            container.tag = remoteViews
            container.removeAllViews()
            val inflated = runCatching { remoteViews.apply(themedContext, container) }.getOrNull()
            if (inflated != null) {
                val existingLp = inflated.layoutParams
                val height = if (existingLp != null && existingLp.height > 0) {
                    existingLp.height
                } else {
                    ViewGroup.LayoutParams.WRAP_CONTENT
                }
                container.addView(
                    inflated,
                    FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height),
                )
                if (!interactive) disableRemoteViewInteraction(inflated)
            }
        },
        modifier = modifier.clipToBounds(),
    )
}

internal fun darkNotificationViewContext(base: Context): Context {
    val config = Configuration(base.resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or Configuration.UI_MODE_NIGHT_YES
    }
    val nightContext = runCatching { base.createConfigurationContext(config) }.getOrDefault(base)
    return ContextThemeWrapper(nightContext, android.R.style.Theme_DeviceDefault)
}

private fun disableRemoteViewInteraction(view: View) {
    view.isClickable = false
    view.isFocusable = false
    view.isLongClickable = false
    if (view is ViewGroup) {
        view.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        for (i in 0 until view.childCount) {
            disableRemoteViewInteraction(view.getChildAt(i))
        }
    }
}
