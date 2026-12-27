package ca.saboor.larpdot.ui.overlay

import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.motionBlur
import ca.saboor.larpdot.ui.theme.motionFraction
import ca.saboor.larpdot.ui.theme.rememberMotionBlur
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.Date
import kotlin.math.roundToInt

private val Ember = Color(0xFFFFBB8B)
private val Ash = Color(0xFFE6D4CA)
private val Surface = Color.White.copy(alpha = .08f)
private val Sky = Color(0xFFB5CCFF)
private val SearchTouchPadding = 24.dp

// Apply one transform to all pages, including the navigation dots. Keep the
// camera cover and custom background in the shell's own coordinate space.
@Composable
internal fun campfirePageModifier(viewport: State<CampfireViewport>?): Modifier {
    if (viewport == null) return Modifier
    val blur = rememberMotionBlur()
    return Modifier.fillMaxWidth().graphicsLayer {
        val frame = viewport.value
        transformOrigin = TransformOrigin(.5f, 0f)
        scaleX = frame.scale
        scaleY = frame.scale
        translationY = frame.offsetY
        // Don't leak a blurred pixel into the compact row during measurement.
        alpha = if (frame.availableHeight > 0f) 1f else 0f
        renderEffect = blur.motionBlur(1f - motionFraction(frame.scale, .38f, .88f))
    }
}

@Composable
internal fun CampfireLayout(
    enabled: Boolean,
    topInset: Dp,
    interactive: Boolean,
    preview: Boolean = false,
    keyboardFocus: (Boolean) -> Unit = {},
    onLaunch: () -> Unit = {},
    slot: CustomIslandSlot,
    search: CampfireAppSearch? = null,
    viewport: State<CampfireViewport>? = null,
    components: @Composable (Dp) -> Unit,
) {
    if (!enabled) {
        components(topInset)
        return
    }
    val x = slot.paddingX.dp
    val y = slot.paddingY.dp
    // Count the camera clearance toward the default top margin. Extra padding
    // selected in the editor still moves the contents down.
    val topPadding = (y - minOf(topInset, 8.dp)).coerceAtLeast(0.dp)
    // An idle scroller still consumes vertical drags before the island can collapse.
    val scroll = rememberScrollState()
    val fieldHeight = remember { mutableIntStateOf(0) }
    val progress = search?.progress
    val searching = search?.searching == true
    LaunchedEffect(searching) { if (searching) scroll.scrollTo(0) }
    // Interpolate the visible viewport, even for feeds taller than the screen.
    // Measuring the full page keeps both endpoints available on a quick reversal.
    val searchViewport = if (progress == null) Modifier else Modifier.clipToBounds().layout { measurable, constraints ->
        val page = measurable.measure(constraints)
        val field = fieldHeight.intValue + topPadding.roundToPx() + y.roundToPx()
        val height = androidx.compose.ui.util.lerp(page.height, minOf(page.height, field), progress.value)
        layout(page.width, constraints.constrainHeight(height)) { page.place(0, 0) }
    }
    Column(Modifier.fillMaxWidth()
        .padding(top = topInset)
        .then(searchViewport)
        .verticalScroll(scroll, enabled = preview || (interactive && !searching && scroll.maxValue > 0))
        .padding(start = x, end = x, top = topPadding, bottom = y)) {
        Campfire(search = search, interactive = interactive, preview = preview,
            viewport = viewport, verticalPadding = topPadding + y,
            fieldHeight = fieldHeight,
            keyboardFocus = keyboardFocus, onLaunch = onLaunch) { components(0.dp) }
    }
}

@Composable
internal fun Campfire(
    modifier: Modifier = Modifier,
    interactive: Boolean,
    fieldHeight: MutableIntState = remember { mutableIntStateOf(0) },
    keyboardFocus: (Boolean) -> Unit = {},
    onLaunch: () -> Unit = {},
    preview: Boolean = false,
    search: CampfireAppSearch? = null,
    viewport: State<CampfireViewport>? = null,
    verticalPadding: Dp = 0.dp,
    components: @Composable () -> Unit = {},
) {
    val locked by ScreenStateTracker.isDeviceLocked.collectAsState()
    val context = LocalContext.current
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(60_000L - value % 60_000L)
        }
    }
    val date = Date(now)
    val cards by IslandProviders.campfireCards.collectAsState()
    var selectedCard by remember(locked) { mutableStateOf<String?>(null) }
    val card = cards[selectedCard]
    LaunchedEffect(selectedCard, card == null) { if (card == null) selectedCard = null }
    Column(modifier.fillMaxWidth()) {
        val showLock = locked && !preview
        val progress = search?.progress
        val hideOverview by remember(progress) { derivedStateOf { progress?.value == 1f } }
        if (!showLock && card == null) {
            CampfireHeader(search, interactive && !preview, keyboardFocus, viewport, verticalPadding, fieldHeight, hideOverview)
        } else CampfireScene(Modifier.fillMaxWidth().height(84.dp))
        if (hideOverview && !showLock && card == null) return@Column
        val overview = if (progress == null) Modifier else Modifier.layout { measurable, constraints ->
            val feed = measurable.measure(constraints)
            layout(feed.width, feed.height) {
                val opacity = 1f - motionFraction(progress.value, 0f, .52f)
                // Keep the endpoint measured for reversal. Invisible widgets must
                // neither receive taps nor allocate a layer as tall as the feed.
                if (opacity > 0f) feed.placeWithLayer(0, 0) {
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                    alpha = opacity
                }
            }
        }
        Column(Modifier.fillMaxWidth().then(overview)) {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                when {
                    showLock -> CampfireRow("Unlock to search apps", "", LarpIcons.Lock, Ember)
                    card != null -> {
                        TextButton(modifier = Modifier.islandSpread(), onClick = { selectedCard = null }) { Text("Back", color = Ember) }
                        Text(card.title, Modifier.islandSpread(), color = Color.White, style = MaterialTheme.typography.titleLarge)
                        if (card.summary.isNotEmpty()) Text(card.summary, Modifier.islandSpread(), color = Ember)
                        if (card.detail.isNotEmpty()) Text(card.detail, Modifier.islandSpread(), color = Ash)
                    }
                    else -> {
                        if (preview) {
                            CampfireRow("Next alarm · 7:30 AM", "Tomorrow", LarpIcons.Timer, Ember)
                            CampfireRow("Team lunch", "12:30 PM", LarpIcons.Layers, Sky, date = date)
                        } else {
                            if (interactive) DisposableEffect(context) {
                                val close = SystemEventManager.loadCampfireAccessories(context)
                                onDispose(close)
                            }
                            val accessories by SystemEventManager.accessories.collectAsState()
                            if (SystemEventManager.hasBluetoothPermission(context)) for (accessory in accessories.values) {
                                val levels = accessory.earbuds
                                val detail = listOfNotNull(accessory.battery?.let { "$it%" }, levels?.left?.let { "L $it%" },
                                    levels?.right?.let { "R $it%" }, levels?.case?.let { "Case $it%" }).joinToString(" · ")
                                CampfireRow(accessory.name, detail.ifEmpty { "Connected" }, LarpIcons.BluetoothConnected, Sky)
                            }
                            if (cards.isNotEmpty()) SectionLabel("From providers")
                            for ((key, provider) in cards) CampfireRow(provider.title, provider.summary, LarpIcons.Layers,
                                Sky, onClick = if (interactive) ({ selectedCard = key }) else null)
                            CampfireFeed(now, interactive, onLaunch)
                        }
                    }
                }
            }
            components()
        }
    }
}

@Composable
private fun CampfireHeader(
    search: CampfireAppSearch?,
    interactive: Boolean,
    keyboardFocus: (Boolean) -> Unit,
    viewport: State<CampfireViewport>?,
    verticalPadding: Dp,
    fieldHeight: MutableIntState,
    hideOverview: Boolean,
) {
    val blur = rememberMotionBlur()
    // The editor stays mounted and pinned to the camera throughout the transition.
    Layout(content = {
        Box(Modifier.onSizeChanged { fieldHeight.intValue = it.height }) {
            CampfireSearchField(search, interactive, keyboardFocus)
        }
        if (!hideOverview) {
            CampfireScene(Modifier.fillMaxWidth().height(84.dp))
        }
    }) { elements, constraints ->
        val field = elements.first().measure(constraints)
        val fire = elements.getOrNull(1)?.measure(constraints)
        // Allow half a line above and below the scene. As the island opens,
        // use that space and the empty sky above the flame before clipping it.
        val lineHeight = field.height - SearchTouchPadding.roundToPx()
        val gap = lineHeight / 2
        val height = if (fire == null) field.height else lineHeight * 2 + fire.height
        val paddedHeight = height + verticalPadding.roundToPx()
        val maxTightening = gap + 24.dp.roundToPx()
        layout(field.width, height) {
            if (fire != null) {
                val tighten = viewport?.value?.headerCompression(paddedHeight, maxTightening) ?: 0f
                val offset = gap - tighten.roundToInt()
                fire.placeWithLayer(0, lineHeight + offset) {
                    // Crop the sky at the text baseline's lower margin. Stars and
                    // drifting embers otherwise cross the letters mid-swipe.
                    if (offset < 0) {
                        clip = true
                        shape = GenericShape { bounds, _ ->
                            addRect(Rect(0f, -offset.toFloat(), bounds.width, bounds.height))
                        }
                    }
                    val amount = search?.progress?.value ?: 0f
                    renderEffect = blur.motionBlur(amount)
                    alpha = 1f - motionFraction(amount, 0.1f, 1f)
                }
            }
            field.place(0, 0)
        }
    }
}

@Composable
private fun CampfireFeed(now: Long, interactive: Boolean, onLaunch: () -> Unit) {
    val c = LocalContext.current
    val agenda by IslandGlances.agenda.collectAsState()
    val settings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val nextAlarm = remember(now) { IslandGlances.nextAlarm(c, now) }
    val events = if (settings.enabled) agenda else emptyList()
    if (nextAlarm != null || events.isNotEmpty()) SectionLabel("Agenda")
    nextAlarm?.let { alarm ->
        CampfireRow(alarm.title, alarm.text.orEmpty(), LarpIcons.Timer, Ember, onClick = if (interactive) ({
            NotificationActionUnlock.run(c) { if (NotificationActivityState.open(c, alarm)) onLaunch() }
        }) else null)
    }
    val hidden by IslandGlances.hiddenAgenda.collectAsState()
    var showHidden by remember { mutableStateOf(false) }
    if (hidden.isNotEmpty()) {
        TextButton(onClick = { showHidden = !showHidden }, enabled = interactive) {
            Text(if (showHidden) "Close hidden events" else "Hidden events (${hidden.size})", color = Ember)
        }
        if (showHidden) for (event in hidden) CampfireRow(event.title, "Restore event · ${event.text.orEmpty()}",
            LarpIcons.Layers, Ash, onClick = if (interactive) ({ IslandGlances.restoreEvent(c, event.calendarInstance) }) else null)
    }
    for (event in events) {
        val accent = event.notificationColor?.let { lerp(Color(it), Color.White, .45f) } ?: Sky
        CampfireRow(event.title, if (event.postedAtMillis <= now) "Now · ${event.text.orEmpty()}" else event.text.orEmpty(), LarpIcons.Layers, accent, date = Date(event.postedAtMillis),
            onClick = if (interactive && event.contentIntent != null) ({
                NotificationActionUnlock.run(c) {
                    val current = IslandGlances.agenda.value.firstOrNull { it.calendarInstance == event.calendarInstance }
                    if (current != null && NotificationActivityState.open(c, current)) onLaunch()
                }
            }) else null)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, Modifier.islandSpread().padding(start = 4.dp, top = 4.dp).semantics { heading() },
        color = Ash, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun CampfireRow(
    title: String, detail: String, icon: ImageVector, accent: Color,
    bitmap: Bitmap? = null, date: Date? = null, enabled: Boolean = true,
    onAppInfo: (() -> Unit)? = null, onClick: (() -> Unit)? = null,
) {
    val interaction = when {
        onClick == null -> Modifier
        onAppInfo == null -> Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        else -> Modifier.combinedClickable(
            enabled = enabled, role = Role.Button, onClick = onClick,
            onLongClickLabel = "App info", onLongClick = onAppInfo,
            hapticFeedbackEnabled = OverlayPreferences.hapticsEnabled,
        )
    }
    Row(Modifier.fillMaxWidth().islandSpread().clip(RoundedCornerShape(12.dp)).background(Surface)
        .then(interaction)
        .heightIn(min = 48.dp).padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(accent.copy(alpha = .13f)),
            contentAlignment = Alignment.Center) {
            when {
                date != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(DateFormat.format("MMM", date).toString(), color = accent, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                    Text(DateFormat.format("d", date).toString(), color = Color.White,
                        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                }
                bitmap != null && !bitmap.isRecycled -> Image(bitmap.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                else -> Icon(icon, null, Modifier.size(20.dp), tint = accent)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, style = MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, color = Ash, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onClick != null) Icon(LarpIcons.ArrowForwardIos, null, Modifier.size(14.dp), tint = Ash)
    }
}

@Composable
private fun CampfireSearchField(
    search: CampfireAppSearch?, interactive: Boolean, keyboardFocus: (Boolean) -> Unit,
) {
    val active = interactive && search != null
    val requester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focus by rememberUpdatedState(keyboardFocus)
    val window = LocalWindowInfo.current
    if (active) {
        DisposableEffect(Unit) {
            focus(true)
            onDispose { focus(false) }
        }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            snapshotFlow { window.isWindowFocused }.first { it }
            requester.requestFocus()
            keyboard?.show()
        }
    }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val value = search?.query.orEmpty()
    val style = MaterialTheme.typography.bodyLarge
    BasicTextField(
        value = value, onValueChange = { search?.update(it) },
        modifier = Modifier.fillMaxWidth().focusRequester(requester),
        singleLine = true, enabled = active, interactionSource = interaction,
        textStyle = style.copy(color = Color.White), cursorBrush = SolidColor(Ember),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { search?.matches?.firstOrNull()?.let(search.launch) }),
        decorationBox = { editor ->
            // Reserve the hit target below the line instead of centering
            // the text inside a padded Material field under the camera.
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = SearchTouchPadding),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(LarpIcons.Search, null, Modifier.size(24.dp), tint = if (focused) Ember else Ash)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("Search apps", style = style, color = Ash, maxLines = 1)
                    editor()
                }
                if (value.isNotEmpty()) {
                    IconButton(onClick = { search?.update("") }, enabled = active, modifier = Modifier.size(24.dp)) {
                        Icon(LarpIcons.Close, "Clear search", tint = Ash)
                    }
                }
            }
        },
    )
}

// IME insets change between composition and layout. Read them when measuring
// so even a moving keyboard caps the results in the same frame.
internal fun Modifier.campfireResultSpace(
    above: Boolean,
    cardTop: Dp,
    cardHeight: Dp,
    keyboardTopPx: Density.() -> Int,
) = layout { measurable, constraints ->
    val room = if (above) cardTop.roundToPx() else keyboardTopPx() - (cardTop + cardHeight).roundToPx()
    val max = (room - UP_NEXT_ISLAND_GAP_DP.roundToPx()).coerceIn(0, constraints.maxHeight)
    val results = measurable.measure(constraints.copy(minHeight = minOf(constraints.minHeight, max), maxHeight = max))
    layout(results.width, results.height) { results.place(0, 0) }
}

@Composable
internal fun CampfireSearchResults(search: CampfireAppSearch, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val matches = search.matches
    LazyColumn(modifier.semantics { paneTitle = "App search results" }.heightIn(max = 206.dp), contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (matches.isNullOrEmpty()) item {
            Text(if (matches == null) "Loading apps…" else "No matching apps", Modifier.padding(8.dp),
                color = Ash, style = MaterialTheme.typography.bodySmall)
        }
        items(matches.orEmpty(), key = { "${it.activity.user.hashCode()}/${it.activity.componentName.flattenToString()}" }) { app ->
            val icon by produceState<Bitmap?>(null, app) {
                value = withContext(Dispatchers.IO) { runCatching { app.activity.getBadgedIcon(0).toBitmap(96, 96) }.getOrNull() }
            }
            CampfireRow(app.label, app.detail, LarpIcons.Apps, Ember, bitmap = icon, enabled = enabled,
                onAppInfo = { search.showAppInfo(app) }, onClick = { search.launch(app) })
        }
    }
}
