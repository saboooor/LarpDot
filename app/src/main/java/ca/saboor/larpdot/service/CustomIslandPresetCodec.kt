package ca.saboor.larpdot.service

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import ca.saboor.larpdot.service.CustomIslandJsonCodec.int
import ca.saboor.larpdot.service.CustomIslandJsonCodec.obj
import ca.saboor.larpdot.service.CustomIslandJsonCodec.str
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal data class CustomIslandPreset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val island: CustomIsland,
)

internal data class CustomIslandPresetImportResult(
    val preset: CustomIslandPreset,
    val omittedWidgets: Int = 0,
)

internal data class CustomIslandPresetBundle(
    val name: String,
    val description: String = "",
    val appPackage: String? = null,
    val appName: String? = null,
    val presets: List<CustomIslandPreset>,
)

internal data class CustomIslandImportResult(
    val bundleName: String,
    val description: String = "",
    val appPackage: String? = null,
    val appName: String? = null,
    val presets: List<CustomIslandPreset>,
    val omittedWidgets: Int = 0,
    val isBundle: Boolean = presets.size > 1,
)

internal object CustomIslandPresetCodec {
    private const val PRESET_TYPE = "larpdot-custom-island-preset"
    private const val BUNDLE_TYPE = "larpdot-custom-island-bundle"
    private const val PRESET_VERSION = 1
    private const val WIDGET_PRESET_VERSION = 2
    private const val SHARE_CODE_PREFIX = "LARPDOT1:"
    private const val MAX_IMPORT_BYTES = 256 * 1024
    private const val MAX_ENCODED_CHARS = ((MAX_IMPORT_BYTES + 2) / 3) * 4
    // Allow the share code prefix and the human-readable name and description.
    const val MAX_SHARE_INPUT_CHARS = MAX_ENCODED_CHARS + 1024

    private val prettyGson = GsonBuilder().setPrettyPrinting().create()
    private val compactGson = GsonBuilder().create()

    fun stripDeviceLocalWidgets(island: CustomIsland): Pair<CustomIsland, Int> =
        portableIsland(island, resolveProvider = null)

    fun captureWidgetProviders(
        island: CustomIsland,
        resolveProvider: (Int) -> String? = CustomIslandWidgets::providerName,
    ): Pair<CustomIsland, Int> = portableIsland(island, resolveProvider)

    private fun portableIsland(
        island: CustomIsland,
        resolveProvider: ((Int) -> String?)?,
    ): Pair<CustomIsland, Int> {
        var omitted = 0
        fun provider(widgetId: Int?, existing: String?): String? =
            if (resolveProvider == null) null else widgetId?.let(resolveProvider) ?: existing

        fun portableSlot(slot: CustomIslandSlot): CustomIslandSlot {
            val widgetProvider = provider(slot.widgetId, slot.widgetProvider)
            if (widgetProvider == null && (slot.widgetId != null || slot.widgetProvider != null)) omitted++
            return slot.copy(
                widgetId = null,
                widgetProvider = widgetProvider,
                colorKey = slot.colorKey.takeIf { widgetProvider != null },
            )
        }

        val components = island.expandedComponents.mapNotNull { component ->
            if (component.kind != CustomComponentKind.WIDGET) return@mapNotNull component
            val widgetProvider = provider(component.widgetId, component.widgetProvider)
            if (widgetProvider == null) {
                omitted++
                null
            } else component.copy(widgetId = null, widgetProvider = widgetProvider)
        }
        return island.copy(
            left = portableSlot(island.left),
            right = portableSlot(island.right),
            main = island.main.copy(widgetId = null, widgetProvider = null, colorKey = null),
            expandedLeft = island.expandedLeft.copy(widgetId = null, widgetProvider = null, colorKey = null),
            expandedRight = island.expandedRight.copy(widgetId = null, widgetProvider = null, colorKey = null),
            components = components,
        ) to omitted
    }

    fun fitsImportLimit(json: String): Boolean =
        json.length <= MAX_IMPORT_BYTES && (json.length <= MAX_IMPORT_BYTES / 3 ||
            json.toByteArray(Charsets.UTF_8).size <= MAX_IMPORT_BYTES)

    // The picker can finish before the dialog's size check. Share one snapshot
    // across both background jobs and defer formatting and compression until used.
    class ShareDocument(encode: () -> JsonObject) {
        private val root by lazy(encode)
        private val compact by lazy { compactGson.toJson(root) }
        val fits by lazy { fitsImportLimit(compact) }
        val code by lazy { compressToShareCode(compact) }
        val json by lazy { prettyGson.toJson(root).takeIf(::fitsImportLimit) ?: compact }

        fun exportJson(): String {
            check(fits)
            return json
        }
    }

    fun document(preset: CustomIslandPreset) = ShareDocument {
        val (portable, omitted) = captureWidgetProviders(preset.island)
        encodePresetEnvelope(preset.copy(island = portable), omitted)
    }

    fun document(bundle: CustomIslandPresetBundle) = ShareDocument { encodeBundleEnvelope(bundle) }

    fun toShareJson(preset: CustomIslandPreset): String = document(preset).json
    fun toShareCode(preset: CustomIslandPreset): String = document(preset).code
    fun toBundleShareJson(bundle: CustomIslandPresetBundle): String = document(bundle).json
    fun toBundleShareCode(bundle: CustomIslandPresetBundle): String = document(bundle).code

    private fun compressToShareCode(compactJson: String): String {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { gzip ->
            gzip.write(compactJson.toByteArray(Charsets.UTF_8))
        }
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
        return SHARE_CODE_PREFIX + encoded
    }

    fun fromShareInput(raw: String): CustomIslandPresetImportResult? {
        val result = fromAnyShareInput(raw) ?: return null
        if (result.isBundle || result.presets.size != 1) return null
        return CustomIslandPresetImportResult(
            preset = result.presets.first(),
            omittedWidgets = result.omittedWidgets,
        )
    }

    fun fromShareJson(raw: String): CustomIslandPresetImportResult? {
        val result = fromAnyShareJson(raw) ?: return null
        if (result.isBundle || result.presets.size != 1) return null
        return CustomIslandPresetImportResult(
            preset = result.presets.first(),
            omittedWidgets = result.omittedWidgets,
        )
    }

    fun fromAnyShareInput(raw: String): CustomIslandImportResult? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith('{') && trimmed.endsWith('}')) return fromAnyShareJson(trimmed)
        val shareToken = extractShareCode(trimmed)
        if (shareToken != null) {
            val json = decompressShareCode(shareToken) ?: return null
            return fromAnyShareJson(json)
        }
        return fromAnyShareJson(trimmed)
    }

    fun fromAnyShareJson(raw: String): CustomIslandImportResult? {
        if (!fitsImportLimit(raw)) return null
        val root = runCatching { JsonParser.parseString(raw) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return null
        val version = root.int("version", -1)
        if (version !in PRESET_VERSION..WIDGET_PRESET_VERSION) return null
        return when (root.str("type")) {
            PRESET_TYPE -> {
                val islandJson = root.obj("island") ?: return null
                val decodedIsland = decodePortableIsland(islandJson, version) ?: return null
                val name = root.str("name").trim().ifBlank { decodedIsland.name.ifBlank { "Imported Preset" } }.take(48)
                val description = root.str("description").trim().take(160)
                val omitted = root.int("omittedWidgets", 0).coerceAtLeast(0)
                val preset = CustomIslandPreset(
                    id = UUID.randomUUID().toString(),
                    name = name,
                    description = description,
                    island = decodedIsland.copy(name = name),
                )
                CustomIslandImportResult(
                    bundleName = name,
                    description = description,
                    appPackage = preset.island.associatedAppPackage(),
                    presets = listOf(preset),
                    omittedWidgets = omitted,
                    isBundle = false,
                )
            }
            BUNDLE_TYPE -> {
                val presetsArray = root.get("presets")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
                val decodedPresets = presetsArray.mapNotNull { elem ->
                    val obj = elem.takeIf { it.isJsonObject }?.asJsonObject ?: return@mapNotNull null
                    val islandObj = obj.obj("island") ?: return@mapNotNull null
                    val decodedIsland = decodePortableIsland(islandObj, version) ?: return@mapNotNull null
                    val name = obj.str("name").trim().ifBlank { decodedIsland.name.ifBlank { "Custom Island" } }.take(48)
                    val description = obj.str("description").trim().take(160)
                    CustomIslandPreset(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        description = description,
                        island = decodedIsland.copy(name = name),
                    )
                }
                if (decodedPresets.isEmpty()) return null
                val appPackage = root.str("appPackage").trim().takeIf(String::isNotBlank)?.take(200)
                    ?: decodedPresets.firstNotNullOfOrNull { it.island.associatedAppPackage() }
                val appName = root.str("appName").trim().takeIf(String::isNotBlank)?.take(64)
                val bundleName = root.str("name").trim().ifBlank { appName ?: "App Bundle" }.take(48)
                val description = root.str("description").trim().take(160)
                val omitted = root.int("omittedWidgets", 0).coerceAtLeast(0)
                CustomIslandImportResult(
                    bundleName = bundleName,
                    description = description,
                    appPackage = appPackage,
                    appName = appName,
                    presets = decodedPresets,
                    omittedWidgets = omitted,
                    isBundle = true,
                )
            }
            else -> null
        }
    }

    private fun extractShareCode(text: String): String? {
        // LarpDot puts the actual code on the last line, after any user-written caption.
        val lastLine = text.lastIndexOf('\n') + 1
        val idx = if (text.startsWith(SHARE_CODE_PREFIX, lastLine)) lastLine else text.indexOf(SHARE_CODE_PREFIX)
        if (idx < 0) return null
        val start = idx + SHARE_CODE_PREFIX.length
        val end = text.indexOfAny(charArrayOf(' ', '\n', '\r', '\t'), startIndex = start).let {
            if (it < 0) text.length else it
        }
        if (end - start > MAX_ENCODED_CHARS) return null
        return text.substring(start, end).takeIf { it.isNotBlank() }
    }

    private fun decompressShareCode(token: String): String? = runCatching {
        val compressed = Base64.getUrlDecoder().decode(token)
        if (compressed.size > MAX_IMPORT_BYTES) return null
        GZIPInputStream(ByteArrayInputStream(compressed)).use { gzip ->
            val buffer = ByteArrayOutputStream()
            val chunk = ByteArray(2048)
            var total = 0
            while (true) {
                val read = gzip.read(chunk)
                if (read <= 0) break
                total += read
                if (total > MAX_IMPORT_BYTES) return null
                buffer.write(chunk, 0, read)
            }
            buffer.toString(Charsets.UTF_8.name())
        }
    }.getOrNull()

    private fun encodePresetEnvelope(preset: CustomIslandPreset, omittedWidgets: Int): JsonObject = JsonObject().apply {
        addProperty("type", PRESET_TYPE)
        addProperty("version", if (preset.island.widgetProviders.isEmpty()) PRESET_VERSION else WIDGET_PRESET_VERSION)
        addProperty("name", preset.name.trim().take(48))
        if (preset.description.isNotBlank()) addProperty("description", preset.description.trim().take(160))
        if (omittedWidgets > 0) addProperty("omittedWidgets", omittedWidgets)
        add("island", encodeIsland(preset.island))
    }

    private fun encodeBundleEnvelope(bundle: CustomIslandPresetBundle): JsonObject = JsonObject().apply {
        var totalOmitted = 0
        var containsWidgets = false
        val encodedPresets = JsonArray()
        bundle.presets.forEach { preset ->
            val (portable, omitted) = captureWidgetProviders(preset.island)
            totalOmitted += omitted
            containsWidgets = containsWidgets || portable.widgetProviders.isNotEmpty()
            val cleanName = preset.name.trim().ifBlank { portable.name.ifBlank { "Custom Island" } }.take(48)
            encodedPresets.add(JsonObject().apply {
                addProperty("name", cleanName)
                if (preset.description.isNotBlank()) {
                    addProperty("description", preset.description.trim().take(160))
                }
                add("island", encodeIsland(portable.copy(name = cleanName)))
            })
        }
        addProperty("type", BUNDLE_TYPE)
        addProperty("version", if (containsWidgets) WIDGET_PRESET_VERSION else PRESET_VERSION)
        addProperty("name", bundle.name.trim().ifBlank { bundle.appName ?: "App Bundle" }.take(48))
        if (bundle.description.isNotBlank()) addProperty("description", bundle.description.trim().take(160))
        bundle.appPackage?.takeIf(String::isNotBlank)?.let { addProperty("appPackage", it.take(200)) }
        bundle.appName?.takeIf(String::isNotBlank)?.let { addProperty("appName", it.take(64)) }
        if (totalOmitted > 0) addProperty("omittedWidgets", totalOmitted)
        add("presets", encodedPresets)
    }

    private fun encodeIsland(island: CustomIsland): JsonObject =
        CustomIslandJsonCodec.encodeIsland(island, includeWidgets = false, includeIds = false, includeWidgetProviders = true)

    private fun decodePortableIsland(json: JsonObject, version: Int): CustomIsland? {
        val includeWidgetProviders = version >= WIDGET_PRESET_VERSION
        val island = CustomIslandJsonCodec.decodeIsland(
            json,
            includeWidgets = false,
            freshIds = true,
            includeWidgetProviders = includeWidgetProviders,
        )
        if (!includeWidgetProviders) return island

        val requiredWidgets = json.get("components")?.takeIf { it.isJsonArray }?.asJsonArray?.count {
            it.isJsonObject && it.asJsonObject.str("kind") == CustomComponentKind.WIDGET.name
        } ?: 0
        if (island.components.count { it.kind == CustomComponentKind.WIDGET } != requiredWidgets) return null
        if (json.obj("LEFT")?.has("widgetProvider") == true && island.left.widgetProvider == null) return null
        if (json.obj("RIGHT")?.has("widgetProvider") == true && island.right.widgetProvider == null) return null
        return island
    }

}

internal fun CustomIslandPreset.instantiateForStore(existingIslands: List<CustomIsland>): CustomIsland {
    val resolvedVisibility = if (island.isSwipeDownOnly && existingIslands.any { it.isSwipeDownOnly }) {
        CustomIslandVisibility.IDLE
    } else {
        island.visibility
    }
    return island.copy(
        id = UUID.randomUUID().toString(),
        name = name.trim().take(48),
        visibility = resolvedVisibility,
        components = island.expandedComponents.map { it.copy(id = UUID.randomUUID().toString()) },
    )
}

private fun installedWidgetProviders(): Map<String, AppWidgetProviderInfo> =
    buildMap {
        CustomIslandWidgets.providers().forEach { info ->
            put(info.provider.flattenToShortString(), info)
            put(info.provider.flattenToString(), info)
        }
    }

internal fun availableWidgetPresets(
    presets: List<CustomIslandPreset>,
    installed: () -> Set<String> = { installedWidgetProviders().keys },
): List<CustomIslandPreset> {
    if (presets.none { it.island.widgetProviders.isNotEmpty() }) return presets
    val installedProviders = installed()
    return presets.filter { preset -> preset.island.widgetProviders.all { it in installedProviders } }
}

/** Save consecutive layouts together. Widget setup can suspend for user approval. */
internal suspend fun addSharedIslands(presets: List<CustomIslandPreset>, activity: Activity?): List<String> = buildList {
    var start = 0
    for ((index, preset) in presets.withIndex()) {
        if (preset.island.widgetProviders.isEmpty()) continue
        addAll(CustomIslandStore.addFromPresets(presets.subList(start, index)))
        addSharedIsland(preset, activity)?.let { add(it) }
        start = index + 1
    }
    addAll(CustomIslandStore.addFromPresets(presets.subList(start, presets.size)))
}

/** Resolve every provider before allocating a widget, then publish the island after setup succeeds. */
internal suspend fun addSharedIsland(preset: CustomIslandPreset, activity: Activity?): String? {
    val island = preset.island
    if (island.widgetProviders.isEmpty()) return CustomIslandStore.addFromPreset(preset)
    if (activity == null) return null
    val providers = installedWidgetProviders()
    if (island.widgetProviders.any { it !in providers }) return null

    val allocated = mutableListOf<Int>()
    suspend fun bind(provider: String, width: Int, height: Int): Int? =
        CustomIslandWidgets.bindPresetWidget(activity, providers.getValue(provider), width, height)
            ?.also(allocated::add)

    suspend fun bindSlot(slot: CustomIslandSlot): CustomIslandSlot? {
        val provider = slot.widgetProvider ?: return slot
        val id = bind(provider, slot.width, slot.height) ?: return null
        return slot.copy(widgetId = id, widgetProvider = null)
    }

    var saved = false
    try {
        val left = bindSlot(island.left) ?: return null
        val right = bindSlot(island.right) ?: return null
        val components = island.expandedComponents.map { component ->
            val provider = component.widgetProvider ?: return@map component
            val id = bind(provider, island.main.width, component.height) ?: return null
            component.copy(widgetId = id, widgetProvider = null)
        }
        if (allocated.any { CustomIslandWidgets.providerName(it) == null }) return null
        val bound = island.copy(left = left, right = right, components = components)
        return CustomIslandStore.addFromPreset(preset.copy(island = bound)).also { saved = it != null }
    } finally {
        if (!saved) allocated.forEach(CustomIslandWidgets::delete)
    }
}
