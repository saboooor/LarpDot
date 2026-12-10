package ca.saboor.larpdot.ui.screens

import android.content.Context

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.BindSubPageTopBar
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LocalAppTour
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.theme.LarpIcons
import ca.saboor.larpdot.ui.theme.LarpMotion

internal enum class BuiltInIsland(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
) {
    MUSIC(
        title = "Music",
        subtitle = "Now playing, album art & visualizer",
        icon = LarpIcons.MusicNote,
    ),
    LIVE_ACTIVITIES(
        title = "Live Activities",
        subtitle = "Notifications, calls, battery & Bluetooth",
        icon = LarpIcons.NotificationsActive,
    ),
    FLASHLIGHT(
        title = "Flashlight",
        subtitle = "Torch beam & brightness control",
        icon = LarpIcons.FlashlightOn,
    ),
}

@Composable
internal fun IslandsScreen(
    cutoutInfo: CutoutInfo,
    onStartTour: () -> Unit,
    resetTick: Int = 0,
) {
    val tour = LocalAppTour.current
    val slideTravel = with(LocalDensity.current) { 18.dp.roundToPx() }
    var activeBuiltIn by rememberSaveable { mutableStateOf<BuiltInIsland?>(null) }
    var handledResetTick by rememberSaveable { mutableIntStateOf(resetTick) }

    LaunchedEffect(resetTick) {
        if (resetTick != handledResetTick) {
            handledResetTick = resetTick
            activeBuiltIn = null
        }
    }

    LaunchedEffect(tour?.step) {
        when (tour?.step) {
            AppTourStep.MUSIC_WIDTH,
            AppTourStep.MUSIC_WING_PREVIEW,
            AppTourStep.MUSIC_WING_SETTINGS,
            AppTourStep.MUSIC_TRACK_PREVIEW,
            AppTourStep.MUSIC_TRACK_SETTINGS,
            AppTourStep.MUSIC_PLAYBACK_PREVIEW,
            AppTourStep.MUSIC_PLAYBACK_SETTINGS,
            -> activeBuiltIn = BuiltInIsland.MUSIC
            AppTourStep.MUSIC, AppTourStep.NEW_ISLAND -> activeBuiltIn = null
            else -> Unit
        }
    }

    AnimatedContent(
        targetState = activeBuiltIn,
        modifier = Modifier.fillMaxSize().clipToBounds(),
        label = "islands_hub_page",
        transitionSpec = {
            val direction = if (targetState != null) 1 else -1
            LarpMotion.horizontalSlideTransition(direction, slideTravel)
        },
    ) { island ->
        if (island == null) {
            CustomIslandScreen(
                cutoutInfo = cutoutInfo,
                resetTick = resetTick,
                builtInSection = {
                    BuiltInIslandsSection(
                        onStartTour = onStartTour,
                        onOpen = { target ->
                            activeBuiltIn = target
                            if (target == BuiltInIsland.MUSIC) {
                                tour?.activate(AppTourStep.MUSIC)
                            }
                        },
                    )
                },
            )
        } else {
            val context = LocalContext.current
            val enabled = island.enabled()
            var showBehaviour by rememberSaveable(island) { mutableStateOf(false) }
            if (island == activeBuiltIn) {
                BackHandler { activeBuiltIn = null }
                BindSubPageTopBar(
                    key = "builtin_${island.name}",
                    title = island.title,
                    subtitle = island.subtitle,
                    onBack = { activeBuiltIn = null },
                    actions = {
                        IconButton(onClick = { showBehaviour = true }) {
                            Icon(LarpIcons.Tune, contentDescription = "${island.title} behaviour")
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = { island.setEnabled(context, it) },
                            modifier = Modifier.padding(end = 8.dp).semantics {
                                contentDescription = "Show ${island.title} in island"
                            },
                        )
                    },
                )
            }
            val behaviourOpen = showBehaviour && island == activeBuiltIn
            when (island) {
                BuiltInIsland.MUSIC -> MusicScreen(
                    cutoutInfo = cutoutInfo,
                    modifier = Modifier.fillMaxSize(),
                )
                BuiltInIsland.LIVE_ACTIVITIES -> LiveActivitiesScreen(
                    cutoutInfo = cutoutInfo,
                    modifier = Modifier.fillMaxSize(),
                    showBehaviour = behaviourOpen,
                    onDismissBehaviour = { showBehaviour = false },
                )
                BuiltInIsland.FLASHLIGHT -> FlashlightScreen(
                    cutoutInfo = cutoutInfo,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            if (behaviourOpen && island != BuiltInIsland.LIVE_ACTIVITIES) {
                IslandBehaviourDialog("${island.title} behaviour", onDismiss = { showBehaviour = false }) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (island == BuiltInIsland.MUSIC) MusicBehaviourSettings()
                        else FlashlightBehaviourSettings()
                    }
                }
            }
        }
    }
}

@Composable
private fun BuiltInIslandsSection(
    onStartTour: () -> Unit,
    onOpen: (BuiltInIsland) -> Unit,
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Islands", style = MaterialTheme.typography.titleLarge)
        LarpCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BuiltInIsland.entries.forEach { island ->
                    val enabled = island.enabled()
                    LarpListItem(
                        title = island.title,
                        subtitle = island.subtitle,
                        icon = island.icon,
                        highlighted = enabled,
                        modifier = if (island == BuiltInIsland.MUSIC) Modifier.appTourTarget(AppTourStep.MUSIC) else Modifier,
                        onClick = { onOpen(island) },
                        trailing = {
                            Switch(
                                checked = enabled,
                                onCheckedChange = { island.setEnabled(context, it) },
                                modifier = Modifier.semantics { contentDescription = "Show ${island.title} in island" },
                            )
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = LarpIcons.ArrowForwardIos,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 4.dp).size(14.dp),
                            )
                        },
                    )
                }
                LarpListItem(
                    title = "Take a tour",
                    subtitle = "Learn where to tap as you use the app",
                    icon = LarpIcons.TouchApp,
                    onClick = onStartTour,
                )
            }
        }
    }
}

@Composable
private fun BuiltInIsland.enabled(): Boolean = when (this) {
    BuiltInIsland.MUSIC -> OverlayPreferences.showMusicIslandFlow.collectAsState().value
    BuiltInIsland.LIVE_ACTIVITIES -> OverlayPreferences.notificationActivitySettingsFlow.collectAsState().value.enabled
    BuiltInIsland.FLASHLIGHT -> OverlayPreferences.showFlashlightIslandFlow.collectAsState().value
}

private fun BuiltInIsland.setEnabled(context: Context, enabled: Boolean) {
    when (this) {
        BuiltInIsland.MUSIC -> OverlayPreferences.setShowMusicIslandEnabled(context, enabled)
        BuiltInIsland.LIVE_ACTIVITIES -> OverlayPreferences.setNotificationActivitySettings(
            context,
            OverlayPreferences.notificationActivitySettingsFlow.value.copy(enabled = enabled),
        )
        BuiltInIsland.FLASHLIGHT -> OverlayPreferences.setShowFlashlightIslandEnabled(context, enabled)
    }
}

@Composable
internal fun IslandBehaviourDialog(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    val maxHeight = LocalConfiguration.current.screenHeightDp.dp * 0.62f
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Box(Modifier.heightIn(max = maxHeight)) { content() } },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
