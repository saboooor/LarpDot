package ca.saboor.larpdot.ui.overlay

import android.content.pm.LauncherApps
import android.content.pm.LauncherActivityInfo
import android.os.Process
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.Bitmap
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.flow.first
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.notification.NotificationActionUnlock
import ca.saboor.larpdot.notification.NotificationActivityState
import ca.saboor.larpdot.service.*
import ca.saboor.larpdot.ui.theme.LarpIcons
import java.util.Date
import kotlinx.coroutines.delay

private val Ember = Color(0xFFFFBB8B)
private val Ash = Color(0xFFE6D4CA)
private val Surface = Color.White.copy(alpha = .08f)
private val Sky = Color(0xFFB5CCFF)

@Composable
internal fun CampfireLayout(
    enabled: Boolean,
    topInset: Dp,
    interactive: Boolean,
    preview: Boolean = false,
    keyboardFocus: (Boolean) -> Unit = {},
    onLaunch: () -> Unit = {},
    cameraX: Dp,
    cameraSpan: Dp,
    slot: CustomIslandSlot,
    search: CampfireAppSearch? = null,
    components: @Composable (Dp) -> Unit,
) {
    if (!enabled) {
        components(topInset)
        return
    }
    val x = slot.paddingX.dp
    val y = slot.paddingY.dp
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState(), enabled = interactive || preview)
        .padding(horizontal = x, vertical = y)) {
        Campfire(search = search, interactive = interactive, preview = preview, keyboardFocus = keyboardFocus, onLaunch = onLaunch,
            cameraX = cameraX - x, cameraSpan = cameraSpan,
            cameraBottom = (topInset - y).coerceAtLeast(0.dp))
        if (search?.searching != true) components(0.dp)
    }
}

@Composable
internal fun Campfire(
    modifier: Modifier = Modifier,
    interactive: Boolean,
    keyboardFocus: (Boolean) -> Unit = {},
    onLaunch: () -> Unit = {},
    preview: Boolean = false,
    cameraX: Dp = 0.dp,
    cameraSpan: Dp = 0.dp,
    cameraBottom: Dp = 0.dp,
    search: CampfireAppSearch? = null,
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
        CampfireClock(DateFormat.getTimeFormat(context).format(date), DateFormat.getLongDateFormat(context).format(date),
            cameraX, cameraSpan, cameraBottom)
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) feed@{
            when {
                locked && !preview -> CampfireRow("Unlock to search apps", "", LarpIcons.Lock, Ember)
                card != null -> {
                    TextButton(modifier = Modifier.islandSpread(), onClick = { selectedCard = null }) { Text("Back", color = Ember) }
                    Text(card.title, Modifier.islandSpread(), color = Color.White, style = MaterialTheme.typography.titleLarge)
                    if (card.summary.isNotEmpty()) Text(card.summary, Modifier.islandSpread(), color = Ember)
                    if (card.detail.isNotEmpty()) Text(card.detail, Modifier.islandSpread(), color = Ash)
                }
                else -> {
                    CampfireSearchField(search, interactive && !preview, keyboardFocus)
                    if (search?.searching == true) return@feed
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
    }
}

@Composable
private fun CampfireClock(time: String, date: String, cameraX: Dp, cameraSpan: Dp, cameraBottom: Dp) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val hasCamera = cameraBottom > 0.dp && cameraSpan > 0.dp
        val left = (cameraX - cameraSpan / 2 - 6.dp).coerceIn(0.dp, maxWidth)
        val right = (maxWidth - cameraX - cameraSpan / 2 - 6.dp).coerceIn(0.dp, maxWidth)
        val timeStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold)
        val measuredTime = rememberTextMeasurer().measure(time, style = timeStyle, softWrap = false).size
        val textWidth = with(LocalDensity.current) { measuredTime.width.toDp() }
        val useRight = hasCamera && left < textWidth && right >= textWidth
        val available = if (!hasCamera) maxWidth else if (useRight) right else left
        val beside = available >= textWidth
        val top = if (hasCamera && !beside) cameraBottom else 0.dp
        val sceneWidth = minOf(maxWidth * .46f, (maxWidth - textWidth).coerceAtLeast(0.dp))
        val stackScene = sceneWidth < 44.dp
        val sceneAlignment = if (useRight) AbsoluteAlignment.BottomLeft else AbsoluteAlignment.BottomRight
        val clockWidth = if (stackScene) maxWidth else maxWidth - sceneWidth
        Box(Modifier.matchParentSize()) {
            CampfireScene(Modifier.align(sceneAlignment).islandSpread().then(
                if (stackScene) Modifier.fillMaxWidth().height(72.dp) else Modifier.width(sceneWidth).fillMaxHeight()))
        }
        Column(Modifier.align(if (useRight && beside) AbsoluteAlignment.TopRight else AbsoluteAlignment.TopLeft)
            .width(if (beside) minOf(available, clockWidth) else clockWidth).islandSpread()
            .padding(bottom = if (stackScene) 72.dp else 0.dp)
            .heightIn(min = maxOf(84.dp, cameraBottom))
            .padding(top = top), verticalArrangement = Arrangement.Center) {
            Text(time, color = Color.White, style = timeStyle)
            Text(date, color = Ash, style = MaterialTheme.typography.labelMedium)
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
    bitmap: Bitmap? = null, date: Date? = null, onClick: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().islandSpread().clip(RoundedCornerShape(12.dp)).background(Surface)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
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

internal class CampfireAppSearch(
    val query: String,
    val update: (String) -> Unit,
    val matches: List<LauncherActivityInfo>?,
    val launch: (LauncherActivityInfo) -> Unit,
) {
    val searching get() = query.isNotBlank()
}

@Composable
internal fun rememberCampfireAppSearch(onLaunch: () -> Unit): CampfireAppSearch {
    val c = LocalContext.current
    val launcher = remember(c) { c.getSystemService(LauncherApps::class.java) }
    var query by remember { mutableStateOf("") }
    val searching = query.isNotBlank()
    val apps by produceState<List<Pair<LauncherActivityInfo, String>>?>(null, launcher, searching) {
        if (!searching) { value = null; return@produceState }
        value = withContext(Dispatchers.IO) {
            if (launcher == null) return@withContext emptyList()
            launcher.profiles.flatMap { user ->
                runCatching { launcher.getActivityList(null, user) }.getOrDefault(emptyList())
            }.map { it to it.label.toString() }.sortedBy { it.second.lowercase() }
        }
    }
    val matches = remember(apps, query) { apps?.mapNotNull { (app, label) ->
        campfireSearchRank(label, query.trim())?.let { rank -> rank to app }
    }?.sortedBy { it.first }?.map { it.second } }
    val latestLaunch by rememberUpdatedState(onLaunch)
    fun launch(app: LauncherActivityInfo) {
        NotificationActionUnlock.run(c) {
            if (launcher != null && runCatching {
                launcher.startMainActivity(app.componentName, app.user, null, null)
            }.isSuccess) latestLaunch()
        }
    }
    return remember(query, matches, launcher) { CampfireAppSearch(query, { query = it }, matches, ::launch) }
}

@Composable
private fun CampfireSearchField(search: CampfireAppSearch?, interactive: Boolean, keyboardFocus: (Boolean) -> Unit) {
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
    TextField(search?.query.orEmpty(), { search?.update(it) }, Modifier.fillMaxWidth().islandSpread().focusRequester(requester), singleLine = true, enabled = active,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { search?.matches?.firstOrNull()?.let(search.launch) }),
        placeholder = { Text("Search apps") }, leadingIcon = { Icon(LarpIcons.Search, null) },
        trailingIcon = if (search?.query.isNullOrEmpty()) null else { { IconButton(onClick = { search.update("") }) {
            Icon(LarpIcons.Close, "Clear search")
        } } }, shape = RoundedCornerShape(28.dp),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.White.copy(alpha = .12f), unfocusedContainerColor = Surface, disabledContainerColor = Surface,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, disabledIndicatorColor = Color.Transparent,
            focusedTextColor = Color.White, unfocusedTextColor = Color.White, cursorColor = Ember,
            focusedLeadingIconColor = Ember, unfocusedLeadingIconColor = Ash, disabledLeadingIconColor = Ash,
            focusedPlaceholderColor = Ash, unfocusedPlaceholderColor = Ash, disabledPlaceholderColor = Ash))
}

@Composable
internal fun CampfireSearchResults(search: CampfireAppSearch, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val c = LocalContext.current
    val matches = search.matches
    LazyColumn(modifier.semantics { paneTitle = "App search results" }.heightIn(max = 206.dp), contentPadding = PaddingValues(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (matches.isNullOrEmpty()) item {
            Text(if (matches == null) "Loading apps…" else "No matching apps", Modifier.padding(8.dp),
                color = Ash, style = MaterialTheme.typography.bodySmall)
        }
        items(matches.orEmpty(), key = { "${it.user.hashCode()}/${it.componentName.flattenToString()}" }) { app ->
            val icon by produceState<Bitmap?>(null, app) {
                value = withContext(Dispatchers.IO) { runCatching { app.getBadgedIcon(0).toBitmap(96, 96) }.getOrNull() }
            }
            val (label, detail) = remember(c, app) {
                val name = app.label
                val badged = c.packageManager.getUserBadgedLabel(name, app.user).toString()
                badged to if (app.user != Process.myUserHandle() && badged == name.toString()) "Work profile" else ""
            }
            CampfireRow(label, detail, LarpIcons.Apps, Ember, bitmap = icon) { if (enabled) search.launch(app) }
        }
    }
}

internal fun campfireSearchRank(label: String, query: String): Int? = when {
    label.startsWith(query, ignoreCase = true) -> 0
    label.split(' ', '-', '_').any { it.startsWith(query, ignoreCase = true) } -> 1
    label.contains(query, ignoreCase = true) -> 2
    else -> null
}
