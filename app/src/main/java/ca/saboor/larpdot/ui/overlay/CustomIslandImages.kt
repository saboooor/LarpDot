package ca.saboor.larpdot.ui.overlay

import android.graphics.Bitmap
import android.graphics.drawable.Icon
import android.util.LruCache
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.DominantColorExtractor
import ca.saboor.larpdot.media.MediaPlaybackState
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.notification.reuseUnchangedNotificationBitmap
import ca.saboor.larpdot.service.CustomColorMode
import ca.saboor.larpdot.service.CustomIsland
import ca.saboor.larpdot.service.CustomIslandCondition
import ca.saboor.larpdot.service.CustomIslandImage
import ca.saboor.larpdot.service.CustomIslandNotifications
import ca.saboor.larpdot.service.CustomIslandSources
import ca.saboor.larpdot.service.CustomIslandVisibility
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ScreenStateTracker
import ca.saboor.larpdot.service.loadNotificationSmallIconBitmap
import ca.saboor.larpdot.service.resolveSources
import ca.saboor.larpdot.ui.components.resolveCustomIslandColor
import ca.saboor.larpdot.ui.theme.LarpIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val appDominantColorCache = LruCache<String, Color>(64)
private val notificationIconCache = LruCache<NotificationIconCacheKey, Bitmap>(32)

private data class NotificationIconCacheKey(val icon: Icon, val densityDpi: Int, val uiMode: Int)

@Composable
internal fun rememberAppDominantColor(packageName: String?, iconHint: Bitmap? = null): Color? {
    val context = LocalContext.current
    if (packageName.isNullOrBlank()) return null
    return key(context, packageName, iconHint) {
        val cached = remember { appDominantColorCache.get(packageName) }
        val color by produceState(initialValue = cached) {
            if (value != null) return@produceState
            val extracted = withContext(Dispatchers.IO) {
                val icon = iconHint?.takeUnless { it.isRecycled }
                    ?: NotificationActivityState.getOrLoadAppIcon(context, packageName)
                    ?: return@withContext null
                DominantColorExtractor.extractArtworkColors(icon).primary
            }
            if (extracted != null) {
                appDominantColorCache.put(packageName, extracted)
                value = extracted
            }
        }
        color
    }
}

@Composable
internal fun rememberCustomIslandDominantColor(
    island: CustomIsland,
    sources: CustomIslandSources? = null,
): Pair<Color?, String> {
    val resolvedSources = sources ?: customIslandSources(island)
    val isMusicCondition = island.visibility == CustomIslandVisibility.CONDITIONAL &&
        island.condition == CustomIslandCondition.MUSIC
    val appPackage = island.tapAppPackage
        ?: resolvedSources.appPackage
        ?: island.notificationRule.sourcePackages.firstOrNull()
    val appDominant = rememberAppDominantColor(appPackage)

    if (isMusicCondition && resolvedSources.media.albumArt != null) {
        return resolvedSources.media.dominantColor to "Album Color"
    }
    resolvedSources.notificationColor?.let { rawColor ->
        val visible = remember(rawColor) { Color(DominantColorExtractor.ensureColorVisible(rawColor)) }
        return visible to "App Color"
    }
    if (appDominant != null) {
        return appDominant to "App Color"
    }
    if (resolvedSources.media.albumArt != null) {
        return resolvedSources.media.dominantColor to "Album Color"
    }
    return null to "App Color"
}

@Composable
internal fun rememberCustomIslandOutlineAccent(island: CustomIsland?): Color {
    if (island == null) return Color.White
    val themeColor = MaterialTheme.colorScheme.primary
    val iconColor = listOf(island.left, island.right, island.expandedLeft, island.expandedRight)
        .firstOrNull { it.widgetId == null && it.text.isNullOrBlank() && it.supportsIconColor }
        ?.iconColor
    if (iconColor != null && iconColor.mode != CustomColorMode.DOMINANT) {
        return resolveCustomIslandColor(iconColor, themeColor, null)
    }
    return rememberCustomIslandDominantColor(island).first ?: themeColor
}

@Composable
internal fun customIslandSources(island: CustomIsland): CustomIslandSources {
    LocalLockedIslandSources.current?.let { return it }
    val media by MediaPlaybackState.currentTrack.collectAsState()
    val current by NotificationActivityState.current.collectAsState()
    val activities by NotificationActivityState.eligibleActivities.collectAsState()
    val notifications by CustomIslandNotifications.active.collectAsState()
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    val lockScreenPolicy by ScreenStateTracker.lockScreenNotificationPolicy.collectAsState()
    return remember(island, media, current, activities, notifications, locked, lockScreenPolicy) {
        island.resolveSources(media, current, activities, notifications, locked, lockScreenPolicy)
    }
}

internal val CustomIslandImage.placeholderIcon
    get() = when (this) {
        CustomIslandImage.APP_ICON -> LarpIcons.Apps
        CustomIslandImage.NOTIFICATION_ICON -> LarpIcons.Notifications
        CustomIslandImage.ALBUM_ART -> LarpIcons.PhotoLibrary
        CustomIslandImage.NOTIFICATION_IMAGE -> LarpIcons.Notifications
    }

@Composable
internal fun rememberCustomIslandImageBitmap(
    source: CustomIslandImage,
    sources: CustomIslandSources,
    appOverride: String? = null,
): Bitmap? {
    val context = LocalContext.current
    val app = appOverride ?: sources.appPackage
    val notificationArtwork = sources.image
    val notificationSmallIcon = sources.notificationIcon
    return when (source) {
        CustomIslandImage.ALBUM_ART -> sources.media.albumArt
        CustomIslandImage.APP_ICON -> if (app != null) key(app) {
            val icon by produceState<Bitmap?>(null, context, app) {
                value = withContext(Dispatchers.IO) { NotificationActivityState.getOrLoadAppIcon(context, app) }
            }
            icon
        } else null
        CustomIslandImage.NOTIFICATION_ICON -> if (notificationSmallIcon != null) {
            val configuration = LocalConfiguration.current
            val cacheKey = NotificationIconCacheKey(notificationSmallIcon, configuration.densityDpi, configuration.uiMode)
            rememberNotificationImage(
                notificationKey = sources.notificationKey,
                source = cacheKey,
                cachedBitmap = notificationIconCache.get(cacheKey)?.takeUnless(Bitmap::isRecycled),
            ) {
                loadNotificationSmallIconBitmap(context, notificationSmallIcon)?.also {
                    notificationIconCache.put(cacheKey, it)
                }
            }
        } else null
        CustomIslandImage.NOTIFICATION_IMAGE -> if (notificationArtwork != null) {
            rememberNotificationImage(sources.notificationKey, notificationArtwork) {
                runCatching { notificationArtwork.load(context) }.getOrNull()
            }
        } else null
    }?.takeUnless(Bitmap::isRecycled)
}

@Composable
private fun rememberNotificationImage(
    notificationKey: String?,
    source: Any,
    cachedBitmap: Bitmap? = null,
    load: () -> Bitmap?,
): Bitmap? {
    val context = LocalContext.current
    return key(context, notificationKey) {
        // Reposts replace the source object. Keep the rendered image while decoding the update.
        val bitmap by produceState(cachedBitmap, source) {
            val previous = value
            value = cachedBitmap ?: withContext(Dispatchers.IO) { reuseUnchangedNotificationBitmap(previous, load()) }
        }
        bitmap
    }
}

@Composable
internal fun CustomIslandExpandedBackground(
    island: CustomIsland,
    sources: CustomIslandSources,
    backgroundOpacity: Float,
    preview: Boolean,
    dominantColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val style = supportedExpandedArtworkStyle(island.backgroundStyle)
    if (style == OverlayPreferences.ExpandedBackgroundStyle.NONE) return
    val imageSource = island.effectiveBackgroundImage
    val appOverride = remember(island) {
        island.associatedAppPackage { widgetId -> CustomIslandWidgets.info(widgetId)?.provider?.packageName }
    }
    val resolvedApp = when {
        island.visibility == CustomIslandVisibility.CONDITIONAL && sources.appPackage != null -> sources.appPackage
        else -> appOverride ?: sources.appPackage
    }
    val bitmap = rememberCustomIslandImageBitmap(
        source = imageSource,
        sources = sources,
        appOverride = resolvedApp,
    )
    val accent = dominantColor ?: MaterialTheme.colorScheme.primary
    if (bitmap != null) {
        ExpandedImageBackground(
            bitmap = bitmap,
            style = style,
            isVertical = false,
            backgroundOpacity = backgroundOpacity,
            tint = if (imageSource == CustomIslandImage.NOTIFICATION_ICON) accent else null,
            modifier = modifier,
        )
    } else if (preview) {
        val previewBrush = when (style) {
            OverlayPreferences.ExpandedBackgroundStyle.NONE -> return
            OverlayPreferences.ExpandedBackgroundStyle.BASIC_FADED -> Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to accent.copy(alpha = 0.42f),
                    0.55f to accent.copy(alpha = 0.14f),
                    1.00f to Color.Transparent,
                ),
            )
            OverlayPreferences.ExpandedBackgroundStyle.PARTICLES,
            OverlayPreferences.ExpandedBackgroundStyle.BLENDED -> Brush.horizontalGradient(
                colorStops = arrayOf(
                    0.00f to accent.copy(alpha = 0.52f),
                    0.45f to accent.copy(alpha = 0.24f),
                    0.80f to accent.copy(alpha = 0.08f),
                    1.00f to Color.Transparent,
                ),
            )
            OverlayPreferences.ExpandedBackgroundStyle.FULL_BACKGROUND -> Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to accent.copy(alpha = 0.42f),
                    0.50f to accent.copy(alpha = 0.28f),
                    1.00f to accent.copy(alpha = 0.18f),
                ),
            )
            OverlayPreferences.ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND -> Brush.verticalGradient(
                colorStops = arrayOf(
                    0.00f to accent.copy(alpha = 0.34f),
                    0.50f to accent.copy(alpha = 0.22f),
                    1.00f to accent.copy(alpha = 0.12f),
                ),
            )
        }
        Box(
            modifier = modifier
                .graphicsLayer { alpha = backgroundOpacity }
                .background(previewBrush),
        )
    }
}

// Compact photos and app icons are cropped to a circle. Notification marks preserve their silhouette.
internal fun CustomIslandImage.compactImageSize(thickness: Dp): Dp =
    compactContentSize(thickness, circular = this != CustomIslandImage.NOTIFICATION_ICON)

@Composable
internal fun CustomIslandImageContent(
    source: CustomIslandImage,
    sources: CustomIslandSources,
    modifier: Modifier,
    compactThickness: Dp? = null,
    preview: Boolean,
    appOverride: String? = null,
    tint: Color? = null,
    preserveAspectRatio: Boolean = false,
) {
    val compactSize = compactThickness?.let { source.compactImageSize(it) }
    val compact = compactSize != null
    val bitmap = rememberCustomIslandImageBitmap(source, sources, appOverride)
    if (bitmap == null && !preview && !compact) return
    val hasNotificationIcon = !preview && source == CustomIslandImage.NOTIFICATION_ICON && sources.notificationIcon != null

    AnimatedContent(
        targetState = bitmap,
        transitionSpec = { islandIconSwapTransition(200) },
        contentAlignment = Alignment.Center,
        label = "custom_island_image",
    ) { currentBitmap ->
        val imageModifier = if (compactSize == null) modifier else {
            val width = if (source == CustomIslandImage.NOTIFICATION_ICON) {
                currentBitmap.compactIconWidth(compactSize)
            } else compactSize
            modifier.size(width, compactSize)
        }
        if (currentBitmap != null) {
            val image = remember(currentBitmap) { currentBitmap.asImageBitmap() }
            if (source == CustomIslandImage.NOTIFICATION_ICON) {
                val aspectModifier = if (preserveAspectRatio && currentBitmap.height > 0 && currentBitmap.width > 0) {
                    Modifier.aspectRatio(
                        (currentBitmap.width.toFloat() / currentBitmap.height.toFloat()).coerceIn(0.25f, 6f),
                        matchHeightConstraintsFirst = true,
                    )
                } else if (compact) Modifier else Modifier.padding(4.dp)
                Image(
                    bitmap = image,
                    contentDescription = source.label,
                    modifier = imageModifier.then(aspectModifier),
                    contentScale = ContentScale.Fit,
                    colorFilter = tint?.let { ColorFilter.tint(it) },
                )
            } else {
                Image(
                    bitmap = image,
                    contentDescription = source.label,
                    modifier = imageModifier.clip(if (compact) CircleShape else RoundedCornerShape(12.dp)),
                    contentScale = if (compact || source == CustomIslandImage.ALBUM_ART) ContentScale.Crop else ContentScale.Fit,
                )
            }
        } else if (hasNotificationIcon) {
            // Keep the morph's layout anchor while the notification icon is being decoded.
            Box(imageModifier)
        } else {
            val fallbackTint = if (source == CustomIslandImage.NOTIFICATION_ICON) {
                tint ?: MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outline
            }
            Box(imageModifier, contentAlignment = Alignment.Center) {
                Icon(
                    source.placeholderIcon,
                    source.label,
                    modifier = Modifier.size(compactThickness?.let { compactContentSize(it) } ?: 24.dp),
                    tint = fallbackTint,
                )
            }
        }
    }
}
