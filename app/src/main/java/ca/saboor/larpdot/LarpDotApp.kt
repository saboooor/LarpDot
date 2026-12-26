@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package ca.saboor.larpdot

import ca.saboor.larpdot.ui.theme.LarpIcons

import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ca.saboor.larpdot.cutout.CutoutDetector
import ca.saboor.larpdot.navigation.Destination
import ca.saboor.larpdot.service.DotAccessibilityService
import ca.saboor.larpdot.service.DotOverlayService
import ca.saboor.larpdot.service.NotificationAccessService
import ca.saboor.larpdot.service.OverlayPreferences
import ca.saboor.larpdot.service.ShizukuCompat
import ca.saboor.larpdot.ui.components.AppTourOverlay
import ca.saboor.larpdot.ui.components.AppTourState
import ca.saboor.larpdot.ui.components.AppTourStep
import ca.saboor.larpdot.ui.components.LocalAppTour
import ca.saboor.larpdot.ui.components.LocalFloatingNavigationPadding
import ca.saboor.larpdot.ui.components.LocalSubPageTopBarOwner
import ca.saboor.larpdot.ui.components.SubPageTopBarOwner
import ca.saboor.larpdot.ui.components.SubPageTopBarState
import ca.saboor.larpdot.ui.components.appTourTarget
import ca.saboor.larpdot.ui.components.hasNotificationAccess
import ca.saboor.larpdot.ui.overlay.hasFullBackdropBlur
import ca.saboor.larpdot.ui.screens.AppearanceScreen
import ca.saboor.larpdot.ui.screens.HomeScreen
import ca.saboor.larpdot.ui.screens.IslandsScreen
import ca.saboor.larpdot.ui.screens.MiscScreen
import ca.saboor.larpdot.ui.screens.SetupScreen
import ca.saboor.larpdot.ui.theme.LarpMotion

private class TabTopBarEntry(
    val token: Any,
    val state: SubPageTopBarState,
)

private val SubPageTopBarTitleShape = RoundedCornerShape(8.dp)
private const val GITHUB_REPOSITORY_URL = "https://github.com/saboooor/LarpDot"

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LarpDotApp() {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val tabTravel = with(density) { 14.dp.roundToPx() }
    val topBarTravel = with(density) { 12.dp.roundToPx() }

    var selectedDestinationName by rememberSaveable { mutableStateOf(Destination.Islands.name) }
    val selectedDestination = Destination.entries.firstOrNull { it.name == selectedDestinationName } ?: Destination.Islands
    var islandsResetTick by rememberSaveable { mutableIntStateOf(0) }
    var settingsResetTick by rememberSaveable { mutableIntStateOf(0) }
    val tabTopBars = remember { mutableStateMapOf<Destination, TabTopBarEntry>() }
    val tour = remember { AppTourState() }

    val isEnabled by OverlayPreferences.isEnabledFlow.collectAsState()
    val isAccessibilityConnected by DotAccessibilityService.isServiceConnected.collectAsState()
    val isListenerConnected by NotificationAccessService.isListenerConnected.collectAsState()
    var setupOpen by rememberSaveable { mutableStateOf(!OverlayPreferences.hasSeenSetup(context)) }
    var permissionCheckTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                ShizukuCompat.refreshStatus()
                permissionCheckTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val needsCoreSetup = remember(permissionCheckTick, isAccessibilityConnected, isListenerConnected, setupOpen) {
        val hasNotif = isListenerConnected || hasNotificationAccess(context)
        val hasDisplay = isAccessibilityConnected ||
            DotAccessibilityService.isAccessibilityEnabled(context) ||
            Settings.canDrawOverlays(context)
        !hasNotif || !hasDisplay
    }

    LaunchedEffect(tour.step, setupOpen, needsCoreSetup, isEnabled, selectedDestination) {
        if (setupOpen) return@LaunchedEffect
        when (tour.step) {
            AppTourStep.SETUP -> if (!needsCoreSetup) tour.activate(AppTourStep.SETUP)
            AppTourStep.ENABLE -> if (isEnabled) tour.activate(AppTourStep.ENABLE)
            AppTourStep.ISLANDS -> if (selectedDestination == Destination.Islands) tour.activate(AppTourStep.ISLANDS)
            else -> Unit
        }
    }

    val cutoutConfig by OverlayPreferences.cutoutConfigFlow.collectAsState()

    fun syncOverlayService(promptIfMissing: Boolean = false) {
        val hasAccessibility = DotAccessibilityService.isAccessibilityEnabled(context)
        val hasOverlay = Settings.canDrawOverlays(context)
        when {
            hasAccessibility -> DotOverlayService.stop(context)
            hasOverlay -> DotOverlayService.start(context)
            promptIfMissing -> setupOpen = true
        }
    }

    LaunchedEffect(isEnabled, isAccessibilityConnected, permissionCheckTick) {
        if (isEnabled && !isAccessibilityConnected && !DotOverlayService.isRunning.value &&
            Settings.canDrawOverlays(context)
        ) {
            DotOverlayService.start(context)
        }
    }

    // Automatically locate the camera hole punch cutout and re-detect on config or alignment changes
    val cutoutInfo = remember(configuration, cutoutConfig) { CutoutDetector.detect(context) }

    // Synchronize overlay service when toggle state changes
    fun handleToggle(enabled: Boolean) {
        OverlayPreferences.setOverlayEnabled(context, enabled)
        if (enabled) syncOverlayService(promptIfMissing = true)
    }

    if (setupOpen) {
        fun closeSetup() {
            OverlayPreferences.markSetupSeen(context)
            setupOpen = false
            permissionCheckTick++
            if (isEnabled) syncOverlayService()
        }
        SetupScreen(
            cutoutInfo = cutoutInfo,
            onClose = ::closeSetup,
            onStartTour = {
                closeSetup()
                selectedDestinationName = Destination.Islands.name
                islandsResetTick++
                tour.start()
            },
        )
        return
    }

    CompositionLocalProvider(LocalAppTour provides tour) {
        Box(modifier = Modifier.fillMaxSize()) {
            val showBottomNavigation = tabTopBars[selectedDestination]?.state?.showBottomNavigation != false &&
                WindowInsets.ime.getBottom(density) == 0
            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    val activeSubPage = tabTopBars[selectedDestination]?.state
                    AnimatedContent(
                        targetState = activeSubPage,
                        contentKey = { it?.key },
                        transitionSpec = {
                            val dir = when {
                                targetState != null && initialState == null -> 1
                                targetState == null && initialState != null -> -1
                                else -> 0
                            }
                            if (dir != 0) {
                                LarpMotion.horizontalSlideTransition(dir, topBarTravel)
                            } else {
                                fadeIn(LarpMotion.fade(160)) togetherWith fadeOut(LarpMotion.fade(120))
                            }
                        },
                        label = "dynamic_top_bar",
                    ) { subPage ->
                        if (subPage != null) {
                            TopAppBar(
                                navigationIcon = {
                                    IconButton(shapes = IconButtonDefaults.shapes(), onClick = subPage.onBack) {
                                        Icon(
                                            imageVector = LarpIcons.ArrowBack,
                                            contentDescription = "Back",
                                        )
                                    }
                                },
                                title = {
                                    val onTitleClick = subPage.onTitleClick
                                    Column(
                                        modifier = if (onTitleClick != null) {
                                            Modifier
                                                .clip(SubPageTopBarTitleShape)
                                                .clickable(onClick = onTitleClick)
                                                .padding(horizontal = 4.dp, vertical = 2.dp)
                                        } else Modifier,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = subPage.title,
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            if (onTitleClick != null) {
                                                Icon(
                                                    imageVector = LarpIcons.Edit,
                                                    contentDescription = "Rename",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                        }
                                        if (subPage.subtitle.isNotBlank()) {
                                            Text(
                                                text = subPage.subtitle,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                },
                                actions = {
                                    subPage.actions?.invoke(this)
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        } else {
                            TopAppBar(
                                title = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colorResource(R.color.ic_launcher_background),
                                            border = BorderStroke(
                                                width = 0.75.dp,
                                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                            ),
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Image(
                                                painter = painterResource(R.drawable.ic_launcher_foreground),
                                                contentDescription = null,
                                                modifier = Modifier.fillMaxSize().scale(1.5f),
                                            )
                                        }
                                        Text(
                                            text = "LarpDot",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                },
                                actions = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        if (!hasFullBackdropBlur) {
                                            val uriHandler = LocalUriHandler.current
                                            IconButton(shapes = IconButtonDefaults.shapes(), onClick = {
                                                runCatching { uriHandler.openUri(GITHUB_REPOSITORY_URL) }
                                                    .onFailure {
                                                        Toast.makeText(context, R.string.error_open_github, Toast.LENGTH_SHORT).show()
                                                    }
                                            }) {
                                                Icon(
                                                    painter = painterResource(R.drawable.ic_github),
                                                    contentDescription = stringResource(R.string.action_open_github),
                                                    modifier = Modifier.size(20.dp),
                                                )
                                            }
                                        }
                                        FilledTonalButton(
                                            onClick = { setupOpen = true },
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
                                            modifier = Modifier.height(32.dp).appTourTarget(AppTourStep.SETUP),
                                            shapes = ButtonDefaults.shapes(shape = MaterialTheme.shapes.small),
                                        ) {
                                            Icon(
                                                imageVector = LarpIcons.Settings,
                                                contentDescription = null,
                                                modifier = Modifier.size(15.dp),
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = stringResource(R.string.action_setup),
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                            if (needsCoreSetup) {
                                                Spacer(modifier = Modifier.width(5.dp))
                                                Box(
                                                    modifier = Modifier
                                                        .size(7.dp)
                                                        .clip(CircleShape)
                                                        .background(MaterialTheme.colorScheme.error),
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(8.dp))

                                        Switch(
                                            checked = isEnabled,
                                            onCheckedChange = { handleToggle(it) },
                                            modifier = Modifier.padding(end = 12.dp).appTourTarget(AppTourStep.ENABLE),
                                        )
                                    }
                                },
                                colors = TopAppBarDefaults.topAppBarColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                                ),
                            )
                        }
                    }
                },
                bottomBar = {
                    if (showBottomNavigation) FloatingBottomNavigation {
                        Destination.entries.forEach { item ->
                            val tourStep = when (item) {
                                Destination.Islands -> AppTourStep.ISLANDS
                                else -> null
                            }
                            FloatingNavigationTab(
                                selected = item == selectedDestination,
                                label = stringResource(item.labelRes),
                                icon = item.icon,
                                onClick = {
                                    if (item == selectedDestination) {
                                        when (item) {
                                            Destination.Islands -> islandsResetTick++
                                            Destination.Settings -> settingsResetTick++
                                            Destination.Appearance, Destination.Misc -> Unit
                                        }
                                    }
                                    selectedDestinationName = item.name
                                    tourStep?.let(tour::activate)
                                },
                                // Reserve enough room for the longest label on narrow phones.
                                modifier = Modifier.weight(if (item == Destination.Appearance) 1.35f else 1f)
                                    .then(tourStep?.let { Modifier.appTourTarget(it) } ?: Modifier),
                            )
                        }
                    }
                }
            ) { innerPadding ->
                val direction = LocalLayoutDirection.current
                val floatingNavigationPadding = if (showBottomNavigation) innerPadding.calculateBottomPadding() else 0.dp
                val contentInsets = PaddingValues(
                    start = innerPadding.calculateStartPadding(direction),
                    top = innerPadding.calculateTopPadding(),
                    end = innerPadding.calculateEndPadding(direction),
                    bottom = if (showBottomNavigation) 0.dp else innerPadding.calculateBottomPadding(),
                )
                AnimatedContent(
                    targetState = selectedDestination,
                    modifier = Modifier.padding(contentInsets).consumeWindowInsets(contentInsets).fillMaxSize().clipToBounds(),
                    label = "root_tab",
                    transitionSpec = {
                        val direction = if (targetState.ordinal > initialState.ordinal) 1 else -1
                        LarpMotion.horizontalSlideTransition(direction, tabTravel, enterDelayMillis = 30)
                    },
                ) { destination ->
                    val topBarOwner = remember(destination) {
                        SubPageTopBarOwner { token, state ->
                            if (state != null) {
                                tabTopBars[destination] = TabTopBarEntry(token, state)
                            } else if (tabTopBars[destination]?.token === token) {
                                tabTopBars.remove(destination)
                            }
                        }
                    }
                    CompositionLocalProvider(
                        LocalSubPageTopBarOwner provides topBarOwner,
                        LocalFloatingNavigationPadding provides floatingNavigationPadding,
                    ) {
                        when (destination) {
                            Destination.Islands -> IslandsScreen(
                                cutoutInfo = cutoutInfo,
                                resetTick = islandsResetTick,
                            )
                            Destination.Appearance -> AppearanceScreen()
                            Destination.Misc -> MiscScreen()
                            Destination.Settings -> HomeScreen(
                                resetTick = settingsResetTick,
                            )
                        }
                    }
                }
            }
            AppTourOverlay(tour) { selectedDestinationName = it.name }
        }
    }
}

@Composable
private fun FloatingNavigationTab(
    selected: Boolean,
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val indicatorProgress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "tab indicator",
    )
    val indicatorColor = MaterialTheme.colorScheme.secondaryContainer
    Surface(
        selected = selected,
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Tab },
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onSecondaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
    ) {
        Column(
            modifier = Modifier.defaultMinSize(minWidth = 56.dp, minHeight = 48.dp)
                .drawBehind {
                    val progress = indicatorProgress.coerceIn(0f, 1f)
                    val width = size.width * progress
                    drawRoundRect(
                        color = indicatorColor,
                        topLeft = Offset((size.width - width) / 2f, 0f),
                        size = Size(width, size.height),
                        cornerRadius = CornerRadius(minOf(width, size.height) / 2f),
                        alpha = progress,
                    )
                }
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun FloatingBottomNavigation(content: @Composable RowScope.() -> Unit) {
    Box(
        modifier = Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.width(IntrinsicSize.Max).selectableGroup().padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                content = content,
            )
        }
    }
}
