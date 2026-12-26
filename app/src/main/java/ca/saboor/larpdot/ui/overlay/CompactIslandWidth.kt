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

internal fun compactTimestampWidthSample(durationMs: Long, timestamp: OverlayPreferences.MinimizedMusicTimestamp): String {
    val time = if (durationMs > 0L) formatTime(durationMs) else "88:88:88"
    val prefix = if (timestamp == OverlayPreferences.MinimizedMusicTimestamp.REMAINING) "-" else ""
    return prefix + time.map { if (it.isDigit()) '8' else it }.joinToString("")
}

@Composable
internal fun secondaryMusicRightInfoExtent(
    thickness: Dp,
    mediaInfo: MediaTrackInfo,
    timestamp: OverlayPreferences.MinimizedMusicTimestamp,
    showTitle: Boolean,
    visualizerWidth: Dp,
    isLandscape: Boolean,
): Dp {
    val info = compactMusicRightInfo(timestamp, showTitle && mediaInfo.title.isNotBlank(), visualizerWidth > 0.dp)
    if (info == CompactMusicRightInfo.NONE) return 0.dp
    if (info == CompactMusicRightInfo.VISUALIZER) return if (isLandscape) secondaryVisualizerHeight else visualizerWidth.coerceAtMost(96.dp)

    val sample = if (info == CompactMusicRightInfo.TIMESTAMP) {
        compactTimestampWidthSample(mediaInfo.durationMs, timestamp)
    } else mediaInfo.title
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val style = compactMusicWingTextStyle().forCompactLabel(sample, thickness, density)
    return remember(sample, info, style, textMeasurer, density) {
        val width = if (info == CompactMusicRightInfo.TIMESTAMP) textMeasurer.compactCounterWidthPx(sample, style)
            else textMeasurer.measure(sample, style, softWrap = false, maxLines = 1).size.width
        with(density) { (width.toDp() + 2.dp).coerceAtMost(96.dp) }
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
    // A placement asks for each item's own footprint. The normal centered
    // shell can still reserve two matching widths after placement is resolved.
    wingPlacement: CompactWingPlacement? = null,
): CompactMediaWings {
    val albumArtStyle = rememberMinimizedArtworkStyle()
    val showProgressRing by OverlayPreferences.showMinimizedProgressOutlineFlow.collectAsState()
    val leftSide by OverlayPreferences.minimizedMusicLeftSideFlow.collectAsState()
    val rightSide by OverlayPreferences.minimizedMusicRightSideFlow.collectAsState()
    val density = LocalDensity.current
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
        val thickness = cameraDiameterDp.dp
        val hasRing = showProgressRing && hasMedia && mediaDurationMs > 0L
        val infoInset = compactMusicInfoInset(
            thickness, hasArt && albumArtStyle != OverlayPreferences.AlbumArtStyle.NESTED, hasRing,
        )
        val visualizerInset = compactVisualizerInset(thickness)
        fun sideTimestampWidth(side: OverlayPreferences.MinimizedMusicSideContent): Float {
            val ts = timestampForMusicSide(side)
            if (ts == OverlayPreferences.MinimizedMusicTimestamp.NONE) return 0f
            val sample = compactTimestampWidthSample(mediaDurationMs, ts)
            val style = labelStyle.forCompactLabel(sample, thickness, density)
            return textMeasurer.compactCounterWidthPx(sample, style) / density.density + infoInset.value
        }

        fun textWidth(text: String): Float {
            val style = if (announcing) labelStyle else labelStyle.forCompactLabel(text, thickness, density)
            return textMeasurer.measure(text, style, softWrap = false, maxLines = 1).size.width / density.density + 1f
        }

        val renderedArtworkSize = if (hasRing) compactCircleDiameter(thickness) else compactNestedArtworkSize(thickness)
        if (wingPlacement != null && (!announcing || landscape)) {
            val insetArtwork = albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED || (!hasArt && hasRing)
            val artSize = when {
                insetArtwork -> renderedArtworkSize
                !hasArt -> thickness.coerceIn(16.dp, 32.dp)
                else -> thickness
            }
            fun extent(side: OverlayPreferences.MinimizedMusicSideContent, padding: Boolean): Float {
                val inset = when {
                    !padding -> 0f
                    side == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER -> visualizerInset.value
                    else -> infoInset.value
                }
                return when (side) {
                    OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART ->
                        (artSize + if (insetArtwork && padding) compactEndInset(thickness, artSize) else 0.dp).value
                    OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ->
                        if (visualizerWidthDp <= 0f) 0f else (if (landscape) compactVisualizerHeight.value else visualizerWidthDp) + inset
                    OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE ->
                        if (landscape || mediaTitle.isBlank()) 0f else textWidth(mediaTitle) + inset
                    OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
                    OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
                    -> if (mediaDurationMs <= 0L) 0f else sideTimestampWidth(side) - infoInset.value + inset
                }
            }
            return@remember CompactMediaWings(
                extent(leftSide, wingPlacement != CompactWingPlacement.TRAILING),
                extent(rightSide, wingPlacement != CompactWingPlacement.LEADING),
            )
        }

        if (!landscape && !announcing && collapseRightWing) {
            val leftLeadingDp = when (leftSide) {
                OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART ->
                    compactMediaBaseExtraDp(
                        albumArtStyle,
                        thickness,
                        showProgressRing && hasMedia,
                    ).value / 2f
                OverlayPreferences.MinimizedMusicSideContent.VISUALIZER ->
                    if (visualizerWidthDp > 0f) visualizerWidthDp + visualizerInset.value else 24f
                OverlayPreferences.MinimizedMusicSideContent.SONG_TITLE -> {
                    val base = compactMediaBaseExtraDp(OverlayPreferences.AlbumArtStyle.NESTED, thickness, false).value
                    compactTextMediaWings(
                        baseExtraDp = base,
                        titleWidthDp = textWidth(mediaTitle),
                        artistWidthDp = 0f,
                        announcing = false,
                        outerInsetDp = infoInset.value,
                    ).leadingDp
                }
                OverlayPreferences.MinimizedMusicSideContent.TIME_LEFT,
                OverlayPreferences.MinimizedMusicSideContent.TIME_ELAPSED,
                -> sideTimestampWidth(leftSide).coerceAtLeast(24f)
            }
            return@remember CompactMediaWings(leadingDp = leftLeadingDp, trailingDp = 0f)
        }

        if (!landscape && announcing) {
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
                announcementArtWidthDp = when {
                    leftSide == OverlayPreferences.MinimizedMusicSideContent.ALBUM_ART &&
                        albumArtStyle == OverlayPreferences.AlbumArtStyle.NESTED && hasArt ->
                        (renderedArtworkSize + compactEndInset(thickness, renderedArtworkSize) + compactContentGap).value
                    leftSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER && visualizerWidthDp > 0f ->
                        visualizerWidthDp + visualizerInset.value + compactContentGap.value
                    else -> infoInset.value
                },
                announcementVisualizerWidthDp = if (rightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER && visualizerWidthDp > 0f) {
                    visualizerWidthDp + compactContentGap.value
                } else 0f,
                outerInsetDp = if (rightSide == OverlayPreferences.MinimizedMusicSideContent.VISUALIZER) {
                    visualizerInset.value
                } else infoInset.value,
            )
        } else if (!landscape && (hasTitleSide || showTitle)) {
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
                outerInsetDp = infoInset.value,
            )
            val extraWing = maxOf(
                sideTimestampWidth(leftSide),
                sideTimestampWidth(rightSide),
                if (hasVisualizerSide && visualizerWidthDp > 0f) visualizerWidthDp + visualizerInset.value else 0f,
            )
            CompactMediaWings(
                maxOf(baseWings.leadingDp, extraWing),
                maxOf(baseWings.trailingDp, extraWing),
            )
        } else {
            val timeExtraWidth = maxOf(sideTimestampWidth(leftSide), sideTimestampWidth(rightSide)) * 2f
            val artExtra = if (hasArtSide) extraWidthDp else maxOf(48f, timeExtraWidth)
            compactMediaWings(maxOf(artExtra, timeExtraWidth), if (hasVisualizerSide) visualizerWidthDp else 0f, visualizerInset)
        }
    }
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
    insets: CompactInsets,
    leadingChromeDp: Float,
    trailingChromeDp: Float,
    baseExtraDp: Float,
): CompactMediaWings {
    val density = LocalDensity.current.density
    val textMeasurer = rememberTextMeasurer()
    val labelStyle = compactMusicWingTextStyle()
    return remember(
        title, subtitle, insets, leadingChromeDp, trailingChromeDp,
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
        val startInset = insets.leading.value
        val titleW = measureWidthDp(title)
        val subtitleW = measureWidthDp(subtitle)
        val leadingArtDp = when {
            titleW > 0f -> if (leadingChromeDp > 0f) leadingChromeDp + startInset + 4f else startInset
            leadingChromeDp > 0f -> leadingChromeDp + startInset
            else -> maxOf(baseExtraDp / 2f, startInset)
        }
        val trailingChromeTotalDp = if (subtitleW > 0f && trailingChromeDp > 0f) trailingChromeDp + 4f else trailingChromeDp
        compactTextMediaWings(
            baseExtraDp = baseExtraDp,
            titleWidthDp = titleW,
            artistWidthDp = subtitleW,
            announcing = true,
            announcementArtWidthDp = leadingArtDp,
            announcementVisualizerWidthDp = trailingChromeTotalDp,
            outerInsetDp = insets.trailing.value,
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
