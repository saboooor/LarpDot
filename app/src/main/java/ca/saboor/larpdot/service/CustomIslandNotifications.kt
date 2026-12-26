package ca.saboor.larpdot.service


import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.core.graphics.drawable.toBitmap
import androidx.core.graphics.scale
import androidx.core.os.BundleCompat
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import ca.saboor.larpdot.notification.NotificationActivityAction
import ca.saboor.larpdot.notification.NotificationActivityInfo
import ca.saboor.larpdot.notification.sendNotificationQuickReply
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlin.math.roundToInt

private const val PATTERN_CACHE_MAX_SIZE = 64
private val notificationPatternCacheLock = Any()
private val notificationPatternCache = object : LinkedHashMap<String, Result<Regex>>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Result<Regex>>?): Boolean =
        size > PATTERN_CACHE_MAX_SIZE
}
private val patternCaptureSpecCache = object : LinkedHashMap<String, PatternCaptureSpec>(32, 0.75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PatternCaptureSpec>?): Boolean =
        size > PATTERN_CACHE_MAX_SIZE
}

internal data class PatternCaptureSpec(
    val groupCount: Int = 0,
    val namedGroups: Map<String, Int> = emptyMap(),
)

private fun isRegexPattern(pattern: String): Boolean =
    pattern.length >= 2 && pattern.startsWith("/") && pattern.endsWith("/")

private fun findWildcardCaptureParenIndices(pattern: String): Set<Int> {
    val stack = ArrayDeque<Int>()
    val pairs = mutableListOf<Pair<Int, Int>>()
    var i = 0
    while (i < pattern.length) {
        val c = pattern[i]
        if (c == '\\' && i + 1 < pattern.length) {
            i += 2
            continue
        }
        when (c) {
            '(' -> stack.addLast(i)
            ')' -> {
                if (stack.isEmpty()) return emptySet()
                pairs.add(stack.removeLast() to i)
            }
        }
        i++
    }
    if (stack.isNotEmpty()) return emptySet()

    // In wildcard mode, only treat (...) as a capture group if it uses a named header (?<name>...)
    // or contains an unescaped wildcard (* or ?). Plain literal parens like "(great)" stay literal.
    val captureIndices = HashSet<Int>()
    for ((openIdx, closeIdx) in pairs) {
        val isNamed = parseNamedGroupHeaderEnd(pattern, openIdx) != null
        var hasWildcard = false
        var j = openIdx + 1
        while (j < closeIdx && !hasWildcard) {
            val ch = pattern[j]
            if (ch == '\\' && j + 1 < closeIdx) {
                j += 2
                continue
            }
            if (ch == '*' || ch == '?') hasWildcard = true
            j++
        }
        if (isNamed || hasWildcard) {
            captureIndices.add(openIdx)
            captureIndices.add(closeIdx)
        }
    }
    return captureIndices
}

private fun wildcardToRegexSource(pattern: String): String {
    val captureParenIndices = findWildcardCaptureParenIndices(pattern)
    return buildString(pattern.length * 2) {
        var i = 0
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' && i + 1 < pattern.length && isWildcardEscapable(pattern[i + 1]) -> {
                    append(Regex.escape(pattern[i + 1].toString()))
                    i += 2
                }
                c == '(' && i in captureParenIndices -> {
                    val namedEnd = parseNamedGroupHeaderEnd(pattern, i)
                    if (namedEnd != null) {
                        append(pattern, i, namedEnd)
                        i = namedEnd
                    } else {
                        append('(')
                        i++
                    }
                }
                c == ')' && i in captureParenIndices -> {
                    append(')')
                    i++
                }
                c == '*' -> {
                    val onlyClosingParensRemain = (i + 1 until pattern.length).all {
                        it in captureParenIndices && pattern[it] == ')'
                    }
                    append(if (onlyClosingParensRemain) ".*" else ".*?")
                    i++
                }
                c == '?' -> {
                    append('.')
                    i++
                }
                else -> {
                    append(Regex.escape(c.toString()))
                    i++
                }
            }
        }
    }
}

private fun parseNamedGroupHeaderEnd(source: String, openParenIndex: Int): Int? {
    if (openParenIndex + 4 >= source.length) return null
    if (source[openParenIndex + 1] != '?' || source[openParenIndex + 2] != '<') return null
    val nameStart = openParenIndex + 3
    val first = source[nameStart]
    if (!first.isLetter()) return null
    var idx = nameStart + 1
    while (idx < source.length && (source[idx].isLetterOrDigit() || source[idx] == '_')) {
        idx++
    }
    return if (idx < source.length && source[idx] == '>') idx + 1 else null
}

private fun patternToRegexSource(pattern: String): String? {
    if (pattern.isEmpty()) return null
    if (isRegexPattern(pattern)) {
        if (pattern.length == 2) return null
        return pattern.substring(1, pattern.length - 1)
    }
    return wildcardToRegexSource(pattern)
}

private fun isWildcardEscapable(ch: Char): Boolean = when (ch) {
    '*', '?', '\\', '(', ')' -> true
    else -> false
}

internal fun inspectPatternCaptures(pattern: String): PatternCaptureSpec {
    if (pattern.isEmpty()) return PatternCaptureSpec()
    synchronized(notificationPatternCacheLock) {
        patternCaptureSpecCache[pattern]?.let { return it }
    }
    if (!isValidNotificationPattern(pattern)) return PatternCaptureSpec()
    val source = patternToRegexSource(pattern) ?: return PatternCaptureSpec()
    var groupIndex = 0
    val named = LinkedHashMap<String, Int>()
    var inCharClass = false
    var i = 0
    while (i < source.length) {
        val c = source[i]
        if (c == '\\' && i + 1 < source.length) {
            i += 2
            continue
        }
        if (inCharClass) {
            if (c == ']') inCharClass = false
            i++
            continue
        }
        when (c) {
            '[' -> {
                inCharClass = true
                i++
            }
            '(' -> {
                val namedEnd = parseNamedGroupHeaderEnd(source, i)
                if (namedEnd != null) {
                    groupIndex++
                    val name = source.substring(i + 3, namedEnd - 1)
                    if (name !in named) named[name] = groupIndex
                    i = namedEnd
                } else if (i + 1 < source.length && source[i + 1] == '?') {
                    // Non-capturing group, lookaround, or inline flag.
                    i += 2
                } else {
                    groupIndex++
                    i++
                }
            }
            else -> i++
        }
    }
    val spec = PatternCaptureSpec(groupCount = groupIndex, namedGroups = named)
    synchronized(notificationPatternCacheLock) {
        patternCaptureSpecCache[pattern] = spec
    }
    return spec
}

private fun compileNotificationPattern(pattern: String): Result<Regex> = synchronized(notificationPatternCacheLock) {
    notificationPatternCache.getOrPut(pattern) {
        val options = setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        val source = patternToRegexSource(pattern).orEmpty()
        runCatching { Regex(source, options) }
    }
}

internal fun isValidNotificationPattern(pattern: String): Boolean {
    if (pattern.isEmpty() || !isRegexPattern(pattern)) return true
    if (pattern.length == 2) return true
    return compileNotificationPattern(pattern).isSuccess
}

internal fun matchNotificationPattern(value: String, pattern: String): MatchResult? {
    if (pattern.isEmpty() || (isRegexPattern(pattern) && pattern.length == 2)) return null
    return compileNotificationPattern(pattern).getOrNull()?.find(value)
}

internal fun matchesNotificationPattern(value: String, pattern: String): Boolean {
    if (pattern.isEmpty()) return true
    if (!isRegexPattern(pattern) && '*' !in pattern && '?' !in pattern && '\\' !in pattern && '(' !in pattern && ')' !in pattern) {
        return value.contains(pattern, ignoreCase = true)
    }
    if (isRegexPattern(pattern) && pattern.length == 2) return true
    return compileNotificationPattern(pattern).getOrNull()?.containsMatchIn(value) == true
}

internal enum class CustomNotificationField(val label: String) {
    TITLE("Title"),
    TEXT("Description"),
    CHANNEL("Channel"),
}

internal enum class CustomNotificationOperator(val label: String) {
    CONTAINS("contains"),
    NOT_CONTAINS("does not contain"),
}

internal enum class CustomConditionJoin(val label: String) {
    AND("AND"),
    OR("OR"),
}

internal data class CustomNotificationCondition(
    val field: CustomNotificationField = CustomNotificationField.TITLE,
    val operator: CustomNotificationOperator = CustomNotificationOperator.CONTAINS,
    val pattern: String = "",
    val join: CustomConditionJoin = CustomConditionJoin.AND,
) {
    fun valueFor(item: CustomNotification): String = when (field) {
        CustomNotificationField.TITLE -> item.title
        CustomNotificationField.TEXT -> item.text
        CustomNotificationField.CHANNEL -> item.channelId
    }

    fun matches(item: CustomNotification): Boolean {
        if (pattern.isEmpty()) return true
        val matched = matchesNotificationPattern(valueFor(item), pattern)
        return when (operator) {
            CustomNotificationOperator.CONTAINS -> matched
            CustomNotificationOperator.NOT_CONTAINS -> !matched
        }
    }
}

internal data class CustomNotificationRule(
    val packageName: String = "",
    val channelId: String = "",
    val titleContains: String = "",
    val textContains: String = "",
    val matchChannel: Boolean = true,
    val minimizeNotification: Boolean = false,
    val minimizeOnlyWhenUnlocked: Boolean = false,
    val conditions: List<CustomNotificationCondition> = emptyList(),
    val additionalPackages: List<String> = emptyList(),
    val requireCustomContent: Boolean = false,
) {
    val sourcePackages: List<String> by lazy(LazyThreadSafetyMode.NONE) {
        (listOf(packageName) + additionalPackages).filter(String::isNotBlank).distinct()
    }

    fun withSourcePackages(packages: List<String>): CustomNotificationRule {
        val selected = packages.map(String::trim).filter(String::isNotEmpty).distinct()
        val primary = packageName.takeIf { it in selected } ?: selected.firstOrNull().orEmpty()
        return copy(
            packageName = primary,
            additionalPackages = selected.filterNot { it == primary },
            channelId = channelId.takeIf { primary == packageName && primary.isNotEmpty() }.orEmpty(),
        )
    }

    fun matchesPackage(appPackage: String): Boolean =
        appPackage.isNotBlank() && (appPackage == packageName || appPackage in additionalPackages)

    private fun matchesSource(item: CustomNotification): Boolean {
        if (requireCustomContent && !item.hasCustomContent) return false
        if (sourcePackages.isEmpty()) return requireCustomContent
        return matchesPackage(item.packageName) &&
            (item.packageName != packageName || !matchChannel || channelId.isBlank() || item.channelId == channelId)
    }

    val effectiveConditions: List<CustomNotificationCondition>
        get() = if (conditions.isNotEmpty()) {
            conditions
        } else {
            buildList {
                if (titleContains.isNotEmpty()) {
                    add(
                        CustomNotificationCondition(
                            field = CustomNotificationField.TITLE,
                            operator = CustomNotificationOperator.CONTAINS,
                            pattern = titleContains,
                            join = CustomConditionJoin.AND,
                        ),
                    )
                }
                if (textContains.isNotEmpty()) {
                    add(
                        CustomNotificationCondition(
                            field = CustomNotificationField.TEXT,
                            operator = CustomNotificationOperator.CONTAINS,
                            pattern = textContains,
                            join = CustomConditionJoin.AND,
                        ),
                    )
                }
            }
        }

    private val cachedActiveAndGroups: List<List<CustomNotificationCondition>> by lazy(LazyThreadSafetyMode.NONE) {
        val activeConditions = effectiveConditions.filter { it.pattern.isNotEmpty() }
        if (activeConditions.isEmpty()) return@lazy emptyList()
        val groups = mutableListOf<MutableList<CustomNotificationCondition>>()
        activeConditions.forEachIndexed { index, condition ->
            if (index == 0 || condition.join == CustomConditionJoin.OR) {
                groups.add(mutableListOf(condition))
            } else {
                groups.last().add(condition)
            }
        }
        groups
    }

    fun matches(item: CustomNotification): Boolean {
        if (!matchesSource(item)) return false
        val groups = cachedActiveAndGroups
        if (groups.isEmpty()) return true
        // Standard boolean precedence: AND binds tighter than OR (OR of AND-groups).
        return groups.any { group -> group.all { it.matches(item) } }
    }

    /**
     * Lists placeholder names declared by capture groups across conditions: named groups first,
     * followed by numbered groups ("1", "2", ...). Each OR branch restarts capture numbering at 1
     * while conditions joined by AND accumulate sequentially.
     */
    fun declaredCapturePlaceholders(): List<String> {
        val groups = cachedActiveAndGroups
        if (groups.isEmpty()) return emptyList()
        val named = LinkedHashSet<String>()
        var maxNumbered = 0
        groups.forEach { andGroup ->
            var groupCount = 0
            andGroup.forEach { condition ->
                if (condition.operator != CustomNotificationOperator.CONTAINS) return@forEach
                val spec = inspectPatternCaptures(condition.pattern)
                groupCount += spec.groupCount
                named.addAll(spec.namedGroups.keys)
            }
            if (groupCount > maxNumbered) maxNumbered = groupCount
        }
        return buildList {
            addAll(named)
            for (index in 1..maxNumbered) {
                add(index.toString())
            }
        }
    }

    /**
     * Extracts captured group values from the first matching AND-group for [item].
     * Populates numbered keys ("1", "2", ...), "group1"/"group2" aliases, and any named groups.
     */
    fun extractCaptures(item: CustomNotification): Map<String, String> =
        extractCaptureValues(item).mapValues { it.value.text }

    internal data class CaptureValue(val text: String, val field: CustomNotificationField, val range: IntRange?)

    internal fun extractCaptureValues(item: CustomNotification): Map<String, CaptureValue> {
        if (!matchesSource(item)) return emptyMap()
        val winningGroup = cachedActiveAndGroups.firstOrNull { group -> group.all { it.matches(item) } }
            ?: return emptyMap()
        val captured = LinkedHashMap<String, CaptureValue>()
        var nextIndex = 1
        winningGroup.forEach { condition ->
            if (condition.operator != CustomNotificationOperator.CONTAINS) return@forEach
            val spec = inspectPatternCaptures(condition.pattern)
            if (spec.groupCount <= 0) return@forEach
            val match = matchNotificationPattern(condition.valueFor(item), condition.pattern)
            if (match != null) {
                for (localIdx in 1..spec.groupCount) {
                    val group = match.groups[localIdx]
                    val value = CaptureValue(group?.value.orEmpty(), condition.field, group?.range)
                    captured[nextIndex.toString()] = value
                    captured["group$nextIndex"] = value
                    nextIndex++
                }
                spec.namedGroups.forEach { (name, localIdx) ->
                    val group = match.groups[localIdx]
                    captured[name] = CaptureValue(group?.value.orEmpty(), condition.field, group?.range)
                }
            } else {
                nextIndex += spec.groupCount
            }
        }
        return captured
    }
}

internal const val LOCKSCREEN_VISIBILITY_NO_OVERRIDE = -1000

internal data class CustomReplyAction(
    val title: String,
    val remoteInput: RemoteInput,
    val pendingIntent: PendingIntent,
    val choices: List<String> = emptyList(),
)

internal data class CustomChatMessage(
    val sender: String?,
    val text: String,
    val timestampMs: Long = 0L,
)

internal fun formatConversationHistory(
    messages: List<CustomChatMessage>,
    maxMessages: Int = 3,
): String {
    if (messages.isEmpty() || maxMessages <= 0) return ""
    return messages
        .filter { it.text.isNotBlank() }
        .takeLast(maxMessages)
        .joinToString("\n") { msg ->
            val sender = msg.sender?.trim().orEmpty()
            val body = msg.text.trim()
            if (sender.isNotEmpty()) "$sender: $body" else body
        }
}

internal fun latestConversationSender(messages: List<CustomChatMessage>): String =
    messages.asReversed().firstNotNullOfOrNull { it.sender?.trim()?.takeIf(String::isNotEmpty) }.orEmpty()

internal fun mergeQuickReplyChoices(
    smartReplies: List<String>,
    remoteInputChoices: List<String>,
    maxCount: Int = 4,
): List<String> {
    if (maxCount <= 0) return emptyList()
    val seen = LinkedHashSet<String>()
    val result = ArrayList<String>(maxCount)
    for (raw in smartReplies + remoteInputChoices) {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) continue
        if (seen.add(trimmed.lowercase())) {
            result.add(trimmed)
            if (result.size >= maxCount) break
        }
    }
    return result
}

internal fun mergeNotificationActions(
    regular: List<NotificationActivityAction>,
    smart: List<NotificationActivityAction>,
): List<NotificationActivityAction> {
    if (smart.isEmpty()) return regular
    val seenTitles = regular.mapTo(HashSet()) { it.title.trim().lowercase() }
    val extras = smart.filter { seenTitles.add(it.title.trim().lowercase()) }
    return if (extras.isEmpty()) regular else regular + extras
}

internal data class CustomNotificationProgress(val value: Int, val max: Int, val indeterminate: Boolean)

internal data class CustomNotification(
    val key: String,
    val packageName: String,
    val channelId: String,
    val title: String,
    val text: String,
    val postedAt: Long,
    val actions: List<NotificationActivityAction>,
    val contentIntent: PendingIntent? = null,
    val artwork: CustomNotificationArtwork? = null,
    val contentView: RemoteViews? = null,
    val customContentView: RemoteViews? = null,
    val hasCustomContent: Boolean = customContentView != null,
    val actionLabels: List<String> = actions.map { it.title },
    val smallIcon: Icon? = null,
    val notificationColor: Int? = null,
    val visibility: Int = Notification.VISIBILITY_PRIVATE,
    val lockscreenVisibilityOverride: Int = LOCKSCREEN_VISIBILITY_NO_OVERRIDE,
    val replyAction: CustomReplyAction? = null,
    val smartReplies: List<String> = emptyList(),
    val smartActions: List<NotificationActivityAction> = emptyList(),
    val messages: List<CustomChatMessage> = emptyList(),
    val progress: CustomNotificationProgress? = null,
)

internal fun CustomNotification.isVisibleOnLockScreen(
    policy: LockScreenNotificationPolicy,
): Boolean {
    if (!policy.showNotifications) return false
    if (lockscreenVisibilityOverride == Notification.VISIBILITY_SECRET) return false
    if (lockscreenVisibilityOverride == Notification.VISIBILITY_PRIVATE) return false
    if (visibility == Notification.VISIBILITY_SECRET) return false
    if (visibility == Notification.VISIBILITY_PUBLIC) return true
    return policy.allowPrivateNotifications || !policy.isSecureLockScreen
}

internal data class PixelBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = right - left + 1
    val height: Int get() = bottom - top + 1
}

internal fun findOpaquePixelBounds(
    pixels: IntArray,
    width: Int,
    height: Int,
    alphaThreshold: Int = 10,
): PixelBounds? {
    if (width <= 0 || height <= 0 || pixels.size < width * height) return null
    var minX = width
    var minY = height
    var maxX = -1
    var maxY = -1
    var rowOffset = 0
    for (y in 0 until height) {
        for (x in 0 until width) {
            val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
            if (alpha > alphaThreshold) {
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        rowOffset += width
    }
    if (maxX < minX || maxY < minY) return null
    return PixelBounds(left = minX, top = minY, right = maxX, bottom = maxY)
}

internal fun trimTransparentBitmap(
    source: Bitmap,
    alphaThreshold: Int = 10,
): Bitmap {
    if (source.isRecycled || source.width <= 1 || source.height <= 1) return source
    val width = source.width
    val height = source.height
    val pixels = IntArray(width * height)
    source.getPixels(pixels, 0, width, 0, 0, width, height)
    val bounds = findOpaquePixelBounds(pixels, width, height, alphaThreshold) ?: return source
    if (bounds.left == 0 && bounds.top == 0 && bounds.right == width - 1 && bounds.bottom == height - 1) {
        return source
    }
    return runCatching {
        Bitmap.createBitmap(source, bounds.left, bounds.top, bounds.width, bounds.height)
    }.getOrDefault(source)
}

internal fun loadNotificationSmallIconBitmap(context: Context, icon: Icon): Bitmap? = runCatching {
    val drawable = icon.loadDrawable(context) ?: return@runCatching null
    val intrinsicWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
    val intrinsicHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
    val maxIntrinsic = maxOf(intrinsicWidth, intrinsicHeight)
    val scale = if (drawable is BitmapDrawable) {
        minOf(1f, 128f / maxIntrinsic)
    } else {
        128f / maxIntrinsic
    }
    // Use one scale for both axes. A minimum on each axis stretches thin wordmarks.
    val width = (intrinsicWidth * scale).roundToInt().coerceAtLeast(1)
    val height = (intrinsicHeight * scale).roundToInt().coerceAtLeast(1)
    val raw = drawable.toBitmap(width, height, Bitmap.Config.ARGB_8888)
    trimTransparentBitmap(raw)
}.getOrNull()

internal data class CustomNotificationArtwork(
    val picture: Bitmap?,
    val pictureIcon: Icon?,
    val largeIcon: Icon?,
    val attachmentUri: Uri? = null,
) {
    fun load(context: Context): Bitmap? {
        val source = picture?.takeUnless(Bitmap::isRecycled)
            ?: pictureIcon?.let { loadIcon(context, it) }
            ?: (if (Build.VERSION.SDK_INT >= 28) attachmentUri?.let { loadAttachment(context, it) } else null)
            ?: largeIcon?.let { loadIcon(context, it) }
            ?: return null
        val scale = 512f / maxOf(source.width, source.height)
        return if (scale >= 1f) source else source.scale(
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
        )
    }

    @RequiresApi(28)
    private fun loadAttachment(context: Context, uri: Uri): Bitmap? = runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            val width = info.size.width
            val height = info.size.height
            val scale = minOf(1f, 512f / maxOf(width, height))
            decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
        }
    }.getOrNull()

    private fun loadIcon(context: Context, icon: Icon): Bitmap? = runCatching {
        val drawable = icon.loadDrawable(context) ?: return@runCatching null
        if (drawable is BitmapDrawable) return@runCatching drawable.bitmap?.takeUnless(Bitmap::isRecycled)
        val width = drawable.intrinsicWidth.coerceAtLeast(1)
        val height = drawable.intrinsicHeight.coerceAtLeast(1)
        val scale = minOf(1f, 512f / maxOf(width, height))
        drawable.toBitmap(
            (width * scale).toInt().coerceAtLeast(1),
            (height * scale).toInt().coerceAtLeast(1),
        )
    }.getOrNull()
}

private const val RECENT_NOTIFICATION_LIMIT = 40

internal fun List<CustomNotification>.withRecentNotification(item: CustomNotification): List<CustomNotification> {
    val oldIndex = indexOfFirst { it.key == item.key }
    if (oldIndex < 0 && size == RECENT_NOTIFICATION_LIMIT && last().postedAt >= item.postedAt) return this

    val entry = item.copy(
        actions = emptyList(),
        contentIntent = null,
        artwork = null,
        contentView = null,
        customContentView = null,
        smallIcon = null,
        replyAction = null,
        smartActions = emptyList(),
    )
    // The original stable sort placed a repost after every existing timestamp tie.
    if (oldIndex >= 0 && this[oldIndex] == entry && getOrNull(oldIndex + 1)?.postedAt != entry.postedAt) {
        return this
    }
    val updated = ArrayList(this)
    if (oldIndex >= 0) updated.removeAt(oldIndex)
    else if (updated.size == RECENT_NOTIFICATION_LIMIT) updated.removeAt(updated.lastIndex)
    val index = updated.indexOfFirst { it.postedAt < entry.postedAt }
    if (index < 0) updated.add(entry) else updated.add(index, entry)
    return updated
}

internal object CustomIslandNotifications {
    private val activeItems = MutableStateFlow<Map<String, CustomNotification>>(emptyMap())
    val active = activeItems.asStateFlow()
    private val recentItems = MutableStateFlow<List<CustomNotification>>(emptyList())
    val recent = recentItems.asStateFlow()
    private val suppressedInitialAlertKeys = mutableSetOf<String>()

    internal fun consumeSuppressedInitialAlertKeys(): Set<String> = synchronized(suppressedInitialAlertKeys) {
        if (suppressedInitialAlertKeys.isEmpty()) emptySet()
        else suppressedInitialAlertKeys.toSet().also { suppressedInitialAlertKeys.clear() }
    }

    fun post(
        sbn: StatusBarNotification,
        context: Context? = null,
        allowAnnouncement: Boolean = true,
        rankingMap: NotificationListenerService.RankingMap? = null,
    ) {
        val notification = sbn.notification
        if (OverlayPreferences.isPackageBlacklisted(sbn.packageName) ||
            notification.visibility == Notification.VISIBILITY_SECRET ||
            notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
        ) {
            remove(sbn.key)
            recentItems.update { it.filterNot { item -> item.key == sbn.key } }
            return
        }
        val extras = notification.extras
        val parsedMessaging = runCatching { parseMessagingExtras(extras) }.getOrNull()
        val artwork = runCatching { notificationArtwork(notification, parsedMessaging?.attachmentUri) }.getOrNull()
        val resolvedViews = runCatching { resolveNotificationContentViews(notification, context) }.getOrNull()
        val contentView = resolvedViews?.contentView
        val customContentView = resolvedViews?.customContentView
        val smallIcon = runCatching { notification.smallIcon }.getOrNull()
        val notificationColor = notification.color.takeIf { it != Notification.COLOR_DEFAULT }
        val rankingMeta = readRankingMetadata(sbn.key, rankingMap)
        val rawActions = notification.actions.orEmpty()
        val replyAction = rawActions.firstNotNullOfOrNull { action ->
            val intent = action.actionIntent ?: return@firstNotNullOfOrNull null
            val remoteInput = action.remoteInputs?.firstOrNull() ?: return@firstNotNullOfOrNull null
            val title = action.title?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: "Reply"
            val choices = remoteInput.choices
                ?.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
                .orEmpty()
            CustomReplyAction(title, remoteInput, intent, choices)
        }
        val messages = parsedMessaging?.messages.orEmpty()
        val progressMax = extras?.getInt(Notification.EXTRA_PROGRESS_MAX) ?: 0
        val indeterminate = extras?.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE) == true
        val item = CustomNotification(
            sbn.key, sbn.packageName, notification.channelId.orEmpty(),
            extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().take(250),
            (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TEXT))
                ?.toString().orEmpty().take(1000),
            sbn.postTime,
            rawActions.mapNotNull { it.toActivityAction() },
            contentIntent = notification.contentIntent,
            artwork = artwork,
            contentView = contentView,
            customContentView = customContentView,
            hasCustomContent = customContentView != null,
            smallIcon = smallIcon,
            notificationColor = notificationColor,
            visibility = notification.visibility,
            lockscreenVisibilityOverride = rankingMeta.lockscreenVisibilityOverride,
            replyAction = replyAction,
            smartReplies = rankingMeta.smartReplies,
            smartActions = rankingMeta.smartActions,
            messages = messages,
            progress = when {
                indeterminate -> CustomNotificationProgress(0, 0, true)
                progressMax > 0 -> CustomNotificationProgress(extras.getInt(Notification.EXTRA_PROGRESS), progressMax, false)
                else -> null
            },
        )
        if (!allowAnnouncement && !activeItems.value.containsKey(item.key)) {
            synchronized(suppressedInitialAlertKeys) { suppressedInitialAlertKeys.add(item.key) }
        }
        activeItems.update { it + (item.key to item) }
        recentItems.update { it.withRecentNotification(item) }
    }

    fun sendQuickReply(
        context: Context,
        replyAction: CustomReplyAction,
        replyText: String,
    ): Boolean = sendNotificationQuickReply(context, replyAction.remoteInput, replyAction.pendingIntent, replyText)

    fun updateRankings(rankingMap: NotificationListenerService.RankingMap?) {
        if (rankingMap == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val ranking = NotificationListenerService.Ranking()
        activeItems.update { current ->
            var updated: MutableMap<String, CustomNotification>? = null
            for ((key, item) in current) {
                if (!rankingMap.getRanking(key, ranking)) continue
                val next = readRankingMetadata(ranking)
                if (next.lockscreenVisibilityOverride != item.lockscreenVisibilityOverride ||
                    next.smartReplies != item.smartReplies || next.smartActions != item.smartActions
                ) {
                    val mutable = updated ?: current.toMutableMap().also { updated = it }
                    mutable[key] = item.copy(
                        lockscreenVisibilityOverride = next.lockscreenVisibilityOverride,
                        smartReplies = next.smartReplies,
                        smartActions = next.smartActions,
                    )
                }
            }
            updated ?: current
        }
    }

    private data class RankingMetadata(
        val lockscreenVisibilityOverride: Int = LOCKSCREEN_VISIBILITY_NO_OVERRIDE,
        val smartReplies: List<String> = emptyList(),
        val smartActions: List<NotificationActivityAction> = emptyList(),
    )

    private fun readRankingMetadata(
        key: String,
        rankingMap: NotificationListenerService.RankingMap?,
    ): RankingMetadata {
        if (rankingMap == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            return RankingMetadata()
        }
        val ranking = NotificationListenerService.Ranking()
        if (!rankingMap.getRanking(key, ranking)) {
            return RankingMetadata()
        }
        return readRankingMetadata(ranking)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun readRankingMetadata(ranking: NotificationListenerService.Ranking): RankingMetadata =
        RankingMetadata(
            lockscreenVisibilityOverride = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ranking.lockscreenVisibilityOverride
            } else {
                ranking.channel?.lockscreenVisibility ?: LOCKSCREEN_VISIBILITY_NO_OVERRIDE
            },
            smartReplies = extractRankingSmartReplies(ranking),
            smartActions = extractRankingSmartActions(ranking),
        )

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun extractRankingSmartReplies(ranking: NotificationListenerService.Ranking): List<String> =
        runCatching {
            ranking.smartReplies.mapNotNull { it?.toString()?.trim()?.takeIf(String::isNotEmpty) }
        }.getOrDefault(emptyList())

    private fun Notification.Action.toActivityAction(): NotificationActivityAction? {
        val intent = actionIntent ?: return null
        val title = title?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: return null
        if (!remoteInputs.isNullOrEmpty()) return null
        return NotificationActivityAction(title, intent)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun extractRankingSmartActions(
        ranking: NotificationListenerService.Ranking,
    ): List<NotificationActivityAction> = runCatching {
        ranking.smartActions.mapNotNull { it.toActivityAction() }
    }.getOrDefault(emptyList())

    private data class ParsedMessagingExtras(
        val messages: List<CustomChatMessage>,
        val attachmentUri: Uri?,
    )

    private fun parseMessagingExtras(extras: Bundle?): ParsedMessagingExtras? {
        extras ?: return null
        val raw = BundleCompat.getParcelableArray(extras, Notification.EXTRA_MESSAGES, Parcelable::class.java)
            ?: return null
        if (raw.isEmpty()) return null
        if (Build.VERSION.SDK_INT >= 30) {
            val parsed = Notification.MessagingStyle.Message.getMessagesFromBundleArray(raw)
            val messages = parsed.mapNotNull { msg ->
                val text = msg.text?.toString()?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                val sender = msg.senderPerson?.name?.toString()?.trim()?.takeIf(String::isNotEmpty)
                CustomChatMessage(sender = sender, text = text.take(280), timestampMs = msg.timestamp)
            }.takeLast(3)
            val attachmentUri = parsed
                .lastOrNull { it.dataMimeType?.startsWith("image/") == true && it.dataUri?.scheme == "content" }
                ?.dataUri
            return ParsedMessagingExtras(messages = messages, attachmentUri = attachmentUri)
        }
        val messages = raw.mapNotNull { entry ->
            val bundle = entry as? Bundle ?: return@mapNotNull null
            val text = bundle.getCharSequence("text")?.toString()?.trim()?.takeIf(String::isNotEmpty)
                ?: return@mapNotNull null
            val sender = bundle.getCharSequence("sender")?.toString()?.trim()?.takeIf(String::isNotEmpty)
            CustomChatMessage(sender = sender, text = text.take(280), timestampMs = bundle.getLong("time", 0L))
        }.takeLast(3)
        return ParsedMessagingExtras(messages = messages, attachmentUri = null)
    }

    private data class ResolvedNotificationViews(
        val contentView: RemoteViews?,
        val customContentView: RemoteViews?,
    )

    private fun resolveNotificationContentViews(
        notification: Notification,
        context: Context?,
    ): ResolvedNotificationViews {
        val direct = readLegacyCustomRemoteViews(notification)
        if (direct != null) {
            return ResolvedNotificationViews(contentView = direct, customContentView = direct)
        }
        val template = notification.extras?.getString(Notification.EXTRA_TEMPLATE)
        val isDecoratedCustom = isDecoratedCustomViewTemplate(template)
        if (context == null) {
            return ResolvedNotificationViews(contentView = null, customContentView = null)
        }
        // Avoid expensive Notification.Builder.recoverBuilder() on every standard notification
        // unless it is a decorated custom view or a configured custom island renders notification content.
        if (!isDecoratedCustom && !CustomIslandStore.settings.value.usesNotificationContentView) {
            return ResolvedNotificationViews(contentView = null, customContentView = null)
        }
        val recovered = recoverNotificationRemoteViews(context, notification)
        return ResolvedNotificationViews(
            contentView = recovered,
            customContentView = if (isDecoratedCustom) recovered else null,
        )
    }

    private fun recoverNotificationRemoteViews(context: Context, notification: Notification): RemoteViews? = runCatching {
        val builder = Notification.Builder.recoverBuilder(context, notification)
        @Suppress("DEPRECATION")
        builder.createBigContentView() ?: builder.createContentView()
    }.getOrNull()

    private fun readLegacyCustomRemoteViews(notification: Notification): RemoteViews? {
        @Suppress("DEPRECATION")
        return notification.bigContentView ?: notification.contentView ?: notification.headsUpContentView
    }

    fun removeBlocked(packages: Set<String>) {
        if (packages.isEmpty()) return
        activeItems.value.values.forEach { if (it.packageName in packages) remove(it.key) }
        recentItems.update { items -> items.filterNot { it.packageName in packages } }
    }

    fun remove(key: String) {
        synchronized(suppressedInitialAlertKeys) { suppressedInitialAlertKeys.remove(key) }
        activeItems.update { it - key }
        IslandAnnouncementState.onCustomNotificationRemoved(key)
    }

    fun clear() {
        synchronized(suppressedInitialAlertKeys) { suppressedInitialAlertKeys.clear() }
        activeItems.value = emptyMap()
        recentItems.value = emptyList()
        IslandAnnouncementState.clearCustomNotifications()
    }

    private fun notificationArtwork(notification: Notification, attachmentUri: Uri?): CustomNotificationArtwork? {
        val extras = notification.extras
        return CustomNotificationArtwork(
            picture = extras?.let { BundleCompat.getParcelable(it, Notification.EXTRA_PICTURE, Bitmap::class.java) },
            pictureIcon = if (Build.VERSION.SDK_INT >= 31) extras?.let {
                BundleCompat.getParcelable(it, Notification.EXTRA_PICTURE_ICON, Icon::class.java)
            } else null,
            largeIcon = extras?.let {
                BundleCompat.getParcelable(it, Notification.EXTRA_LARGE_ICON_BIG, Icon::class.java)
                    ?: BundleCompat.getParcelable(it, Notification.EXTRA_LARGE_ICON_BIG, Bitmap::class.java)
                        ?.let(Icon::createWithBitmap)
            } ?: notification.getLargeIcon(),
            attachmentUri = attachmentUri,
        ).takeIf { it.picture != null || it.pictureIcon != null || it.largeIcon != null || it.attachmentUri != null }
    }
}

internal fun isDecoratedCustomViewTemplate(template: String?): Boolean {
    if (template.isNullOrBlank()) return false
    return template.contains("DecoratedCustomViewStyle", ignoreCase = true) ||
        template.contains("DecoratedMediaCustomViewStyle", ignoreCase = true)
}

internal fun findAppCustomNotificationContent(
    activity: NotificationActivityInfo,
    notifications: Map<String, CustomNotification>,
    locked: Boolean,
    lockScreenPolicy: LockScreenNotificationPolicy = LockScreenNotificationPolicy(),
): CustomNotification? {
    if (!activity.hasBackingNotification ||
        activity.packageName.isBlank() ||
        activity.packageName == "android" ||
        activity.packageName == "system"
    ) {
        return null
    }
    fun isEligible(item: CustomNotification): Boolean =
        item.hasCustomContent && (!locked || item.isVisibleOnLockScreen(lockScreenPolicy))

    notifications[activity.key]?.takeIf(::isEligible)?.let { return it }
    return notifications.values
        .asSequence()
        .filter { it.packageName == activity.packageName && isEligible(it) }
        .maxByOrNull { it.postedAt }
}

internal fun CustomIsland.matchingNotification(items: Collection<CustomNotification>): CustomNotification? =
    items.asSequence().filter(notificationRule::matches).maxByOrNull { it.postedAt }

internal fun matchesMinimizedCustomIsland(
    notification: CustomNotification,
    customIslands: List<CustomIsland>,
    deviceLocked: Boolean = false,
): Boolean = customIslands.any { island ->
    island.visibility == CustomIslandVisibility.CONDITIONAL &&
        island.condition == CustomIslandCondition.NOTIFICATION &&
        island.notificationRule.minimizeNotification &&
        (!deviceLocked || !island.notificationRule.minimizeOnlyWhenUnlocked) &&
        island.notificationRule.matches(notification)
}
