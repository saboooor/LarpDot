package ca.saboor.larpdot.ui.overlay

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.media.MediaTrackInfo
import ca.saboor.larpdot.service.OverlayPreferences

private fun compactTimestampWidthSample(durationMs: Long, timestamp: OverlayPreferences.MinimizedMusicTimestamp): String {
    val time = if (durationMs > 0L) formatTime(durationMs) else "88:88:88"
    val prefix = if (timestamp == OverlayPreferences.MinimizedMusicTimestamp.REMAINING) "-" else ""
    return prefix + time.map { if (it.isDigit()) '8' else it }.joinToString("")
}

@Composable
internal fun secondaryMusicRightInfoExtent(
    mediaInfo: MediaTrackInfo,
    timestamp: OverlayPreferences.MinimizedMusicTimestamp,
    showTitle: Boolean,
    visualizerWidth: Dp,
    isLandscape: Boolean,
): Dp {
    val info = compactMusicRightInfo(timestamp, showTitle && mediaInfo.title.isNotBlank(), visualizerWidth > 0.dp)
    if (info == CompactMusicRightInfo.NONE) return 0.dp
    if (info == CompactMusicRightInfo.VISUALIZER) return if (isLandscape) 12.dp else visualizerWidth.coerceAtMost(96.dp)

    val sample = if (info == CompactMusicRightInfo.TIMESTAMP) {
        compactTimestampWidthSample(mediaInfo.durationMs, timestamp)
    } else mediaInfo.title
    val textMeasurer = rememberTextMeasurer()
    val style = compactMusicWingTextStyle()
    val density = LocalDensity.current
    return remember(sample, style, textMeasurer, density) {
        val size = textMeasurer.measure(sample, style, softWrap = false, maxLines = 1).size
        with(density) { (size.width.toDp() + 2.dp).coerceAtMost(96.dp) }
    }
}

@Composable
internal fun rememberRequestedCompactMediaWings(
    mediaInfo: MediaTrackInfo,
    extraWidthDp: Float,
    showTitle: Boolean,
    announcing: Boolean,
    visualizerWidthDp: Float,
    cameraDiameterDp: Float,
    landscape: Boolean,
    collapseRightWing: Boolean = false,
    wingPlacement: CompactWingPlacement = CompactWingPlacement.SPLIT,
): CompactMediaWings {
    val albumArtStyle = rememberMinimizedArtworkStyle()
    val showProgressRing by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val leftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = compactMusicWingTextStyle()
    val hasTitleSide = leftSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ||
        rightSide == OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE
    val hasArtSide = leftSide == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART ||
        rightSide == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART
    val hasVisualizerSide = leftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ||
        rightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER
    val hasArt = mediaInfo.albumArt != null
    val mediaTitle = mediaInfo.title
    val mediaArtist = mediaInfo.artist
    val mediaDurationMs = mediaInfo.durationMs
    val hasMedia = mediaInfo.hasMedia

    return remember(
        albumArtStyle,
        showProgressRing,
        leftSide,
        rightSide,
        density,
        textMeasurer,
        labelStyle,
        hasArt,
        mediaTitle,
        mediaArtist,
        mediaDurationMs,
        hasMedia,
        extraWidthDp,
        showTitle,
        announcing,
        visualizerWidthDp,
        cameraDiameterDp,
        landscape,
        collapseRightWing,
        wingPlacement,
    ) {
        fun sideTimestampWidth(side: OverlayPreferences.MinimizedMusicSideContent): Float {
            val ts = timestampForMusicSide(side)
            if (ts == OverlayPreferences.MinimizedMusicTimestamp.NONE) return 0f
            return textMeasurer.measure(
                AnnotatedString(compactTimestampWidthSample(mediaDurationMs, ts)),
                style = labelStyle, softWrap = false, maxLines = 1,
            ).size.width / density + 8f
        }

        fun textWidth(text: String): Float = textMeasurer.measure(
            AnnotatedString(text), style = labelStyle, softWrap = false, maxLines = 1,
        ).size.width / density + 1f

        if (wingPlacement != CompactWingPlacement.SPLIT && (!announcing || landscape)) {
            val thickness = cameraDiameterDp.dp
            val nestedArt = albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED
            val hasRing = showProgressRing && hasMedia && mediaDurationMs > 0L
            val ringSize = compactBatteryRingDiameter(thickness)
            val artSize = if (nestedArt) {
                val size = compactNestedArtworkSize(thickness)
                if (hasRing) maxOf(size, ringSize) else size
            } else if (!hasArt) {
                if (hasRing) ringSize else thickness.coerceIn(16.dp, 32.dp)
            } else thickness
            fun extent(side: OverlayPreferences.MinimizedMusicSideContent, padding: Boolean): Float {
                val inset = if (padding) 8f else 0f
                return when (side) {
                    OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART ->
                        (artSize + if (nestedArt && padding) compactEndInset(thickness, artSize) else 0.dp).value
                    OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ->
                        if (visualizerWidthDp <= 0f) 0f else if (landscape) 13.5f else visualizerWidthDp + inset
                    OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ->
                        if (landscape || mediaTitle.isBlank()) 0f else textWidth(mediaTitle) + inset
                    OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
                    OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
                    -> if (mediaDurationMs <= 0L) 0f else sideTimestampWidth(side) - 8f + if (landscape) 0f else inset
                }
            }
            return@remember CompactMediaWings(
                extent(leftSide, wingPlacement != CompactWingPlacement.TRAILING),
                extent(rightSide, wingPlacement != CompactWingPlacement.LEADING),
            )
        }

        if (!landscape && !announcing && collapseRightWing) {
            val thickness = cameraDiameterDp.dp
            val leftLeadingDp = when (leftSide) {
                OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART ->
                    compactMediaBaseExtraDp(
                        albumArtStyle,
                        thickness,
                        showProgressRing && hasMedia,
                        compactRadialGaugeExtraDp(thickness),
                    ).value / 2f
                OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ->
                    if (visualizerWidthDp > 0f) visualizerWidthDp + 8f else 24f
                OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE -> {
                    val base = compactMediaBaseExtraDp(OverlayPreferences.AlbumArtStyle.NESTED, thickness, false).value
                    compactTextMediaWings(
                        baseExtraDp = base,
                        titleWidthDp = textWidth(mediaTitle),
                        artistWidthDp = 0f,
                        announcing = false,
                    ).leadingDp
                }
                OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
                OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
                -> sideTimestampWidth(leftSide).coerceAtLeast(24f)
            }
            return@remember CompactMediaWings(leadingDp = leftLeadingDp, trailingDp = 0f)
        }

        if (!landscape && announcing) {
            val thickness = cameraDiameterDp.dp
            val nestedArtworkSize = compactNestedArtworkSize(thickness)
            val renderedArtworkSize = if (showProgressRing && hasMedia && mediaDurationMs > 0L) {
                maxOf(nestedArtworkSize, compactBatteryRingDiameter(thickness))
            } else {
                nestedArtworkSize
            }
            val baseExtra = when {
                !hasArtSide -> compactMediaBaseExtraDp(OverlayPreferences.AlbumArtStyle.NESTED, thickness, false).value
                albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED -> cameraDiameterDp + renderedArtworkSize.value
                else -> compactMediaBaseExtraDp(albumArtStyle, thickness, showProgressRing).value
            }
            compactTextMediaWings(
                baseExtraDp = baseExtra,
                titleWidthDp = textWidth(mediaTitle.ifBlank { "Playing Track" }),
                artistWidthDp = textWidth(mediaArtist.ifBlank { "Media Player" }),
                announcing = true,
                announcementArtWidthDp = if (leftSide == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART &&
                    albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED && hasArt
                ) {
                    val startInset = compactEndInset(thickness, renderedArtworkSize)
                    (renderedArtworkSize + startInset + 4.dp).value
                } else 0f,
                announcementVisualizerWidthDp = if (rightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER && visualizerWidthDp > 0f) {
                    visualizerWidthDp + 4f
                } else 0f,
                announcementEndInsetDp = (cameraDiameterDp / 3f).coerceAtLeast(8f),
            )
        } else if (!landscape && (hasTitleSide || showTitle)) {
            val thickness = cameraDiameterDp.dp
            val nestedArtworkSize = compactNestedArtworkSize(thickness)
            val renderedArtworkSize = if (showProgressRing && hasMedia && mediaDurationMs > 0L) {
                maxOf(nestedArtworkSize, compactBatteryRingDiameter(thickness))
            } else {
                nestedArtworkSize
            }
            val baseExtra = when {
                !hasArtSide -> maxOf(extraWidthDp, sideTimestampWidth(leftSide) * 2f, sideTimestampWidth(rightSide) * 2f)
                albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED -> cameraDiameterDp + renderedArtworkSize.value
                else -> compactMediaBaseExtraDp(albumArtStyle, thickness, showProgressRing).value
            }
            val baseWings = compactTextMediaWings(
                baseExtraDp = baseExtra,
                titleWidthDp = textWidth(mediaTitle),
                artistWidthDp = 0f,
                announcing = false,
            )
            val extraWing = maxOf(
                sideTimestampWidth(leftSide),
                sideTimestampWidth(rightSide),
                if (hasVisualizerSide && visualizerWidthDp > 0f) visualizerWidthDp + 8f else 0f,
            )
            CompactMediaWings(
                maxOf(baseWings.leadingDp, extraWing),
                maxOf(baseWings.trailingDp, extraWing),
            )
        } else {
            val timeExtraWidth = maxOf(sideTimestampWidth(leftSide), sideTimestampWidth(rightSide)) * 2f
            val artExtra = if (hasArtSide) extraWidthDp else maxOf(48f, timeExtraWidth)
            compactMediaWings(maxOf(artExtra, timeExtraWidth), if (hasVisualizerSide) visualizerWidthDp else 0f)
        }
    }
}

@Composable
internal fun shouldHideSecondaryBubblesForAnnouncement(
    requested: CompactMediaWings,
    cameraDiameterDp: Float,
    cameraCenterXPx: Float,
    leadingBubbleExtentDp: Float,
    trailingBubbleExtentDp: Float,
): Boolean {
    val percent by OverlayPreferences.minimizedMaxWidthPercent.collectAsState()
    val density = LocalDensity.current.density
    val screenWidth = LocalView.current.width.takeIf { it > 0 }?.let { it / density }
        ?: LocalConfiguration.current.screenWidthDp.toFloat()
    return shouldHideSecondaryBubblesForAnnouncement(
        requested = requested,
        diameter = cameraDiameterDp,
        screenWidth = screenWidth,
        cameraX = cameraCenterXPx / density,
        maxWidthPercent = percent,
        leftBubbleExtentDp = leadingBubbleExtentDp,
        rightBubbleExtentDp = trailingBubbleExtentDp,
    )
}

@Composable
internal fun configuredCompactMediaWings(
    mediaInfo: MediaTrackInfo,
    extraWidthDp: Float,
    showTitle: Boolean,
    announcing: Boolean,
    visualizerWidthDp: Float,
    cameraDiameterDp: Float,
    cameraCenterXPx: Float,
    landscape: Boolean,
    leadingBubbleExtentDp: Float = 0f,
    trailingBubbleExtentDp: Float = 0f,
    hasRightWingContent: Boolean = true,
    hasRightBubble: Boolean = false,
    requestedWings: CompactMediaWings? = null,
    fitSymmetrically: Boolean = true,
    cameraSpanDp: Float = cameraDiameterDp,
): CompactMediaWings {
    val collapseRightWing = !landscape && !announcing && !hasRightWingContent && hasRightBubble
    val requested = if (collapseRightWing) {
        rememberRequestedCompactMediaWings(
            mediaInfo = mediaInfo,
            extraWidthDp = extraWidthDp,
            showTitle = showTitle,
            announcing = false,
            visualizerWidthDp = visualizerWidthDp,
            cameraDiameterDp = cameraDiameterDp,
            landscape = false,
            collapseRightWing = true,
        )
    } else {
        requestedWings ?: rememberRequestedCompactMediaWings(
            mediaInfo = mediaInfo,
            extraWidthDp = extraWidthDp,
            showTitle = showTitle,
            announcing = announcing,
            visualizerWidthDp = visualizerWidthDp,
            cameraDiameterDp = cameraDiameterDp,
            landscape = landscape,
        )
    }
    if (landscape) return requested
    val adjusted = collapseEmptyTrailingWing(requested, hasRightWingContent, hasRightBubble)
    return rememberFittedCompactWings(
        adjusted, cameraSpanDp, cameraCenterXPx,
        leadingBubbleExtentDp, trailingBubbleExtentDp,
        symmetric = fitSymmetrically && !announcing && (hasRightWingContent || !hasRightBubble),
    )
}

@Composable
internal fun rememberAnnouncementCompactWings(
    title: String,
    subtitle: String,
    cameraDiameterDp: Float,
    leadingChromeDp: Float,
    trailingChromeDp: Float,
    baseExtraDp: Float,
): CompactMediaWings {
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = compactMusicWingTextStyle()
    return remember(
        title, subtitle, cameraDiameterDp, leadingChromeDp, trailingChromeDp,
        baseExtraDp, density, textMeasurer, labelStyle,
    ) {
        fun measureWidthDp(text: String): Float {
            if (text.isBlank()) return 0f
            return textMeasurer.measure(
                AnnotatedString(text),
                style = labelStyle,
                softWrap = false,
                maxLines = 1,
            ).size.width / density + 1f
        }
        val endInset = (cameraDiameterDp / 3f).coerceAtLeast(8f)
        val titleW = measureWidthDp(title)
        val subtitleW = measureWidthDp(subtitle)
        val leadingArtDp = when {
            titleW > 0f -> if (leadingChromeDp > 0f) leadingChromeDp + endInset + 4f else endInset
            leadingChromeDp > 0f -> leadingChromeDp + endInset
            else -> maxOf(baseExtraDp / 2f, endInset)
        }
        val trailingChromeTotalDp = if (subtitleW > 0f && trailingChromeDp > 0f) trailingChromeDp + 4f else trailingChromeDp
        compactTextMediaWings(
            baseExtraDp = baseExtraDp,
            titleWidthDp = titleW,
            artistWidthDp = subtitleW,
            announcing = true,
            announcementArtWidthDp = leadingArtDp,
            announcementVisualizerWidthDp = trailingChromeTotalDp,
            announcementEndInsetDp = endInset,
        )
    }
}

@Composable
internal fun rememberFittedCompactWings(
    requested: CompactMediaWings,
    cameraDiameterDp: Float,
    cameraCenterXPx: Float,
    leadingBubbleExtentDp: Float = 0f,
    trailingBubbleExtentDp: Float = 0f,
    symmetric: Boolean = true,
): CompactMediaWings {
    val percent by OverlayPreferences.minimizedMaxWidthPercent.collectAsState()
    val density = LocalDensity.current.density
    val screenWidth = LocalView.current.width.takeIf { it > 0 }?.let { it / density }
        ?: LocalConfiguration.current.screenWidthDp.toFloat()
    return fitCompactMediaWings(
        requested, cameraDiameterDp, screenWidth, cameraCenterXPx / density, percent,
        leadingBubbleExtentDp, trailingBubbleExtentDp, symmetric,
    )
}
