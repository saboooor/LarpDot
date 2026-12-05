package ca.saboor.larpdot.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.cutout.CutoutInfo
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.LarpCard
import ca.saboor.larpdot.ui.components.LarpListItem
import ca.saboor.larpdot.ui.components.LarpSubPageTopBar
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
            BackHandler { activeBuiltIn = null }
            Column(modifier = Modifier.fillMaxSize()) {
                LarpSubPageTopBar(
                    title = island.title,
                    subtitle = island.subtitle,
                    onBack = { activeBuiltIn = null },
                )
                when (island) {
                    BuiltInIsland.MUSIC -> MusicScreen(
                        cutoutInfo = cutoutInfo,
                        modifier = Modifier.weight(1f),
                    )
                    BuiltInIsland.LIVE_ACTIVITIES -> LiveActivitiesScreen(
                        cutoutInfo = cutoutInfo,
                        modifier = Modifier.weight(1f),
                    )
                    BuiltInIsland.FLASHLIGHT -> FlashlightScreen(
                        cutoutInfo = cutoutInfo,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BuiltInIslandsSection(
    onOpen: (BuiltInIsland) -> Unit,
) {
    val context = LocalContext.current
    val showMusicIsland by OverlayPreferences.showMusicIslandFlow.collectAsState()
    val activitySettings by OverlayPreferences.notificationActivitySettingsFlow.collectAsState()
    val showFlashlightIsland by OverlayPreferences.showFlashlightIslandFlow.collectAsState()

    LaunchedEffect(Unit) {
        OverlayPreferences.isShowMusicIslandEnabled(context)
        OverlayPreferences.getNotificationActivitySettings(context)
        OverlayPreferences.isShowFlashlightIslandEnabled(context)
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Islands", style = MaterialTheme.typography.titleLarge)
        LarpCard {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LarpListItem(
                    title = BuiltInIsland.MUSIC.title,
                    subtitle = BuiltInIsland.MUSIC.subtitle,
                    icon = BuiltInIsland.MUSIC.icon,
                    highlighted = showMusicIsland,
                    modifier = Modifier.appTourTarget(AppTourStep.MUSIC),
                    onClick = { onOpen(BuiltInIsland.MUSIC) },
                    trailing = {
                        Switch(
                            checked = showMusicIsland,
                            onCheckedChange = { enabled ->
                                OverlayPreferences.setShowMusicIslandEnabled(context, enabled)
                            },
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
                LarpListItem(
                    title = BuiltInIsland.LIVE_ACTIVITIES.title,
                    subtitle = BuiltInIsland.LIVE_ACTIVITIES.subtitle,
                    icon = BuiltInIsland.LIVE_ACTIVITIES.icon,
                    highlighted = activitySettings.enabled,
                    onClick = { onOpen(BuiltInIsland.LIVE_ACTIVITIES) },
                    trailing = {
                        Switch(
                            checked = activitySettings.enabled,
                            onCheckedChange = { enabled ->
                                OverlayPreferences.setNotificationActivitySettings(
                                    context,
                                    activitySettings.copy(enabled = enabled),
                                )
                            },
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
                LarpListItem(
                    title = BuiltInIsland.FLASHLIGHT.title,
                    subtitle = BuiltInIsland.FLASHLIGHT.subtitle,
                    icon = BuiltInIsland.FLASHLIGHT.icon,
                    highlighted = showFlashlightIsland,
                    onClick = { onOpen(BuiltInIsland.FLASHLIGHT) },
                    trailing = {
                        Switch(
                            checked = showFlashlightIsland,
                            onCheckedChange = { enabled ->
                                OverlayPreferences.setShowFlashlightIslandEnabled(context, enabled)
                            },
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
        }
    }
}
