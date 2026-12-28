package ca.saboor.larpdot.service

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.FileNotFoundException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class CustomIslandPosition(val label: String) {
    LEFT("Left wing"),
    RIGHT("Right wing"),
    MAIN("Expanded island"),
    EXPANDED_LEFT("Expanded left wing"),
    EXPANDED_RIGHT("Expanded right wing");

    val isExpandedWing get() = this == EXPANDED_LEFT || this == EXPANDED_RIGHT
    val minWidth get() = when {
        this == MAIN -> 80
        isExpandedWing -> 36
        else -> 24
    }
    val maxWidth get() = when {
        this == MAIN -> 440
        isExpandedWing -> 140
        else -> 160
    }
    val defaultWidth get() = when {
        this == MAIN -> 300
        isExpandedWing -> 44
        else -> 64
    }
    val defaultHeight get() = when {
        this == MAIN -> 150
        isExpandedWing -> 44
        else -> 24
    }
}

internal enum class CustomIslandIcon(val label: String) {
    APPS("Apps"), MUSIC("Music"), FLASHLIGHT("Flashlight"), BATTERY("Battery"),
    HEADPHONES("Headphones"), TIMER("Timer"), CALL("Phone"), STAR("Star"),
    NAVIGATION("Navigation"), NOTIFICATIONS("Notifications"), HOME("Home"), PHOTO("Photos"),
    ANDROID("Android"), AUDIO_TRACK("Audio track"), BATTERY_ALERT("Low battery"), BATTERY_SAVER("Battery saver"),
    BLUETOOTH("Bluetooth"), BRIGHTNESS("Brightness"), BUBBLES("Bubbles"), BUG("Bug"), CAR("Car"),
    HOURGLASS("Hourglass"), DOWNLOAD("Download"), EARBUDS("Earbuds"), GAME("Game"), HEARING("Hearing"),
    KEYBOARD("Keyboard"), LAPTOP("Laptop"), LAYERS("Layers"), LOCK("Lock"), MIC("Microphone"),
    MOUSE("Mouse"), PALETTE("Palette"), PAUSE("Pause"), PHONE("Mobile phone"), PIN("Pin"), PLAY("Play"),
    POWER("Power"), SCREENSHOT("Screenshot"), SEARCH("Search"), SECURITY("Security"), SETTINGS("Settings"),
    SHARE("Share"), SHUFFLE("Shuffle"), SPEAKER("Speaker"), SPEED("Speed"), SUN("Sun"), TV("TV"),
    UPLOAD("Upload"), USB("USB"), VIBRATION("Vibration"), VOLUME("Volume"), VOLUME_OFF("Muted"), WATCH("Watch"),
    WAVEFORM("Waveform"),
}

internal enum class CustomIslandVisibility(val label: String) {
    ALWAYS("Always"), CONDITIONAL("Condition"), IDLE("Idle"), SWIPE_DOWN("Swipe down"),
}

internal enum class CustomIslandCondition(val label: String) {
    MUSIC("Music"), FLASHLIGHT("Flashlight"), LIVE_ACTIVITY("Live activity"), NOTIFICATION("Notification"),
}

internal enum class CustomIslandImage(val label: String) {
    APP_ICON("App Icon"),
    NOTIFICATION_ICON("Notification Icon"),
    ALBUM_ART("Album Art"),
    NOTIFICATION_IMAGE("Notification Image"),
}

internal enum class CustomColorMode(val label: String) {
    MATERIAL_YOU(SYSTEM_COLOR_LABEL),
    DOMINANT("App Color"),
    CUSTOM("Custom"),
}

internal data class CustomIslandColor(
    val mode: CustomColorMode = CustomColorMode.MATERIAL_YOU,
    val rgb: Int = 0xFFFFFF,
)

internal enum class CustomIslandTapAction(val label: String) {
    EXPAND("Expand"), OPEN_APP("Open App"), OPEN_NOTIFICATION("Open Notification"),
    RUN_NOTIFICATION_ACTION("Run Notification Action"), NONE("None"),
}

internal data class CustomIslandSlot(
    val icon: CustomIslandIcon? = null,
    val widgetId: Int? = null,
    val widgetProvider: String? = null,
    val width: Int,
    val height: Int,
    val colorKey: WidgetColorKey? = null,
    val spanFullIsland: Boolean = false,
    val paddingX: Int = 8,
    val paddingY: Int = 8,
    val image: CustomIslandImage? = null,
    val text: String? = null,
    val textStyle: CustomTextStyle = CustomTextStyle(size = 12, alignment = CustomTextAlignment.CENTER),
    val iconColor: CustomIslandColor = CustomIslandColor(),
    val autoWidth: Boolean = true,
) {
    val hasContent get() = icon != null || widgetId != null || widgetProvider != null || image != null || !text.isNullOrBlank()
    val supportsIconColor get() = icon != null || image == CustomIslandImage.NOTIFICATION_ICON
}

internal data class WidgetColorKey(val rgb: Int = 0, val tolerancePercent: Int = 10)

internal enum class CustomComponentKind(val label: String, val image: CustomIslandImage? = null) {
    WIDGET("Widget"), TEXT("Text"), BUTTONS("Buttons"),
    ALBUM_ART("Album Art", CustomIslandImage.ALBUM_ART),
    NOTIFICATION_IMAGE("Notification Image", CustomIslandImage.NOTIFICATION_IMAGE),
    APP_ICON("App Icon", CustomIslandImage.APP_ICON),
    NOTIFICATION_ICON("Notification Icon", CustomIslandImage.NOTIFICATION_ICON),
    NOTIFICATION_CONTENT("Notification Content"),
}

internal enum class CustomTextAlignment { START, CENTER, END }

internal data class CustomTextStyle(
    val size: Int = 14,
    val rgb: Int = 0xFFFFFF,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val alignment: CustomTextAlignment = CustomTextAlignment.START,
    val colorMode: CustomColorMode = CustomColorMode.CUSTOM,
) {
    val colorChoice get() = CustomIslandColor(mode = colorMode, rgb = rgb)
}

internal data class CustomIslandComponent(
    val id: String = UUID.randomUUID().toString(),
    val kind: CustomComponentKind,
    val widgetId: Int? = null,
    val widgetProvider: String? = null,
    val height: Int = 150,
    val text: String = "",
    val colorKey: WidgetColorKey? = null,
    val textStyle: CustomTextStyle? = CustomTextStyle(),
    val buttonStyle: OverlayPreferences.PlaybackControlsStyle = OverlayPreferences.PlaybackControlsStyle(),
    val pageId: String = "",
)

internal enum class CustomUpdateField(val label: String, val description: String) {
    TITLE("Title", "Only when the notification title changes."),
    CONTENT("Content", "Only when the notification body changes."),
    PROGRESS("Progress", "Only when the progress bar changes, appears or disappears."),
    ACTIONS("Actions", "Only when the notification’s action labels change."),
    SENDER("Sender", "Only when the latest sender in a conversation changes."),
    MESSAGES("Messages", "Only when the recent messages in a conversation change."),
    CHANNEL("Channel", "Only when the app moves the notification to another channel."),
}

internal data class CustomUpdateFilter(
    val fields: Set<CustomUpdateField> = emptySet(),
    val captures: Set<String> = emptySet(),
) {
    val anyUpdate get() = fields.isEmpty() && captures.isEmpty()
}

internal data class CustomIsland(
    val id: String,
    val name: String = "",
    val left: CustomIslandSlot = CustomIslandPosition.LEFT.emptySlot(),
    val right: CustomIslandSlot = CustomIslandPosition.RIGHT.emptySlot(),
    val main: CustomIslandSlot = CustomIslandPosition.MAIN.emptySlot(),
    val expandedLeft: CustomIslandSlot = CustomIslandPosition.EXPANDED_LEFT.emptySlot(),
    val expandedRight: CustomIslandSlot = CustomIslandPosition.EXPANDED_RIGHT.emptySlot(),
    val visibility: CustomIslandVisibility = CustomIslandVisibility.IDLE,
    val condition: CustomIslandCondition = CustomIslandCondition.MUSIC,
    val activityKind: ca.saboor.larpdot.notification.NotificationActivityKind? = null,
    val notificationRule: CustomNotificationRule = CustomNotificationRule(),
    val components: List<CustomIslandComponent> = emptyList(),
    val tapAction: CustomIslandTapAction = CustomIslandTapAction.EXPAND,
    val notificationActionTitle: String = "",
    val tapAppPackage: String? = null,
    val backgroundStyle: OverlayPreferences.ExpandedBackgroundStyle = OverlayPreferences.ExpandedBackgroundStyle.NONE,
    val backgroundImage: CustomIslandImage? = null,
    val backgroundColor: OverlayPreferences.IslandBackgroundColorSetting = OverlayPreferences.IslandBackgroundColorSetting(),
    val alertMode: ca.saboor.larpdot.notification.AutoAlertMode? = null,
    val alwaysShowSecondaryInfo: Boolean = false,
    val collapseRightWing: Boolean = false,
    val showCampfire: Boolean = false,
    val updateAlertMode: ca.saboor.larpdot.notification.AutoAlertMode? = null,
    val extraPages: List<String> = emptyList(),
    val updateFilter: CustomUpdateFilter = CustomUpdateFilter(),
) {
    // Edits replace the affected island via copy(). Reuse the other islands'
    // local JSON across saves without keeping deleted layouts in a global cache.
    val storageJson: String by lazy {
        CustomIslandJsonCodec.encodeIsland(this, includeWidgets = true, includeIds = true).toString()
    }

    // An empty ID is the original page, including in configurations saved before pages existed.
    val pageIds get() = listOf("") + extraPages
    fun componentsOnPage(pageId: String) = if (extraPages.isEmpty()) components else components.filter { it.pageId == pageId }
    fun withoutPage(pageId: String): CustomIsland {
        val index = extraPages.indexOf(pageId)
        if (index < 0) return this
        val previous = extraPages.getOrNull(index - 1).orEmpty()
        val (moved, kept) = components.partition { it.pageId == pageId }
        return copy(extraPages = extraPages - pageId, components = kept + moved.map { it.copy(pageId = previous) })
    }

    val expandedComponents get() = components
    val usesCampfire get() = isSwipeDownOnly && showCampfire
    val hasExpandedContent get() = extraPages.isNotEmpty() || usesCampfire || expandedComponents.isNotEmpty() || expandedLeft.hasContent || expandedRight.hasContent
    val widgetIds get() = listOfNotNull(left.widgetId, right.widgetId) + expandedComponents.mapNotNull { it.widgetId }
    val widgetProviders get() =
        listOfNotNull(left.widgetProvider, right.widgetProvider) + expandedComponents.mapNotNull { it.widgetProvider }

    val effectiveAlertMode: ca.saboor.larpdot.notification.AutoAlertMode
        get() = alertMode ?: if (
            visibility == CustomIslandVisibility.CONDITIONAL &&
            condition == CustomIslandCondition.NOTIFICATION
        ) {
            ca.saboor.larpdot.notification.AutoAlertMode.ANNOUNCE
        } else {
            ca.saboor.larpdot.notification.AutoAlertMode.OFF
        }

    val effectiveUpdateAlertMode get() = updateAlertMode ?: effectiveAlertMode

    val isSwipeDownOnly get() = visibility == CustomIslandVisibility.SWIPE_DOWN
    val hasContent get() = if (isSwipeDownOnly) hasExpandedContent else left.hasContent || right.hasContent || hasExpandedContent
    val effectiveBackgroundImage: CustomIslandImage get() = backgroundImage ?: defaultBackgroundImage()

    fun defaultBackgroundImage(): CustomIslandImage = when {
        visibility == CustomIslandVisibility.CONDITIONAL && condition == CustomIslandCondition.NOTIFICATION ->
            CustomIslandImage.NOTIFICATION_IMAGE
        visibility == CustomIslandVisibility.CONDITIONAL && condition == CustomIslandCondition.LIVE_ACTIVITY ->
            CustomIslandImage.APP_ICON
        visibility == CustomIslandVisibility.CONDITIONAL && condition == CustomIslandCondition.MUSIC ->
            CustomIslandImage.ALBUM_ART
        associatedAppPackage() != null -> CustomIslandImage.APP_ICON
        else -> CustomIslandImage.ALBUM_ART
    }
    fun associatedAppPackage(resolveWidgetPackage: (Int) -> String? = { null }): String? =
        notificationRule.sourcePackages.firstOrNull()
            ?: tapAppPackage?.takeIf(String::isNotBlank)
            ?: widgetIds.firstNotNullOfOrNull { id -> resolveWidgetPackage(id)?.takeIf(String::isNotBlank) }
            ?: widgetProviders.firstOrNull()?.substringBefore('/')

    fun slot(position: CustomIslandPosition) = when (position) {
        CustomIslandPosition.LEFT -> left
        CustomIslandPosition.RIGHT -> right
        CustomIslandPosition.MAIN -> main
        CustomIslandPosition.EXPANDED_LEFT -> expandedLeft
        CustomIslandPosition.EXPANDED_RIGHT -> expandedRight
    }

    fun withSlot(position: CustomIslandPosition, value: CustomIslandSlot) = when (position) {
        CustomIslandPosition.LEFT -> copy(left = value)
        CustomIslandPosition.RIGHT -> copy(right = value)
        CustomIslandPosition.MAIN -> copy(main = value)
        CustomIslandPosition.EXPANDED_LEFT -> copy(expandedLeft = value)
        CustomIslandPosition.EXPANDED_RIGHT -> copy(expandedRight = value)
    }
}

internal data class CustomIslandWidgetLabels(
    val label: String,
    val appName: String? = null,
)

internal data class CustomIslandDisplayInfo(
    val title: String,
    val subtitle: String,
    val fallbackTitle: String = title,
)

internal fun CustomIsland.customName(): String? =
    name.trim().takeIf { it.isNotEmpty() && !it.equals("Custom island", ignoreCase = true) }

internal fun CustomIsland.notificationFilterSummary(): String? {
    val conditions = notificationRule.effectiveConditions.filter { it.pattern.isNotBlank() }
    if (conditions.isNotEmpty()) {
        val first = conditions.first()
        val trimmed = first.pattern.trim().take(20)
        val negated = first.operator == CustomNotificationOperator.NOT_CONTAINS
        val formatted = when (first.field) {
            CustomNotificationField.TITLE -> if (negated) "Title ≠ \"$trimmed\"" else "Title: \"$trimmed\""
            CustomNotificationField.TEXT -> if (negated) "Text ≠ \"$trimmed\"" else "Text: \"$trimmed\""
            CustomNotificationField.CHANNEL -> if (negated) "Channel ≠ $trimmed" else "Channel: $trimmed"
        }
        return if (conditions.size > 1) "$formatted +${conditions.size - 1}" else formatted
    }
    if (notificationRule.matchChannel && notificationRule.channelId.isNotBlank()) {
        val channelText = "Channel: ${notificationRule.channelId.trim().take(20)}"
        return if (notificationRule.requireCustomContent) "$channelText • Custom content" else channelText
    }
    if (notificationRule.requireCustomContent) {
        return "Has custom notification content"
    }
    return null
}

internal fun CustomIsland.modeLabel(): String = when (visibility) {
    CustomIslandVisibility.ALWAYS -> "Always"
    CustomIslandVisibility.IDLE -> "Idle"
    CustomIslandVisibility.SWIPE_DOWN -> "Swipe down"
    CustomIslandVisibility.CONDITIONAL -> "Condition • ${condition.label}"
}

internal fun customIslandDisplayInfo(
    island: CustomIsland,
    resolveAppName: ((String) -> String?)? = null,
    resolveWidgetPackage: ((Int) -> String?)? = null,
    resolveWidget: (Int) -> CustomIslandWidgetLabels?,
): CustomIslandDisplayInfo {
    val explicitName = island.customName()
    val associatedPkg = if (resolveAppName != null) {
        island.associatedAppPackage { id -> resolveWidgetPackage?.invoke(id) }
    } else null
    val appName = associatedPkg?.let { resolveAppName?.invoke(it) }?.trim()?.takeIf(String::isNotEmpty)
    val activityKindLabel = if (
        island.visibility == CustomIslandVisibility.CONDITIONAL &&
        island.condition == CustomIslandCondition.LIVE_ACTIVITY
    ) {
        island.activityKind?.name?.lowercase()?.replace('_', ' ')?.replaceFirstChar { it.titlecase() }
    } else null
    val usesNotificationRule = island.visibility == CustomIslandVisibility.CONDITIONAL &&
        island.condition == CustomIslandCondition.NOTIFICATION
    val filterSummary = if (usesNotificationRule) island.notificationFilterSummary() else null
    val mode = if (activityKindLabel != null) "${island.modeLabel()} • $activityKindLabel" else island.modeLabel()
    val mainWidgetId = island.expandedComponents.firstNotNullOfOrNull { it.widgetId }
    val mainWidget = mainWidgetId?.let(resolveWidget)
    val leftWidget = if (!island.isSwipeDownOnly) island.left.widgetId?.let(resolveWidget) else null
    val rightWidget = if (!island.isSwipeDownOnly) island.right.widgetId?.let(resolveWidget) else null
    val leftLabel = if (island.isSwipeDownOnly) null else {
        island.left.widgetId?.let { leftWidget?.label ?: "Widget" }
            ?: island.left.icon?.label
            ?: island.left.image?.label
            ?: island.left.text?.trim()?.takeIf(String::isNotEmpty)?.take(24)
    }
    val rightLabel = if (island.isSwipeDownOnly) null else {
        island.right.widgetId?.let { rightWidget?.label ?: "Widget" }
            ?: island.right.icon?.label
            ?: island.right.image?.label
            ?: island.right.text?.trim()?.takeIf(String::isNotEmpty)?.take(24)
    }
    val wingSummary = when {
        leftLabel != null && rightLabel != null -> "L: $leftLabel, R: $rightLabel"
        leftLabel != null -> "Left: $leftLabel"
        rightLabel != null -> "Right: $rightLabel"
        else -> null
    }

    val fallbackTitle = when {
        mainWidgetId != null -> mainWidget?.label ?: "Expanded widget"
        appName != null -> appName
        island.isSwipeDownOnly -> "Campfire"
        island.hasExpandedContent -> when {
            leftLabel != null && rightLabel != null -> "$leftLabel • $rightLabel"
            leftLabel != null -> leftLabel
            rightLabel != null -> rightLabel
            activityKindLabel != null -> activityKindLabel
            else -> "Expanded island"
        }
        leftLabel != null && rightLabel != null -> "$leftLabel • $rightLabel"
        leftLabel != null -> leftLabel
        rightLabel != null -> rightLabel
        activityKindLabel != null -> activityKindLabel
        else -> "Empty island"
    }
    val title = explicitName ?: fallbackTitle

    val details = buildList {
        add(mode)
        if (usesNotificationRule) {
            val appCount = island.notificationRule.sourcePackages.size
            if (appCount > 1) add("$appCount apps")
        }
        if (appName != null && !title.contains(appName, ignoreCase = true) && mainWidget?.appName != appName) {
            add(appName)
        }
        filterSummary?.let(::add)
        when {
            mainWidgetId != null -> {
                mainWidget?.appName?.takeIf { it.isNotBlank() && it != mainWidget.label && it != title }?.let(::add)
                add(when {
                    !island.main.autoWidth -> "${island.main.width}×${island.main.height} dp"
                    island.isSwipeDownOnly -> "Full width"
                    else -> "Fit content"
                })
                if (island.main.spanFullIsland) add("Full island")
                wingSummary?.let(::add)
            }
            island.hasExpandedContent -> {
                if (wingSummary != null &&
                    title != "$leftLabel • $rightLabel" &&
                    title != leftLabel &&
                    title != rightLabel
                ) {
                    add(wingSummary)
                }
            }
            island.left.image != null || island.right.image != null -> {
                if (explicitName != null || appName != null) {
                    wingSummary?.let(::add)
                }
            }
            leftLabel != null || rightLabel != null -> {
                when {
                    island.left.widgetId != null && island.right.widgetId != null -> add("Left & Right widgets")
                    island.left.widgetId != null -> {
                        leftWidget?.appName?.takeIf { it.isNotBlank() && it != leftLabel && it != appName }?.let(::add)
                        add("Left • ${island.left.width} dp")
                    }
                    island.right.widgetId != null -> {
                        rightWidget?.appName?.takeIf { it.isNotBlank() && it != rightLabel && it != appName }?.let(::add)
                        add("Right • ${island.right.width} dp")
                    }
                    leftLabel != null && rightLabel != null -> {
                        if (explicitName != null || appName != null) add(wingSummary!!) else add("Left & Right icons")
                    }
                    leftLabel != null -> {
                        if (explicitName != null || appName != null) add(wingSummary!!) else add("Left icon")
                    }
                    else -> {
                        if (explicitName != null || appName != null) add(wingSummary!!) else add("Right icon")
                    }
                }
            }
            else -> add("Tap to add widget")
        }
    }

    return CustomIslandDisplayInfo(
        title = title,
        subtitle = details.joinToString(" • "),
        fallbackTitle = fallbackTitle,
    )
}

private fun CustomIslandPosition.emptySlot() = CustomIslandSlot(width = defaultWidth, height = defaultHeight)

internal data class PendingIslandWidget(
    val islandId: String,
    val position: CustomIslandPosition,
    val widgetId: Int,
    val pageId: String = "",
)

private val defaultCampfire = CustomIsland(
    id = "campfire", visibility = CustomIslandVisibility.SWIPE_DOWN, showCampfire = true,
)

internal data class CustomIslandSettings(
    val islands: List<CustomIsland> = emptyList(),
    val activeIds: Set<String> = emptySet(),
    val swipeDownId: String? = null,
    val pending: PendingIslandWidget? = null,
) {
    val activeIslands: List<CustomIsland> by lazy {
        islands.filter { it.id in activeIds && !it.isSwipeDownOnly && it.hasContent }
    }
    val activeIsland: CustomIsland? get() = activeIslands.firstOrNull()
    val swipeDownIsland: CustomIsland? by lazy {
        islands.firstOrNull { it.id == swipeDownId && it.isSwipeDownOnly && it.hasExpandedContent }
    }
    val existingSwipeDownIsland: CustomIsland? by lazy {
        islands.firstOrNull { it.isSwipeDownOnly }
    }
    val usesNotificationContentView: Boolean by lazy {
        islands.any { island ->
            island.expandedComponents.any { it.kind == CustomComponentKind.NOTIFICATION_CONTENT }
        }
    }
    fun isActive(islandId: String): Boolean = activeIslands.any { it.id == islandId }
    fun canUseSwipeDownVisibility(islandId: String): Boolean =
        islands.none { it.id != islandId && it.isSwipeDownOnly }

    // A saved island without a swipeDownId is an explicit opt-out. Seed only a
    // missing slot, leaving existing widgets and the separate layout choice alone.
    fun withDefaultCampfire(): CustomIslandSettings {
        if (existingSwipeDownIsland != null) return this
        val campfire = if (islands.none { it.id == defaultCampfire.id }) defaultCampfire
            else defaultCampfire.copy(id = UUID.randomUUID().toString())
        return copy(islands = islands + campfire, swipeDownId = campfire.id)
    }

    fun withSwipeDownEnabled(enabled: Boolean): CustomIslandSettings {
        if (!enabled) return copy(swipeDownId = null)
        val slot = existingSwipeDownIsland ?: return withDefaultCampfire()
        if (slot.hasExpandedContent) return copy(swipeDownId = slot.id)
        // Enabling a completely empty layout needs something to show.
        return copy(
            islands = islands.map { if (it.id == slot.id) it.copy(showCampfire = true) else it },
            swipeDownId = slot.id,
        )
    }
}

internal fun enforceSingleSwipeDownIsland(
    islands: List<CustomIsland>,
    preferredId: String? = null,
): List<CustomIsland> {
    val keeperId = islands.firstOrNull { it.id == preferredId && it.isSwipeDownOnly }?.id
        ?: islands.firstOrNull { it.isSwipeDownOnly }?.id
        ?: return islands
    return islands.map { island ->
        if (island.isSwipeDownOnly && island.id != keeperId) {
            island.copy(visibility = CustomIslandVisibility.IDLE)
        } else island
    }
}

internal data class CustomIslandAppGroup<T>(
    val packageName: String?,
    val appName: String,
    val items: List<T>,
)

internal fun <T> groupByApp(
    items: List<T>,
    packageOf: (T) -> String?,
    resolveAppName: (String) -> String,
    generalLabel: String = "General",
): List<CustomIslandAppGroup<T>> {
    if (items.isEmpty()) return emptyList()
    val grouped = linkedMapOf<String?, MutableList<T>>()
    for (item in items) {
        val pkg = packageOf(item)?.trim()?.takeIf(String::isNotBlank)
        grouped.getOrPut(pkg) { mutableListOf() }.add(item)
    }
    val appGroups = grouped.entries
        .filter { it.key != null }
        .map { (pkg, groupItems) ->
            val name = resolveAppName(pkg!!).ifBlank { pkg }
            CustomIslandAppGroup(packageName = pkg, appName = name, items = groupItems)
        }
        .sortedBy { it.appName.lowercase() }
    val generalGroup = grouped[null]?.let {
        listOf(CustomIslandAppGroup(packageName = null, appName = generalLabel, items = it))
    }.orEmpty()
    return appGroups + generalGroup
}

internal fun swapCustomIslands(
    islands: List<CustomIsland>,
    firstId: String,
    secondId: String,
): List<CustomIsland> {
    if (firstId == secondId || islands.size < 2) return islands
    val firstIndex = islands.indexOfFirst { it.id == firstId }
    val secondIndex = islands.indexOfFirst { it.id == secondId }
    if (firstIndex < 0 || secondIndex < 0) return islands
    return islands.toMutableList().apply {
        val tmp = this[firstIndex]
        this[firstIndex] = this[secondIndex]
        this[secondIndex] = tmp
    }
}

internal fun reorderCustomIslands(
    islands: List<CustomIsland>,
    id: String,
    delta: Int,
): List<CustomIsland> {
    if (delta == 0 || islands.size < 2) return islands
    val index = islands.indexOfFirst { it.id == id }
    if (index < 0) return islands
    val targetIndex = (index + delta).coerceIn(0, islands.lastIndex)
    if (targetIndex == index) return islands
    return islands.toMutableList().apply {
        val item = removeAt(index)
        add(targetIndex, item)
    }
}

internal fun cloneCustomIslandForDuplicate(
    source: CustomIsland,
    existingIslands: List<CustomIsland>,
): CustomIsland {
    val (portable, _) = CustomIslandPresetCodec.stripDeviceLocalWidgets(source)
    val baseName = portable.name.trim()
    val copiedName = if (baseName.isNotEmpty()) {
        val suffix = " (Copy)"
        val maxBase = (48 - suffix.length).coerceAtLeast(1)
        "${baseName.take(maxBase)}$suffix"
    } else ""
    val targetVisibility = if (
        portable.isSwipeDownOnly &&
        existingIslands.any { it.isSwipeDownOnly }
    ) {
        CustomIslandVisibility.IDLE
    } else {
        portable.visibility
    }
    return portable.copy(
        id = UUID.randomUUID().toString(),
        name = copiedName,
        visibility = targetVisibility,
        components = portable.expandedComponents.map { component ->
            component.copy(id = UUID.randomUUID().toString())
        },
    )
}

internal object CustomIslandStore {
    private lateinit var file: AtomicFile
    private val mutableSettings = MutableStateFlow(CustomIslandSettings())
    val settings = mutableSettings.asStateFlow()
    fun initialize(context: Context): Boolean {
        val savedFile = File(context.noBackupFilesDir, "custom-islands.json")
        file = AtomicFile(savedFile)
        return runCatching {
            CustomIslandJsonCodec.decodeSettings(file.readFully().toString(Charsets.UTF_8))
        }.recoverCatching { error ->
            if (error !is FileNotFoundException || savedFile.exists() || File("${savedFile.path}.bak").exists()) {
                throw error
            }
            CustomIslandSettings()
        }.onSuccess { mutableSettings.value = it.withDefaultCampfire() }
            .onFailure { Log.w("CustomIslands", "Could not read saved islands", it) }.isSuccess
    }

    fun create(name: String = ""): String? {
        val island = CustomIsland(
            id = UUID.randomUUID().toString(), name = name.trim().take(48),
            visibility = CustomIslandVisibility.CONDITIONAL, condition = CustomIslandCondition.NOTIFICATION,
        )
        return island.id.takeIf { save(settings.value.copy(islands = settings.value.islands + island)) }
    }

    fun openSwipeDownEditor(): String? {
        val previous = settings.value
        previous.existingSwipeDownIsland?.let { return it.id }
        val updated = previous.withDefaultCampfire()
        return updated.swipeDownId.takeIf { save(updated) }
    }

    fun duplicate(id: String): String? {
        val previous = settings.value
        val sourceIndex = previous.islands.indexOfFirst { it.id == id }
        if (sourceIndex < 0) return null
        val duplicated = cloneCustomIslandForDuplicate(previous.islands[sourceIndex], previous.islands)
        val updated = previous.islands.toMutableList().apply {
            add(sourceIndex + 1, duplicated)
        }
        return duplicated.id.takeIf { save(previous.copy(islands = updated)) }
    }

    fun addFromPreset(preset: CustomIslandPreset): String? = addFromPresets(listOf(preset)).singleOrNull()

    fun addFromPresets(presets: List<CustomIslandPreset>): List<String> {
        if (presets.isEmpty() || presets.any { it.island.widgetProviders.isNotEmpty() }) return emptyList()
        val previous = settings.value
        val islands = previous.islands.toMutableList()
        val ids = presets.map { preset ->
            // Only a swipe-down layout can replace the starter. Keep configured or pending widgets.
            val starter = if (preset.island.isSwipeDownOnly) {
                islands.firstOrNull { it.isSwipeDownOnly }?.takeIf {
                    previous.pending?.islandId != it.id &&
                        (it == defaultCampfire || it == CustomIsland(id = it.id, visibility = CustomIslandVisibility.SWIPE_DOWN))
                }
            } else null
            if (starter != null) islands.remove(starter)
            val imported = preset.instantiateForStore(islands)
            val island = if (starter == null) imported else imported.copy(id = starter.id)
            islands += island
            island.id
        }
        return if (save(previous.copy(islands = islands))) ids else emptyList()
    }

    fun replacePortableIslands(
        islands: List<CustomIsland>,
        activeIds: Set<String>,
        swipeDownId: String?,
    ): Boolean {
        val previous = settings.value
        val normalized = enforceSingleSwipeDownIsland(
            islands = islands.map { island -> CustomIslandPresetCodec.stripDeviceLocalWidgets(island).first },
            preferredId = swipeDownId,
        )
        val validIds = normalized.map { it.id }.toSet()
        val resolvedSwipeDown = swipeDownId?.takeIf { id ->
            normalized.any { it.id == id && it.isSwipeDownOnly }
        }
        val resolvedActive = activeIds.filter { id ->
            id in validIds && normalized.any { it.id == id && !it.isSwipeDownOnly && it.hasContent }
        }.toSet()
        val updated = CustomIslandSettings(
            islands = normalized,
            activeIds = resolvedActive,
            swipeDownId = resolvedSwipeDown,
            pending = null,
        ).withDefaultCampfire()
        if (!save(updated)) return false
        previous.islands.flatMap { it.widgetIds }.forEach(CustomIslandWidgets::delete)
        CustomIslandWidgets.delete(previous.pending?.widgetId)
        return true
    }

    fun rename(id: String, name: String) {
        val newName = name.trim().take(48)
        updateIsland(id) { it.copy(name = newName) }
    }

    fun setVisibility(id: String, visibility: CustomIslandVisibility) {
        val previous = settings.value
        val island = previous.islands.firstOrNull { it.id == id } ?: return
        if (island.isSwipeDownOnly || visibility == CustomIslandVisibility.SWIPE_DOWN) return
        updateIsland(id) { it.copy(visibility = visibility) }
    }

    fun setCondition(id: String, condition: CustomIslandCondition) {
        updateIsland(id) { it.copy(condition = condition) }
    }

    fun setAlertMode(id: String, mode: ca.saboor.larpdot.notification.AutoAlertMode) {
        updateIsland(id) { it.copy(alertMode = mode, updateAlertMode = it.effectiveUpdateAlertMode) }
    }

    fun setUpdateAlertMode(id: String, mode: ca.saboor.larpdot.notification.AutoAlertMode) {
        updateIsland(id) { it.copy(updateAlertMode = mode) }
    }

    fun setUpdateFilter(id: String, filter: CustomUpdateFilter) {
        updateIsland(id) { it.copy(updateFilter = filter) }
    }

    fun setCampfire(id: String, enabled: Boolean) = updateIsland(id) { it.copy(showCampfire = enabled) }

    fun setAlwaysShowSecondaryInfo(id: String, enabled: Boolean) {
        updateIsland(id) { it.copy(alwaysShowSecondaryInfo = enabled) }
    }

    fun setCollapseRightWing(id: String, enabled: Boolean) {
        updateIsland(id) { it.copy(collapseRightWing = enabled) }
    }

    fun setIslandActive(id: String, enabled: Boolean) {
        val previous = settings.value
        if (enabled) {
            if (previous.islands.any { it.id == id && !it.isSwipeDownOnly && it.hasContent }) {
                save(previous.copy(activeIds = previous.activeIds + id))
            }
        } else if (id in previous.activeIds) {
            save(previous.copy(activeIds = previous.activeIds - id))
        }
    }

    fun setActive(id: String?) {
        if (id == null) {
            save(settings.value.copy(activeIds = emptySet()))
        } else {
            setIslandActive(id, true)
        }
    }

    fun setSwipeDownEnabled(enabled: Boolean) {
        save(settings.value.withSwipeDownEnabled(enabled))
    }

    fun move(id: String, delta: Int) {
        val previous = settings.value
        val reordered = reorderCustomIslands(previous.islands, id, delta)
        if (reordered != previous.islands) {
            save(previous.copy(islands = reordered))
        }
    }

    fun swap(firstId: String, secondId: String) {
        val previous = settings.value
        val swapped = swapCustomIslands(previous.islands, firstId, secondId)
        if (swapped != previous.islands) {
            save(previous.copy(islands = swapped))
        }
    }

    fun remove(id: String) {
        val previous = settings.value
        val island = previous.islands.firstOrNull { it.id == id } ?: return
        if (island.isSwipeDownOnly) return
        val pending = previous.pending?.takeIf { it.islandId == id }
        if (save(previous.copy(
                islands = previous.islands.filterNot { it.id == id },
                activeIds = previous.activeIds - id,
                swipeDownId = previous.swipeDownId.takeUnless { it == id },
                pending = previous.pending.takeUnless { it == pending },
            ))
        ) {
            island.widgetIds.forEach(CustomIslandWidgets::delete)
            CustomIslandWidgets.delete(pending?.widgetId)
        }
    }

    fun setTapAction(id: String, action: CustomIslandTapAction) {
        updateIsland(id) { it.copy(tapAction = action) }
    }

    fun setNotificationActionTitle(id: String, title: String) {
        updateIsland(id) { it.copy(notificationActionTitle = title.take(150)) }
    }

    fun setTapAppPackage(id: String, packageName: String?) {
        updateIsland(id) { it.copy(tapAppPackage = packageName) }
    }

    fun setActivityKind(id: String, kind: ca.saboor.larpdot.notification.NotificationActivityKind?) {
        updateIsland(id) { it.copy(activityKind = kind) }
    }

    fun setNotificationRule(id: String, rule: CustomNotificationRule) {
        updateIsland(id) { it.copy(notificationRule = rule) }
    }

    fun setBackgroundStyle(id: String, style: OverlayPreferences.ExpandedBackgroundStyle) {
        updateIsland(id) { island ->
            val resolvedImage = if (style != OverlayPreferences.ExpandedBackgroundStyle.NONE && island.backgroundImage == null) {
                island.defaultBackgroundImage()
            } else {
                island.backgroundImage
            }
            island.copy(backgroundStyle = style, backgroundImage = resolvedImage)
        }
    }

    fun setBackgroundImage(id: String, image: CustomIslandImage) {
        updateIsland(id) { it.copy(backgroundImage = image) }
    }

    fun setBackgroundColor(id: String, color: OverlayPreferences.IslandBackgroundColorSetting) {
        updateIsland(id) { it.copy(backgroundStyle = OverlayPreferences.ExpandedBackgroundStyle.NONE, backgroundColor = color) }
    }

    fun setBackground(
        id: String,
        style: OverlayPreferences.ExpandedBackgroundStyle,
        image: CustomIslandImage?,
    ) {
        updateIsland(id) { it.copy(backgroundStyle = style, backgroundImage = image ?: it.backgroundImage) }
    }

    fun addPage(id: String): String? {
        val pageId = UUID.randomUUID().toString()
        val saved = updateIsland(id) { it.copy(extraPages = it.extraPages + pageId) }
        return if (saved) pageId else null
    }

    fun removePage(id: String, pageId: String) = updateIsland(id) { it.withoutPage(pageId) }

    fun editComponents(id: String, edit: (List<CustomIslandComponent>) -> List<CustomIslandComponent>) {
        val island = settings.value.islands.firstOrNull { it.id == id } ?: return
        val components = edit(island.expandedComponents)
        if (components == island.expandedComponents) return
        if (updateIsland(id) { it.copy(main = it.main.copy(widgetId = null, colorKey = null), components = components) }) {
            val kept = components.mapNotNull { it.widgetId }.toSet()
            island.expandedComponents.mapNotNull { it.widgetId }.filterNot { it in kept }.forEach(CustomIslandWidgets::delete)
        }
    }

    fun configureSlot(id: String, position: CustomIslandPosition, value: CustomIslandSlot) {
        val old = settings.value.islands.firstOrNull { it.id == id }?.slot(position) ?: return
        val widgetChanged = old.widgetId != value.widgetId
        val replacement = if (widgetChanged) value.copy(colorKey = null) else value
        if (updateIsland(id) { it.withSlot(position, replacement) } && widgetChanged) {
            CustomIslandWidgets.delete(old.widgetId)
        }
    }

    fun setWidgetColorKey(id: String, position: CustomIslandPosition, widgetId: Int, colorKey: WidgetColorKey?) {
        val slot = settings.value.islands.firstOrNull { it.id == id }?.slot(position) ?: return
        if (slot.widgetId == widgetId && slot.colorKey != colorKey) {
            configureSlot(id, position, slot.copy(colorKey = colorKey))
        }
    }

    fun setPending(pending: PendingIslandWidget?): Boolean = save(settings.value.copy(pending = pending))

    fun finishPending(pending: PendingIslandWidget): Boolean {
        val previous = settings.value
        if (previous.pending != pending) return false
        val island = previous.islands.firstOrNull { it.id == pending.islandId } ?: return false
        if (pending.position == CustomIslandPosition.MAIN) {
            val component = CustomIslandComponent(kind = CustomComponentKind.WIDGET, widgetId = pending.widgetId, height = island.main.height,
                pageId = pending.pageId.takeIf { it in island.extraPages }.orEmpty())
            val updated = island.copy(main = island.main.copy(widgetId = null, colorKey = null),
                components = island.expandedComponents + component)
            return save(previous.copy(islands = previous.islands.map { if (it.id == island.id) updated else it }, pending = null))
        }
        val old = island.slot(pending.position)
        val replacement = island.withSlot(pending.position, old.copy(icon = null, widgetId = pending.widgetId, colorKey = null, image = null, text = null))
        if (!save(previous.copy(
                islands = previous.islands.map { if (it.id == island.id) replacement else it },
                pending = null,
            ))
        ) return false
        CustomIslandWidgets.delete(old.widgetId)
        return true
    }

    private fun updateIsland(id: String, update: (CustomIsland) -> CustomIsland): Boolean {
        val previous = settings.value
        val island = previous.islands.firstOrNull { it.id == id } ?: return false
        val updated = update(island)
        return save(previous.copy(
            islands = previous.islands.map { if (it.id == id) updated else it },
            activeIds = if (updated.isSwipeDownOnly || !updated.hasContent) previous.activeIds - id else previous.activeIds,
            // An empty layout cannot open (see swipeDownIsland), but temporarily
            // hiding the overview must not lose the user's gesture preference.
            swipeDownId = previous.swipeDownId.takeUnless { it == id && !updated.isSwipeDownOnly },
        ))
    }

    private fun save(settings: CustomIslandSettings): Boolean = runCatching {
        val stream = file.startWrite()
        try {
            CustomIslandJsonCodec.writeSettings(settings, stream)
            file.finishWrite(stream)
        } catch (exception: Exception) {
            file.failWrite(stream)
            throw exception
        }
        mutableSettings.value = settings
    }.onFailure { Log.w("CustomIslands", "Could not save islands", it) }.isSuccess
}
