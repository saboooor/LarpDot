package ca.saboor.larpdot.service

import android.view.Display
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

enum class ExpandedIslandListMode(val label: String, val lockScreen: Boolean, val alwaysOn: Boolean) {
    OFF("Off", false, false),
    LOCK_SCREEN("Lock screen", true, false),
    ALWAYS_ON("AOD", false, true),
    BOTH("Both", true, true),
}

internal enum class OverlayPresentation {
    HIDDEN, NORMAL, LOCK_LIST, AMBIENT_LIST;

    val isList get() = this == LOCK_LIST || this == AMBIENT_LIST
}

// NORMAL can span a lock/unlock without a change in presentation.
internal data class OverlayRequest(
    val presentation: OverlayPresentation,
    val onLockScreen: Boolean,
    val secure: Boolean,
    // Only an already visible list can carry over until the display settles.
    val pendingDisplayState: Int? = null,
    val hideCompact: Boolean = false,
) {
    val checkKeyguard get() = onLockScreen && secure
}

object OverlayVisibilityPolicy {
    fun visibilityFlow(): Flow<Boolean> = requestFlow().map { it.presentation != OverlayPresentation.HIDDEN }

    internal fun requestFlow(expandedOrMorphing: Flow<Boolean> = flowOf(false)): Flow<OverlayRequest> = combine(
        combine(
            OverlayPreferences.isEnabledFlow,
            OverlayPreferences.hideWhenScreenOffFlow,
            OverlayPreferences.hideOnLockScreenFlow,
            FullscreenStateTracker.isFullscreenOrGame,
            OverlayPreferences.hideInFullscreenFlow,
            FullscreenStateTracker.isLandscape,
            OverlayPreferences.hideInLandscapeFlow,
            SystemEventManager.isDoNotDisturbActive,
            OverlayPreferences.hideInDndFlow,
            ScreenStateTracker.lockScreenNotificationPolicy.map { it.isSecureLockScreen },
            expandedOrMorphing,
        ) { it },
        ScreenStateTracker.isScreenOn,
        ScreenStateTracker.isDeviceLocked,
        ScreenStateTracker.displayState,
        OverlayPreferences.expandedIslandListFlow,
    ) { values, screenOn, locked, displayState, mode ->
        request(
            isEnabled = values[0],
            isScreenOn = screenOn,
            isLocked = locked,
            displayState = displayState,
            mode = mode,
            hideWhenScreenOff = values[1],
            hideOnLockScreen = values[2],
            isFullscreen = values[3],
            hideInFullscreen = values[4],
            isLandscape = values[5],
            hideInLandscape = values[6],
            isDndActive = values[7],
            hideInDnd = values[8],
            secure = values[9],
            expandedOrMorphing = values[10],
        )
    }

    internal fun request(
        isEnabled: Boolean,
        isScreenOn: Boolean,
        isLocked: Boolean,
        displayState: Int,
        mode: ExpandedIslandListMode,
        secure: Boolean,
        hideWhenScreenOff: Boolean = true,
        hideOnLockScreen: Boolean = false,
        isFullscreen: Boolean = false,
        hideInFullscreen: Boolean = false,
        isLandscape: Boolean = false,
        hideInLandscape: Boolean = false,
        isDndActive: Boolean = false,
        hideInDnd: Boolean = false,
        expandedOrMorphing: Boolean = false,
    ): OverlayRequest {
        val isDozing = displayState == Display.STATE_DOZE || displayState == Display.STATE_DOZE_SUSPEND
        val awaitingDoze = mode.alwaysOn && !isScreenOn && !isDozing
        val list = when {
            mode.alwaysOn && isDozing -> OverlayPresentation.AMBIENT_LIST
            awaitingDoze -> OverlayPresentation.HIDDEN
            isScreenOn && isLocked && mode.lockScreen -> OverlayPresentation.LOCK_LIST
            else -> null
        }
        val visible = shouldShowOverlay(
            isEnabled, isScreenOn, hideWhenScreenOff && list == null,
            isLocked, hideOnLockScreen && list == null,
            isFullscreen, hideInFullscreen, isLandscape, hideInLandscape, isDndActive, hideInDnd,
        )
        // Fullscreen, landscape and DND can hide the compact stack while a card is open.
        // Keep observing System UI until the card finishes closing, even in immersive mode.
        val keepCard = !visible && isEnabled && isScreenOn && !isLocked && !isDozing && expandedOrMorphing
        val presentation = if (visible || keepCard) list ?: OverlayPresentation.NORMAL else OverlayPresentation.HIDDEN
        return OverlayRequest(
            presentation,
            onLockScreen = presentation != OverlayPresentation.HIDDEN && isScreenOn && isLocked && !isDozing,
            secure = secure,
            hideCompact = keepCard,
            pendingDisplayState = displayState.takeIf {
                visible && awaitingDoze && isLocked && mode.lockScreen
            },
        )
    }

    /**
     * Determines whether the island overlay window should be visible on screen based on
     * user master toggle, screen state, lock screen state, DND, and fullscreen/landscape rules.
     */
    fun shouldShowOverlay(
        isEnabled: Boolean,
        isScreenOn: Boolean,
        hideWhenScreenOff: Boolean,
        isLocked: Boolean,
        hideOnLockScreen: Boolean,
        isFullscreen: Boolean = false,
        hideInFullscreen: Boolean = false,
        isLandscape: Boolean = false,
        hideInLandscape: Boolean = false,
        isDndActive: Boolean = false,
        hideInDnd: Boolean = false,
    ): Boolean {
        val screenAllowed = if (hideWhenScreenOff) isScreenOn else true
        val lockAllowed = if (hideOnLockScreen) !isLocked else true
        val fullscreenAllowed = if (hideInFullscreen) !isFullscreen else true
        val landscapeAllowed = if (hideInLandscape) !isLandscape else true
        val dndAllowed = if (hideInDnd) !isDndActive else true
        return isEnabled && screenAllowed && lockAllowed && fullscreenAllowed && landscapeAllowed && dndAllowed
    }
}
