package ca.saboor.larpdot.service

import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivityKind
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonWriter
import java.io.OutputStream
import java.util.UUID

internal fun Collection<CustomNotification>.visibleForLockState(
    deviceLocked: Boolean,
    lockScreenPolicy: LockScreenNotificationPolicy = LockScreenNotificationPolicy(),
): Collection<CustomNotification> =
    if (deviceLocked) filter { it.isVisibleOnLockScreen(lockScreenPolicy) } else this

internal fun matchingCustomNotificationIds(
    customIslands: List<CustomIsland>,
    notifications: Collection<CustomNotification>,
    deviceLocked: Boolean,
    lockScreenPolicy: LockScreenNotificationPolicy = LockScreenNotificationPolicy(),
    isExiting: Boolean = false,
    isDismissed: (islandId: String, notificationKey: String) -> Boolean = { _, _ -> false },
): Set<String> {
    if (isExiting || customIslands.isEmpty() || notifications.isEmpty()) {
        return emptySet()
    }
    val visibleNotifications = notifications.visibleForLockState(deviceLocked, lockScreenPolicy)
    if (visibleNotifications.isEmpty()) return emptySet()
    return buildSet {
        for (island in customIslands) {
            val matched = island.matchingNotification(visibleNotifications) ?: continue
            if (!isDismissed(island.id, matched.key)) {
                add(island.id)
            }
        }
    }
}

internal fun announcingCustomIslandIds(
    customIslands: List<CustomIsland>,
    notifications: Collection<CustomNotification>,
    announcement: IslandAnnouncement?,
    deviceLocked: Boolean,
    lockScreenPolicy: LockScreenNotificationPolicy = LockScreenNotificationPolicy(),
    isExiting: Boolean = false,
): Set<String> {
    if (isExiting || announcement == null || customIslands.isEmpty() || notifications.isEmpty()) {
        return emptySet()
    }
    val visibleNotifications = notifications.visibleForLockState(deviceLocked, lockScreenPolicy)
    if (visibleNotifications.isEmpty()) return emptySet()
    return buildSet {
        for (island in customIslands) {
            if (island.visibility == CustomIslandVisibility.CONDITIONAL &&
                island.condition == CustomIslandCondition.NOTIFICATION &&
                island.id in announcement.customIslandIds &&
                island.matchingNotification(visibleNotifications)?.key == announcement.key
            ) {
                add(island.id)
            }
        }
    }
}

/**
 * Shared Gson JSON codec for CustomIsland models used by both on-disk store persistence
 * ([CustomIslandStore]) and portable preset/bundle sharing ([CustomIslandPresetCodec]).
 */
internal object CustomIslandJsonCodec {
    private fun settingsFields(settings: CustomIslandSettings): JsonObject = JsonObject().apply {
        add("activeIds", JsonArray().apply {
            settings.activeIds.forEach(::add)
        })
        settings.swipeDownId?.let { addProperty("swipeDown", it) }
        settings.pending?.let { pending ->
            add("pending", JsonObject().apply {
                addProperty("island", pending.islandId)
                addProperty("position", pending.position.name)
                addProperty("id", pending.widgetId)
                if (pending.pageId.isNotEmpty()) addProperty("page", pending.pageId)
            })
        }
    }

    fun encodeSettings(settings: CustomIslandSettings): JsonObject = settingsFields(settings).apply {
        add("islands", JsonArray().apply {
            settings.islands.forEach { island ->
                add(encodeIsland(island, includeWidgets = true, includeIds = true))
            }
        })
    }

    fun writeSettings(settings: CustomIslandSettings, stream: OutputStream) {
        // AtomicFile owns the stream. Flush the JSON without closing it before finishWrite.
        val writer = JsonWriter(stream.bufferedWriter(Charsets.UTF_8))
        writer.beginObject()
        for ((name, value) in settingsFields(settings).entrySet()) {
            writer.name(name).jsonValue(value.toString())
        }
        writer.name("islands").beginArray()
        settings.islands.forEach { writer.jsonValue(it.storageJson) }
        writer.endArray().endObject()
        writer.flush()
    }

    fun decodeSettings(raw: String): CustomIslandSettings {
        val root = JsonParser.parseString(raw).asJsonObject
        return decodeSettings(root)
    }

    fun decodeSettings(root: JsonObject): CustomIslandSettings {
        val saved = root.get("islands")?.takeIf(JsonElement::isJsonArray)?.asJsonArray
            ?: throw IllegalArgumentException("Missing islands array")
        val islands = saved.mapNotNull { elem ->
            val obj = elem.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
            if (obj.str("id").isBlank()) return@mapNotNull null
            decodeIsland(
                json = obj,
                includeWidgets = true,
                freshIds = false,
                defaultName = "Custom island",
            )
        }
        require(saved.size() == 0 || islands.isNotEmpty()) { "No valid islands in saved settings" }
        val pending = root.obj("pending")?.let { json ->
            val id = json.int("id", -1)
            val position = json.enumOrNull<CustomIslandPosition>("position")
            val islandId = json.str("island")
            if (id > 0 && position != null && islands.any { it.id == islandId }) {
                PendingIslandWidget(islandId, position, id, json.str("page"))
            } else null
        }
        val swipeDownId = root.str("swipeDown").takeIf(String::isNotBlank)
        val normalizedIslands = enforceSingleSwipeDownIsland(islands, preferredId = swipeDownId)
        val validIslandIds = normalizedIslands.map { it.id }.toSet()
        val activeIdsArray = root.get("activeIds")?.takeIf(JsonElement::isJsonArray)?.asJsonArray
        val decodedActiveIds = buildSet {
            activeIdsArray?.forEach { elem ->
                val id = elem.takeIf(JsonElement::isJsonPrimitive)?.asString.orEmpty()
                if (id in validIslandIds) add(id)
            }
        }
        return CustomIslandSettings(
            islands = normalizedIslands,
            activeIds = decodedActiveIds,
            swipeDownId = swipeDownId,
            pending = pending,
        )
    }

    fun encodeIsland(
        island: CustomIsland,
        includeWidgets: Boolean,
        includeIds: Boolean,
        includeWidgetProviders: Boolean = false,
    ): JsonObject = JsonObject().apply {
        if (includeIds) addProperty("id", island.id)
        addProperty("name", island.name)
        addProperty("visibility", island.visibility.name)
        addProperty("condition", island.condition.name)
        addProperty("tapAction", island.tapAction.name)
        if (includeIds || island.notificationActionTitle.isNotBlank()) {
            addProperty("notificationActionTitle", island.notificationActionTitle)
        }
        island.tapAppPackage?.let { addProperty("tapAppPackage", it) }
        island.activityKind?.let { addProperty("activityKind", it.name) }
        if (island.backgroundStyle != OverlayPreferences.ExpandedBackgroundStyle.NONE) {
            addProperty("backgroundStyle", island.backgroundStyle.name)
        }
        island.backgroundImage?.let { addProperty("backgroundImage", it.name) }
        if (island.backgroundColor.mode != OverlayPreferences.IslandBackgroundColorMode.DEFAULT) {
            addProperty("backgroundColor", island.backgroundColor.serialize())
        }
        island.alertMode?.let { addProperty("alertMode", it.name) }
        island.updateAlertMode?.let { addProperty("updateAlertMode", it.name) }
        if (island.updateFilter.fields.isNotEmpty()) {
            add("updateAlertFields", JsonArray().apply { island.updateFilter.fields.forEach { add(it.name) } })
        }
        if (island.updateFilter.captures.isNotEmpty()) {
            add("updateAlertCaptures", JsonArray().apply { island.updateFilter.captures.forEach(::add) })
        }
        if (island.usesCampfire) addProperty("showBrief", true)
        if (island.alwaysShowSecondaryInfo) addProperty("alwaysShowSecondaryInfo", true)
        if (island.collapseRightWing) addProperty("collapseRightWing", true)
        add("notificationRule", encodeNotificationRule(island.notificationRule))
        if (island.extraPages.isNotEmpty()) add("pages", JsonArray().apply { island.extraPages.forEach(::add) })
        val componentsToEncode = if (includeWidgets) {
            island.components
        } else {
            island.expandedComponents.filter {
                it.kind != CustomComponentKind.WIDGET || (includeWidgetProviders && it.widgetProvider != null)
            }
        }
        add("components", JsonArray().apply {
            componentsToEncode.forEach { component ->
                add(encodeComponent(component, includeWidgets, includeIds, includeWidgetProviders))
            }
        })
        CustomIslandPosition.entries.forEach { position ->
            add(position.name, encodeSlot(position, island.slot(position), includeWidgets, includeWidgetProviders))
        }
    }

    fun decodeIsland(
        json: JsonObject,
        includeWidgets: Boolean,
        freshIds: Boolean,
        defaultName: String = "",
        includeWidgetProviders: Boolean = false,
    ): CustomIsland {
        val rawName = if (json.has("name") && !json.get("name").isJsonNull) {
            json.str("name")
        } else {
            defaultName
        }
        val pages = json.get("pages")?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.mapNotNull {
            it.takeIf { value -> value.isJsonPrimitive && value.asJsonPrimitive.isString }?.asString?.takeIf { id -> id.isNotBlank() && id.length <= 64 }
        }?.distinct().orEmpty()
        val validPages = pages.toSet()
        val componentsArray = json.get("components")?.takeIf(JsonElement::isJsonArray)?.asJsonArray
        val components = componentsArray?.mapNotNull { elem ->
            val entry = elem.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
            decodeComponent(entry, includeWidgets, freshIds, includeWidgetProviders, entry.str("page").takeIf { it in validPages }.orEmpty())
        }.orEmpty()

        return CustomIsland(
            id = if (freshIds) UUID.randomUUID().toString() else json.str("id").ifBlank { UUID.randomUUID().toString() },
            name = if (includeWidgets) rawName else rawName.trim().take(48),
            left = decodeSlot(CustomIslandPosition.LEFT, json.obj(CustomIslandPosition.LEFT.name), includeWidgets, includeWidgetProviders),
            right = decodeSlot(CustomIslandPosition.RIGHT, json.obj(CustomIslandPosition.RIGHT.name), includeWidgets, includeWidgetProviders),
            main = decodeSlot(CustomIslandPosition.MAIN, json.obj(CustomIslandPosition.MAIN.name), includeWidgets, includeWidgetProviders),
            expandedLeft = decodeSlot(CustomIslandPosition.EXPANDED_LEFT, json.obj(CustomIslandPosition.EXPANDED_LEFT.name), includeWidgets, includeWidgetProviders),
            expandedRight = decodeSlot(CustomIslandPosition.EXPANDED_RIGHT, json.obj(CustomIslandPosition.EXPANDED_RIGHT.name), includeWidgets, includeWidgetProviders),
            visibility = json.enumOrNull<CustomIslandVisibility>("visibility") ?: CustomIslandVisibility.IDLE,
            condition = json.enumOrNull<CustomIslandCondition>("condition") ?: CustomIslandCondition.MUSIC,
            activityKind = json.enumOrNull<NotificationActivityKind>("activityKind"),
            notificationRule = decodeNotificationRule(json.obj("notificationRule")),
            components = components,
            extraPages = pages,
            tapAction = json.enumOrNull<CustomIslandTapAction>("tapAction") ?: CustomIslandTapAction.EXPAND,
            notificationActionTitle = json.str("notificationActionTitle").take(150),
            tapAppPackage = json.str("tapAppPackage").takeIf(String::isNotBlank)?.take(200),
            backgroundStyle = json.enumOrNull<OverlayPreferences.ExpandedBackgroundStyle>("backgroundStyle")
                ?: OverlayPreferences.ExpandedBackgroundStyle.NONE,
            backgroundImage = json.enumOrNull<CustomIslandImage>("backgroundImage"),
            backgroundColor = OverlayPreferences.IslandBackgroundColorSetting.parse(json.str("backgroundColor").takeIf(String::isNotBlank)),
            alertMode = json.enumOrNull<AutoAlertMode>("alertMode"),
            updateAlertMode = json.enumOrNull<AutoAlertMode>("updateAlertMode"),
            updateFilter = CustomUpdateFilter(
                fields = json.strings("updateAlertFields").mapNotNull { name ->
                    CustomUpdateField.entries.firstOrNull { it.name == name }
                }.toSet(),
                captures = json.strings("updateAlertCaptures").filter { name ->
                    name.length in 1..1000 && name.all { it.isLetterOrDigit() || it == '_' }
                }.toSet(),
            ),
            showCampfire = json.bool("showBrief", false),
            alwaysShowSecondaryInfo = json.bool("alwaysShowSecondaryInfo", false),
            collapseRightWing = json.bool("collapseRightWing", false),
        )
    }

    private fun encodeNotificationRule(rule: CustomNotificationRule): JsonObject = JsonObject().apply {
        addProperty("package", rule.packageName)
        val otherPackages = rule.sourcePackages.filterNot { it == rule.packageName }
        if (otherPackages.isNotEmpty()) add("additionalPackages", JsonArray().apply { otherPackages.forEach { add(it) } })
        addProperty("channel", rule.channelId)
        addProperty("title", rule.titleContains)
        addProperty("text", rule.textContains)
        addProperty("matchChannel", rule.matchChannel)
        if (rule.minimizeNotification) {
            addProperty("minimizeNotification", true)
        }
        if (rule.minimizeOnlyWhenUnlocked) {
            addProperty("minimizeOnlyWhenUnlocked", true)
        }
        if (rule.requireCustomContent) {
            addProperty("requireCustomContent", true)
        }
        if (rule.conditions.isNotEmpty()) {
            add("conditions", JsonArray().apply {
                rule.conditions.forEach { condition ->
                    add(JsonObject().apply {
                        addProperty("field", condition.field.name)
                        addProperty("operator", condition.operator.name)
                        addProperty("pattern", condition.pattern.take(1000))
                        addProperty("join", condition.join.name)
                    })
                }
            })
        }
    }

    private fun decodeNotificationRule(rule: JsonObject?): CustomNotificationRule {
        val packageName = rule?.str("package").orEmpty().take(200)
        val additionalPackages = rule?.get("additionalPackages")?.takeIf(JsonElement::isJsonArray)
            ?.asJsonArray?.mapNotNull { entry ->
                entry.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                    ?.trim()?.take(200)?.takeIf { it.isNotEmpty() && it != packageName }
            }?.distinct().orEmpty()
        val conditions = rule?.get("conditions")?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.mapNotNull { elem ->
            val entry = elem.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return@mapNotNull null
            CustomNotificationCondition(
                field = entry.enumOrNull<CustomNotificationField>("field") ?: CustomNotificationField.TITLE,
                operator = entry.enumOrNull<CustomNotificationOperator>("operator") ?: CustomNotificationOperator.CONTAINS,
                pattern = entry.str("pattern").take(1000),
                join = entry.enumOrNull<CustomConditionJoin>("join") ?: CustomConditionJoin.AND,
            )
        }.orEmpty()
        return CustomNotificationRule(
            packageName = packageName,
            channelId = rule?.str("channel").orEmpty().take(200),
            titleContains = rule?.str("title").orEmpty().take(250),
            textContains = rule?.str("text").orEmpty().take(1000),
            matchChannel = rule?.bool("matchChannel", true) ?: true,
            minimizeNotification = rule?.bool("minimizeNotification", false) ?: false,
            minimizeOnlyWhenUnlocked = rule?.bool("minimizeOnlyWhenUnlocked", false) ?: false,
            conditions = conditions,
            additionalPackages = additionalPackages,
            requireCustomContent = rule?.bool("requireCustomContent", false) ?: false,
        )
    }

    private fun encodeComponent(
        component: CustomIslandComponent,
        includeWidgets: Boolean,
        includeIds: Boolean,
        includeWidgetProviders: Boolean,
    ): JsonObject = JsonObject().apply {
        if (includeIds) addProperty("id", component.id)
        addProperty("kind", component.kind.name)
        if (component.pageId.isNotEmpty()) addProperty("page", component.pageId)
        if (includeWidgets && component.widgetId != null) addProperty("widget", component.widgetId)
        if (includeWidgetProviders) component.widgetProvider?.let { addProperty("widgetProvider", it) }
        addProperty("height", component.height)
        if (includeIds || component.text.isNotEmpty()) addProperty("text", component.text)
        component.textStyle?.takeIf { component.kind == CustomComponentKind.TEXT }?.let { style ->
            add("textStyle", encodeTextStyle(style))
        }
        if (component.kind == CustomComponentKind.BUTTONS) {
            add("buttonStyle", encodeButtonStyle(component.buttonStyle))
        }
        if (includeWidgets || (includeWidgetProviders && component.widgetProvider != null)) {
            component.colorKey?.let { add("colorKey", encodeColorKey(it)) }
        }
    }

    private fun decodeComponent(
        entry: JsonObject,
        includeWidgets: Boolean,
        freshIds: Boolean,
        includeWidgetProviders: Boolean,
        pageId: String,
    ): CustomIslandComponent? {
        val kind = entry.enumOrNull<CustomComponentKind>("kind") ?: return null
        val widgetId = if (includeWidgets) entry.int("widget", -1).takeIf { it > 0 } else null
        val widgetProvider = if (includeWidgetProviders && kind == CustomComponentKind.WIDGET) {
            entry.str("widgetProvider").take(400).takeIf(String::isNotBlank)
        } else null
        if (kind == CustomComponentKind.WIDGET && widgetId == null && widgetProvider == null) return null
        val textStyleObj = entry.obj("textStyle")
        val textStyle = when {
            textStyleObj != null -> decodeTextStyle(textStyleObj, defaultSize = 14, defaultAlignment = CustomTextAlignment.START)
            !includeWidgets && kind == CustomComponentKind.TEXT -> CustomTextStyle(size = 14, alignment = CustomTextAlignment.START)
            else -> null
        }
        return CustomIslandComponent(
            id = if (freshIds) UUID.randomUUID().toString() else entry.str("id").ifBlank { UUID.randomUUID().toString() },
            kind = kind,
            pageId = pageId,
            widgetId = widgetId,
            widgetProvider = widgetProvider,
            height = entry.int("height", 150).coerceIn(24, 300),
            text = entry.str("text").take(1500),
            colorKey = if (includeWidgets || widgetProvider != null) decodeColorKey(entry.obj("colorKey")) else null,
            textStyle = textStyle,
            buttonStyle = decodeButtonStyle(entry.obj("buttonStyle")),
        )
    }

    private fun encodeSlot(
        position: CustomIslandPosition,
        slot: CustomIslandSlot,
        includeWidgets: Boolean,
        includeWidgetProviders: Boolean,
    ): JsonObject = JsonObject().apply {
        slot.icon?.let { addProperty("icon", it.name) }
        slot.image?.let { addProperty("image", it.name) }
        if (slot.supportsIconColor) {
            add("iconColor", JsonObject().apply {
                addProperty("mode", slot.iconColor.mode.name)
                addProperty("rgb", slot.iconColor.rgb)
            })
        }
        if (slot.text != null) {
            addProperty("text", slot.text)
            add("textStyle", encodeTextStyle(slot.textStyle))
        }
        if (includeWidgets && slot.widgetId != null) addProperty("widget", slot.widgetId)
        if (includeWidgetProviders) slot.widgetProvider?.let { addProperty("widgetProvider", it) }
        addProperty("width", slot.width)
        addProperty("height", slot.height)
        addProperty("paddingX", slot.paddingX)
        addProperty("paddingY", slot.paddingY)
        if (position == CustomIslandPosition.MAIN) {
            addProperty("autoWidth", slot.autoWidth)
            if (slot.spanFullIsland) addProperty("spanFullIsland", true)
        }
        if (includeWidgets || (includeWidgetProviders && slot.widgetProvider != null)) {
            slot.colorKey?.let { add("colorKey", encodeColorKey(it)) }
        }
    }

    private fun decodeSlot(
        position: CustomIslandPosition,
        entry: JsonObject?,
        includeWidgets: Boolean,
        includeWidgetProviders: Boolean,
    ): CustomIslandSlot {
        if (entry == null) {
            return CustomIslandSlot(width = position.defaultWidth, height = position.defaultHeight)
        }
        val widget = if (includeWidgets && !position.isExpandedWing) {
            entry.int("widget", -1).takeIf { it > 0 }
        } else null
        val widgetProvider = if (includeWidgetProviders && !position.isExpandedWing && position != CustomIslandPosition.MAIN) {
            entry.str("widgetProvider").take(400).takeIf(String::isNotBlank)
        } else null
        val hasWidget = widget != null || widgetProvider != null
        val slotText = if (
            !hasWidget &&
            position != CustomIslandPosition.MAIN &&
            entry.has("text") &&
            !entry.get("text").isJsonNull
        ) {
            entry.str("text").take(120)
        } else null
        val iconColor = entry.obj("iconColor")?.let { colorObj ->
            CustomIslandColor(
                mode = colorObj.enumOrNull<CustomColorMode>("mode") ?: CustomColorMode.MATERIAL_YOU,
                rgb = colorObj.int("rgb", 0xFFFFFF).coerceIn(0, 0xFFFFFF),
            )
        } ?: CustomIslandColor()
        val width = entry.int("width", position.defaultWidth).coerceIn(position.minWidth, position.maxWidth)
        return CustomIslandSlot(
            icon = if (!hasWidget && slotText == null && position != CustomIslandPosition.MAIN) {
                entry.enumOrNull<CustomIslandIcon>("icon")
            } else null,
            widgetId = widget,
            widgetProvider = widgetProvider,
            image = if (!hasWidget && slotText == null && position != CustomIslandPosition.MAIN) {
                entry.enumOrNull<CustomIslandImage>("image")
            } else null,
            text = slotText,
            textStyle = decodeTextStyle(entry.obj("textStyle"), defaultSize = 12, defaultAlignment = CustomTextAlignment.CENTER),
            iconColor = iconColor,
            width = width,
            autoWidth = position != CustomIslandPosition.MAIN || entry.bool("autoWidth", width == position.defaultWidth),
            height = entry.int("height", position.defaultHeight).coerceIn(1, 300),
            colorKey = if (hasWidget) decodeColorKey(entry.obj("colorKey")) else null,
            paddingX = entry.int("paddingX", 8).coerceIn(0, 32),
            paddingY = entry.int("paddingY", 8).coerceIn(0, 32),
            spanFullIsland = position == CustomIslandPosition.MAIN && entry.bool("spanFullIsland", false),
        )
    }

    fun encodeTextStyle(style: CustomTextStyle): JsonObject = JsonObject().apply {
        addProperty("size", style.size)
        addProperty("rgb", style.rgb)
        addProperty("colorMode", style.colorMode.name)
        addProperty("bold", style.bold)
        addProperty("italic", style.italic)
        addProperty("underline", style.underline)
        addProperty("alignment", style.alignment.name)
    }

    fun decodeTextStyle(
        obj: JsonObject?,
        defaultSize: Int,
        defaultAlignment: CustomTextAlignment,
    ): CustomTextStyle =
        if (obj == null) CustomTextStyle(size = defaultSize, alignment = defaultAlignment)
        else CustomTextStyle(
            size = obj.int("size", defaultSize).coerceIn(8, 64),
            rgb = obj.int("rgb", 0xFFFFFF).coerceIn(0, 0xFFFFFF),
            bold = obj.bool("bold", false),
            italic = obj.bool("italic", false),
            underline = obj.bool("underline", false),
            alignment = obj.enumOrNull<CustomTextAlignment>("alignment") ?: defaultAlignment,
            colorMode = obj.enumOrNull<CustomColorMode>("colorMode") ?: CustomColorMode.CUSTOM,
        )

    private fun encodeButtonStyle(style: OverlayPreferences.PlaybackControlsStyle): JsonObject = JsonObject().apply {
        addProperty("playBackground", style.playPauseBackground)
        addProperty("playAccent", style.playPauseAccentColor)
        addProperty("skipBackground", style.skipBackground)
        addProperty("radius", style.cornerRadiusDp.toDouble())
        addProperty("connected", style.material3ButtonGroup)
        if (style.buttonColorMode != OverlayPreferences.ButtonColorMode.DEFAULT) {
            addProperty("colorMode", style.buttonColorMode.name)
        }
    }

    private fun decodeButtonStyle(obj: JsonObject?): OverlayPreferences.PlaybackControlsStyle =
        if (obj == null) OverlayPreferences.PlaybackControlsStyle()
        else OverlayPreferences.PlaybackControlsStyle(
            playPauseBackground = obj.bool("playBackground", true),
            playPauseAccentColor = obj.bool("playAccent", false),
            skipBackground = obj.bool("skipBackground", false),
            cornerRadiusDp = obj.double("radius", 20.0).takeIf(Double::isFinite)
                ?.coerceIn(0.0, 32.0)?.toFloat() ?: 20f,
            material3ButtonGroup = obj.bool("connected", false),
            buttonColorMode = obj.enumOrNull<OverlayPreferences.ButtonColorMode>("colorMode")
                ?: OverlayPreferences.ButtonColorMode.DEFAULT,
        )

    private fun encodeColorKey(key: WidgetColorKey): JsonObject = JsonObject().apply {
        addProperty("rgb", key.rgb)
        addProperty("tolerance", key.tolerancePercent)
    }

    private fun decodeColorKey(obj: JsonObject?): WidgetColorKey? =
        obj?.int("rgb", -1)?.takeIf { it in 0..0xFFFFFF }?.let { rgb ->
            WidgetColorKey(rgb, obj.int("tolerance", 10).coerceIn(0, 100))
        }

    private inline fun <reified T : Enum<T>> JsonObject.enumOrNull(key: String): T? {
        val raw = str(key)
        if (raw.isEmpty()) return null
        return enumValues<T>().firstOrNull { it.name == raw }
    }

    fun JsonObject.obj(key: String): JsonObject? =
        get(key)?.takeIf(JsonElement::isJsonObject)?.asJsonObject

    fun JsonObject.str(key: String): String =
        get(key)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.strings(key: String): List<String> =
        get(key)?.takeIf(JsonElement::isJsonArray)?.asJsonArray?.mapNotNull {
            it.takeIf { value -> value.isJsonPrimitive && value.asJsonPrimitive.isString }?.asString
        }.orEmpty()

    fun JsonObject.int(key: String, default: Int): Int =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asInt }.getOrNull() ?: default

    fun JsonObject.long(key: String, default: Long): Long =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asLong }.getOrNull() ?: default

    fun JsonObject.double(key: String, default: Double): Double =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asDouble }.getOrNull() ?: default

    fun JsonObject.bool(key: String, default: Boolean): Boolean =
        runCatching { get(key)?.takeIf { it.isJsonPrimitive }?.asBoolean }.getOrNull() ?: default
}
