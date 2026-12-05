package ca.saboor.larpdot.service

import android.app.AutomaticZenRule
import android.app.Notification
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.service.notification.Condition
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.lsposed.hiddenapibypass.HiddenApiBypass
import rikka.shizuku.Shizuku
import rikka.shizuku.ShizukuBinderWrapper
import rikka.shizuku.SystemServiceHelper
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal enum class DndModeCategory {
    GENERIC,
    BEDTIME,
    DRIVING,
    GAMING,
    THEATER,
    CUSTOM,
}

internal data class ActiveDndMode(
    val name: String,
    val category: DndModeCategory = DndModeCategory.CUSTOM,
    val extraActiveModeCount: Int = 0,
    val triggerSummary: String? = null,
)

/**
 * Resolves the specific active Android Mode / automatic Zen rule (such as Bedtime, Driving,
 * Gaming, or a custom mode) when Do Not Disturb is enabled.
 *
 * Resolution order:
 * 1. Direct `INotificationManager.getZenModeConfig()` via Shizuku (if permitted).
 * 2. `IBinder.dump("zen", "--noredact")` on the Notification service via Shizuku (works on
 *    standard ADB/wireless Shizuku as well as root).
 * 3. Ongoing system mode notifications visible to `NotificationAccessService` (works without Shizuku).
 */
internal object DndModeResolver {
    private const val SHIZUKU_TIMEOUT_MS = 450L
    private const val MAX_DUMP_CHARS = 128 * 1024

    internal val MODE_NOTIFICATION_PACKAGES = setOf(
        "com.google.android.apps.wellbeing",
        "com.samsung.android.app.routines",
        "com.samsung.android.bixbyroutines",
        "com.google.android.projection.gearhead",
        "android",
        "com.android.systemui",
    )

    private val notificationStubAsInterface: Method? by lazy {
        runCatching {
            HiddenApiBypass.getDeclaredMethod(
                Class.forName("android.app.INotificationManager\$Stub"),
                "asInterface",
                IBinder::class.java,
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    private val getZenModeConfigMethod: Method? by lazy {
        runCatching {
            HiddenApiBypass.getDeclaredMethod(
                Class.forName("android.app.INotificationManager"),
                "getZenModeConfig",
            ).apply { isAccessible = true }
        }.getOrNull()
    }

    suspend fun resolveActiveMode(): ActiveDndMode? = withContext(Dispatchers.IO) {
        if (isShizukuReady()) {
            val fromShizuku = withTimeoutOrNull(SHIZUKU_TIMEOUT_MS) {
                resolveViaZenModeConfigApi() ?: resolveViaZenDump()
            }
            if (fromShizuku != null) return@withContext fromShizuku
        }
        resolveFromActiveNotifications(NotificationAccessService.activeNotificationsSnapshot())
    }

    private fun isShizukuReady(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
        runCatching {
            Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)

    private fun resolveViaZenModeConfigApi(): ActiveDndMode? {
        val binder = SystemServiceHelper.getSystemService(Context.NOTIFICATION_SERVICE) ?: return null
        val service = runCatching {
            notificationStubAsInterface?.invoke(null, ShizukuBinderWrapper(binder))
        }.getOrNull() ?: return null
        val config = runCatching { getZenModeConfigMethod?.invoke(service) }.getOrNull() ?: return null
        val rulesMap = readField(config, "automaticRules") as? Map<*, *> ?: return null
        val activeRules = rulesMap.values.mapNotNull { ruleObj ->
            if (ruleObj == null) return@mapNotNull null
            val enabled = readField(ruleObj, "enabled") as? Boolean ?: false
            val snoozing = readField(ruleObj, "snoozing") as? Boolean ?: false
            if (!enabled || snoozing) return@mapNotNull null
            val zenMode = readField(ruleObj, "zenMode") as? Int ?: 1
            if (zenMode == 0) return@mapNotNull null
            val condition = readField(ruleObj, "condition") as? Condition
            val isActive = condition?.state == Condition.STATE_TRUE ||
                runCatching {
                    val m = ruleObj.javaClass.getMethod("isAutomaticActive")
                    m.invoke(ruleObj) as? Boolean == true
                }.getOrDefault(false)
            if (!isActive) return@mapNotNull null

            val rawName = readField(ruleObj, "name") as? String
            val typeInt = readField(ruleObj, "type") as? Int
            val cleanName = normalizeModeName(rawName) ?: defaultNameForRuleType(typeInt) ?: return@mapNotNull null
            val conditionId = readField(ruleObj, "conditionId")?.toString()
            val summary = extractZenEndTimeSummary(
                conditionText = condition?.toString(),
                conditionId = conditionId,
                conditionSummary = condition?.summary,
                conditionLine1 = condition?.line1,
            )
            ParsedZenRule(
                id = readField(ruleObj, "id") as? String ?: cleanName,
                name = cleanName,
                category = categorizeZenRule(cleanName, typeInt),
                triggerSummary = summary,
            )
        }
        selectPrimaryActiveMode(activeRules)?.let { return it }
        // Even for plain manual DND, surface a countdown end time (e.g. "Until 3:30 PM") if set.
        val manualRule = readField(config, "manualRule") ?: return null
        val manualCond = readField(manualRule, "condition") as? Condition
        val manualCondId = readField(manualRule, "conditionId")?.toString()
        val manualSummary = extractZenEndTimeSummary(
            conditionText = manualCond?.toString(),
            conditionId = manualCondId,
            conditionSummary = manualCond?.summary,
            conditionLine1 = manualCond?.line1,
        ) ?: return null
        return ActiveDndMode(name = "", category = DndModeCategory.GENERIC, triggerSummary = manualSummary)
    }

    private fun resolveViaZenDump(): ActiveDndMode? {
        val binder = SystemServiceHelper.getSystemService(Context.NOTIFICATION_SERVICE) ?: return null
        val wrapped = ShizukuBinderWrapper(binder)
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return null
        val readPfd = pipe[0]
        val writePfd = pipe[1]
        val writerThread = Thread({
            try {
                wrapped.dump(writePfd.fileDescriptor, arrayOf("zen", "--noredact"))
            } catch (_: Throwable) {
            } finally {
                runCatching { writePfd.close() }
            }
        }, "larpdot-zen-dump").apply { isDaemon = true }
        writerThread.start()

        val dumpText = try {
            ParcelFileDescriptor.AutoCloseInputStream(readPfd).bufferedReader().use { reader ->
                val sb = StringBuilder()
                val buffer = CharArray(4096)
                while (sb.length < MAX_DUMP_CHARS) {
                    val count = reader.read(buffer, 0, minOf(buffer.size, MAX_DUMP_CHARS - sb.length))
                    if (count <= 0) break
                    sb.append(buffer, 0, count)
                }
                sb.toString()
            }
        } catch (_: Throwable) {
            runCatching { readPfd.close() }
            null
        } finally {
            runCatching { writerThread.join(150L) }
        }
        return dumpText?.let(::parseActiveModeFromZenDump)
    }

    private fun resolveFromActiveNotifications(notifications: List<StatusBarNotification>): ActiveDndMode? {
        if (notifications.isEmpty()) return null
        val candidates = notifications.mapNotNull { sbn ->
            if (sbn.packageName !in MODE_NOTIFICATION_PACKAGES) return@mapNotNull null
            if (!sbn.isOngoing) return@mapNotNull null
            val extras = sbn.notification?.extras ?: return@mapNotNull null
            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
            extractActiveModeFromNotification(sbn.packageName, title, text)
        }
        return selectPrimaryActiveMode(candidates)
    }

    private val instanceFieldCache = java.util.concurrent.ConcurrentHashMap<Class<*>, Map<String, Field>>()

    private fun readField(target: Any, fieldName: String): Any? {
        var clazz: Class<*>? = target.javaClass
        while (clazz != null && clazz != Any::class.java) {
            val fieldsByName = instanceFieldCache.getOrPut(clazz) {
                runCatching {
                    HiddenApiBypass.getInstanceFields(clazz)
                        .filterIsInstance<Field>()
                        .associateBy { it.name }
                }.getOrDefault(emptyMap())
            }
            val field: Field? = fieldsByName[fieldName] ?: runCatching { clazz.getDeclaredField(fieldName) }.getOrNull()
            if (field != null) {
                return runCatching {
                    field.isAccessible = true
                    field.get(target)
                }.getOrNull()
            }
            clazz = clazz.superclass
        }
        return null
    }
}

internal data class ParsedZenRule(
    val id: String,
    val name: String,
    val category: DndModeCategory,
    val triggerSummary: String? = null,
)

private val ZEN_STATE_TRUE_REGEX = Regex("""\bstate=1\b""")

private val MODE_SUFFIX_REGEX = Regex(
    """\s+(?:is\s+on|is\s+active|turned\s+on|is\s+enabled|active|on)\s*$""",
    RegexOption.IGNORE_CASE,
)

private val GENERIC_DND_NAMES = setOf(
    "do not disturb",
    "dnd",
    "total silence",
    "alarms only",
    "priority only",
    "default",
    "manual",
    "null",
    "<redacted>",
    "redacted",
    "modes",
    "digital wellbeing",
    "modes and routines",
)

private val GENERIC_NOTIFICATION_MODE_KEYWORDS = listOf(
    "bedtime",
    "sleep mode",
    "wind down",
    "driving mode",
    "focus mode",
    "gaming mode",
    "theater mode",
    "cinema mode",
    "mode is on",
    "mode is active",
    "routine",
)

private val WELLBEING_OR_ROUTINE_PACKAGES = setOf(
    "com.google.android.apps.wellbeing",
    "com.samsung.android.app.routines",
    "com.samsung.android.bixbyroutines",
    "com.google.android.projection.gearhead",
)

internal fun extractActiveModeFromNotification(
    packageName: String,
    title: String,
    text: String,
): ParsedZenRule? {
    val cleanTitle = title.trim()
    val cleanText = text.trim()
    if (cleanTitle.isEmpty() && cleanText.isEmpty()) return null

    val isDedicatedModePkg = packageName in WELLBEING_OR_ROUTINE_PACKAGES
    val combined = "$cleanTitle $cleanText".lowercase()
    if (!isDedicatedModePkg && GENERIC_NOTIFICATION_MODE_KEYWORDS.none { combined.contains(it) }) {
        return null
    }

    // Prefer the title unless it is a generic container label (e.g. "Modes", "Digital Wellbeing").
    val primaryRaw = normalizeModeName(cleanTitle)
        ?: if (isDedicatedModePkg) normalizeModeName(cleanText) else null
    val modeName = primaryRaw ?: return null

    // Ignore non-mode notifications from Digital Wellbeing such as app timers or screen time alerts.
    if (packageName == "com.google.android.apps.wellbeing") {
        val lower = "$cleanTitle $cleanText".lowercase()
        val isWellbeingMode = lower.contains("bedtime") ||
            lower.contains("focus") ||
            lower.contains("wind down") ||
            lower.contains("sleep") ||
            lower.contains("mode")
        if (!isWellbeingMode) return null
    }

    return ParsedZenRule(
        id = "notif:$packageName:${modeName.lowercase()}",
        name = modeName,
        category = categorizeZenRule(modeName, typeInt = null),
    )
}

internal fun parseActiveModeFromZenDump(dump: String): ActiveDndMode? {
    val section = extractCurrentZenConfigSection(dump) ?: return null
    val parsedRules = mutableListOf<ParsedZenRule>()
    val seenKeys = mutableSetOf<String>()
    var manualSummary: String? = null

    var searchIdx = 0
    while (searchIdx < section.length) {
        val markerIdx = section.indexOf("ZenRule[", searchIdx)
        if (markerIdx < 0) break

        // Skip manualRule=... / manual=... entries so plain manual DND stays "Do Not Disturb".
        val prefixStart = (markerIdx - 24).coerceAtLeast(0)
        val prefix = section.substring(prefixStart, markerIdx)
        val isManualPrefix = prefix.endsWith("manualRule=") ||
            prefix.trimEnd().endsWith("manual=")

        val contentStart = markerIdx + "ZenRule[".length
        val endIdx = findMatchingBracket(section, contentStart)
        if (endIdx < 0) break
        searchIdx = endIdx + 1

        val body = section.substring(contentStart, endIdx)
        val fields = parseKeyValueFields(body)

        val id = fields["id"]?.trim().orEmpty()
        val isManualRule = isManualPrefix || id.equals("MANUAL_RULE", ignoreCase = true)

        val enabled = fields["enabled"]?.trim().equals("true", ignoreCase = true)
        val snoozing = fields["snoozing"]?.trim().equals("true", ignoreCase = true)
        val zenMode = fields["zenMode"]?.trim().orEmpty()
        val condition = fields["condition"].orEmpty()
        val conditionId = fields["conditionId"]

        if (isManualRule) {
            if (enabled && !snoozing && !zenMode.equals("ZEN_MODE_OFF", ignoreCase = true) && zenMode != "0") {
                if (manualSummary == null) {
                    manualSummary = extractZenEndTimeSummary(conditionText = condition, conditionId = conditionId)
                }
            }
            continue
        }

        if (!enabled || snoozing) continue
        if (zenMode.equals("ZEN_MODE_OFF", ignoreCase = true) || zenMode == "0") continue

        val isConditionTrue = condition.contains("state=STATE_TRUE") ||
            ZEN_STATE_TRUE_REGEX.containsMatchIn(condition)
        if (!isConditionTrue) continue

        val typeInt = parseRuleType(fields["type"])
        val name = normalizeModeName(fields["name"])
            ?: defaultNameForRuleType(typeInt)
            ?: continue

        val summary = extractZenEndTimeSummary(conditionText = condition, conditionId = conditionId)
        val dedupeKey = id.takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            ?: name.lowercase()
        if (seenKeys.add(dedupeKey)) {
            parsedRules += ParsedZenRule(
                id = dedupeKey,
                name = name,
                category = categorizeZenRule(name, typeInt),
                triggerSummary = summary,
            )
        }
    }

    return selectPrimaryActiveMode(parsedRules)
        ?: manualSummary?.let { ActiveDndMode(name = "", category = DndModeCategory.GENERIC, triggerSummary = it) }
}

private val SCHEDULE_END_REGEX = Regex("""[?&]end=(\d{1,2})\.(\d{1,2})""")
private val COUNTDOWN_ID_REGEX = Regex("""condition://android/countdown\?id=(\d{10,16})""")

internal fun extractZenEndTimeSummary(
    conditionText: String?,
    conditionId: String?,
    conditionSummary: String? = null,
    conditionLine1: String? = null,
    nowWallMillis: Long = System.currentTimeMillis(),
): String? {
    val condFields = conditionText?.let { raw ->
        val start = raw.indexOf("Condition[")
        if (start >= 0) {
            val contentStart = start + "Condition[".length
            val end = findMatchingBracket(raw, contentStart)
            if (end > contentStart) parseKeyValueFields(raw.substring(contentStart, end)) else emptyMap()
        } else {
            emptyMap()
        }
    }.orEmpty()

    val explicitSummary = cleanConditionSummary(conditionSummary ?: condFields["summary"])
        ?: cleanConditionSummary(conditionLine1 ?: condFields["line1"])
            ?.takeIf {
                it.startsWith("Until ", ignoreCase = true) ||
                    it.startsWith("For ", ignoreCase = true) ||
                    it.startsWith("Ends ", ignoreCase = true)
            }
    if (explicitSummary != null) return explicitSummary

    val uri = conditionId?.trim().takeIf { !it.isNullOrEmpty() && !it.equals("null", ignoreCase = true) }
        ?: condFields["id"]?.trim()
        ?: return null

    COUNTDOWN_ID_REGEX.find(uri)?.groupValues?.getOrNull(1)?.toLongOrNull()?.let { targetMs ->
        if (targetMs > nowWallMillis) {
            val formatted = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(targetMs))
            return "Until $formatted"
        }
    }

    SCHEDULE_END_REGEX.find(uri)?.let { match ->
        val hour = match.groupValues[1].toIntOrNull()
        val minute = match.groupValues[2].toIntOrNull()
        if (hour != null && hour in 0..23 && minute != null && minute in 0..59) {
            return "Until ${formatClockTime12h(hour, minute)}"
        }
    }

    if (uri.contains("exitAtAlarm=true", ignoreCase = true)) {
        return "Until next alarm"
    }
    return null
}

private fun cleanConditionSummary(raw: String?): String? {
    val clean = raw?.trim()?.trim('"', '\'')?.takeIf { it.isNotEmpty() } ?: return null
    val lower = clean.lowercase()
    if (lower == "null" || lower == "<redacted>" || lower == "redacted" || lower == "until you turn off") {
        return null
    }
    return clean.take(40)
}

internal fun formatClockTime12h(hour24: Int, minute: Int): String {
    val period = if (hour24 >= 12) "PM" else "AM"
    val hour12 = when {
        hour24 == 0 -> 12
        hour24 > 12 -> hour24 - 12
        else -> hour24
    }
    return "%d:%02d %s".format(Locale.US, hour12, minute, period)
}

private fun extractCurrentZenConfigSection(dump: String): String? {
    val start = dump.indexOf("mConfig=")
    if (start < 0) return null
    val stopMarkers = listOf(
        "\n  mDefaultConfig=",
        "\n    mDefaultConfig=",
        "\n  mMerged=",
        "\n    mMerged=",
        "\n  mConsolidatedPolicy=",
        "\n    mConsolidatedPolicy=",
        "\n  mSuppressedEffects=",
        "\n    mSuppressedEffects=",
        "\n  ZenLog:",
        "\nZenLog:",
    )
    var end = dump.length
    for (marker in stopMarkers) {
        val idx = dump.indexOf(marker, start + "mConfig=".length)
        if (idx in (start + 1) until end) {
            end = idx
        }
    }
    return dump.substring(start, end)
}

private fun findMatchingBracket(text: String, contentStart: Int): Int {
    var depth = 1
    var i = contentStart
    while (i < text.length) {
        when (text[i]) {
            '[' -> depth++
            ']' -> {
                depth--
                if (depth == 0) return i
            }
        }
        i++
    }
    return -1
}

private val NEXT_FIELD_START_REGEX = Regex("""^\s*[a-zA-Z_][a-zA-Z0-9_]*=""")

private fun parseKeyValueFields(body: String): Map<String, String> {
    val result = LinkedHashMap<String, String>()
    var bracketDepth = 0
    var braceDepth = 0
    var parenDepth = 0
    var tokenStart = 0

    fun commitToken(endExclusive: Int) {
        val token = body.substring(tokenStart, endExclusive).trim()
        val eq = token.indexOf('=')
        if (eq > 0) {
            val key = token.substring(0, eq).trim()
            val value = token.substring(eq + 1).trim()
            if (key.isNotEmpty()) result[key] = value
        }
    }

    var i = 0
    while (i < body.length) {
        when (body[i]) {
            '[' -> bracketDepth++
            ']' -> if (bracketDepth > 0) bracketDepth--
            '{' -> braceDepth++
            '}' -> if (braceDepth > 0) braceDepth--
            '(' -> parenDepth++
            ')' -> if (parenDepth > 0) parenDepth--
            ',' -> if (bracketDepth == 0 && braceDepth == 0 && parenDepth == 0) {
                val remainder = body.substring(i + 1)
                if (NEXT_FIELD_START_REGEX.containsMatchIn(remainder)) {
                    commitToken(i)
                    tokenStart = i + 1
                }
            }
        }
        i++
    }
    if (tokenStart < body.length) {
        commitToken(body.length)
    }
    return result
}

private fun parseRuleType(raw: String?): Int? {
    val clean = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    clean.toIntOrNull()?.let { return it }
    return when (clean.uppercase()) {
        "TYPE_OTHER" -> 0
        "TYPE_SCHEDULE_TIME" -> 1
        "TYPE_SCHEDULE_CALENDAR" -> 2
        "TYPE_BEDTIME" -> 3
        "TYPE_DRIVING" -> 4
        "TYPE_IMMERSIVE" -> 5
        "TYPE_THEATER" -> 6
        "TYPE_MANAGED" -> 7
        "TYPE_TRANSIT" -> 8
        else -> null
    }
}

private fun defaultNameForRuleType(typeInt: Int?): String? = when (typeInt) {
    AutomaticZenRule.TYPE_BEDTIME -> "Bedtime"
    AutomaticZenRule.TYPE_DRIVING -> "Driving"
    AutomaticZenRule.TYPE_IMMERSIVE -> "Gaming"
    AutomaticZenRule.TYPE_THEATER -> "Theater"
    else -> null
}

internal fun normalizeModeName(raw: String?): String? {
    val trimmed = raw
        ?.trim()
        ?.trim('"', '\'')
        ?.replace(MODE_SUFFIX_REGEX, "")
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
        ?: return null
    if (trimmed.lowercase() in GENERIC_DND_NAMES) return null
    return trimmed
}

internal fun categorizeZenRule(name: String, typeInt: Int?): DndModeCategory {
    when (typeInt) {
        AutomaticZenRule.TYPE_BEDTIME -> return DndModeCategory.BEDTIME
        AutomaticZenRule.TYPE_DRIVING, AutomaticZenRule.TYPE_TRANSIT -> return DndModeCategory.DRIVING
        AutomaticZenRule.TYPE_IMMERSIVE -> return DndModeCategory.GAMING
        AutomaticZenRule.TYPE_THEATER -> return DndModeCategory.THEATER
    }
    val lower = name.lowercase()
    return when {
        lower.contains("bedtime") || lower.contains("sleep") || lower.contains("wind down") || lower.contains("night") ->
            DndModeCategory.BEDTIME
        lower.contains("driving") || lower.contains("drive") || lower.contains("commute") ->
            DndModeCategory.DRIVING
        lower.contains("gaming") || lower.contains("game") ->
            DndModeCategory.GAMING
        lower.contains("theater") || lower.contains("theatre") || lower.contains("cinema") ->
            DndModeCategory.THEATER
        else -> DndModeCategory.CUSTOM
    }
}

private fun selectPrimaryActiveMode(rules: List<ParsedZenRule>): ActiveDndMode? {
    if (rules.isEmpty()) return null
    val prioritized = rules.sortedBy { rule ->
        when (rule.category) {
            DndModeCategory.BEDTIME -> 0
            DndModeCategory.DRIVING -> 1
            DndModeCategory.GAMING -> 2
            DndModeCategory.THEATER -> 3
            DndModeCategory.CUSTOM -> 4
            DndModeCategory.GENERIC -> 5
        }
    }
    val primary = prioritized.first()
    return ActiveDndMode(
        name = primary.name,
        category = primary.category,
        extraActiveModeCount = (prioritized.size - 1).coerceAtLeast(0),
        triggerSummary = primary.triggerSummary,
    )
}
