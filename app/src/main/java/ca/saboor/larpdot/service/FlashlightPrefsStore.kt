package ca.saboor.larpdot.service

import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.StateFlow

internal object FlashlightPrefsStore {
    private const val KEY_BOOST_STRENGTH = "flashlight_boost_strength"
    private const val KEY_FLASHLIGHT_BEAM_STYLE = "flashlight_beam_style"
    private const val KEY_FLASHLIGHT_ORIENTATION = "flashlight_orientation"
    private const val KEY_LEGACY_EXPANDED_STYLE = "flashlight_expanded_style"
    private const val KEY_LEGACY_BEAM_BLUR = "flashlight_beam_blur"
    private const val KEY_MINIMIZED_LEFT_SIDE = "minimized_flashlight_left_side"
    private const val KEY_MINIMIZED_RIGHT_SIDE = "minimized_flashlight_right_side"

    private val showFlashlightIsland = BooleanPref("show_flashlight_island", true)
    private val minimizedLeftSide = enumByNamePref(KEY_MINIMIZED_LEFT_SIDE, OverlayPreferences.MinimizedFlashlightSideContent.ICON)
    private val minimizedRightSide = enumByNamePref(KEY_MINIMIZED_RIGHT_SIDE, OverlayPreferences.MinimizedFlashlightSideContent.RADIAL_PROGRESS)
    private val showExpandedOutline = BooleanPref("show_expanded_flashlight_outline", true)
    private val showStepDots = BooleanPref("flashlight_show_step_dots", true)
    private val alwaysShowSecondaryInfo = BooleanPref("flashlight_always_show_secondary_info", false)
    private val collapseRightWing = BooleanPref("flashlight_collapse_right_wing", false)
    private val boost = BooleanPref("flashlight_boost_enabled", false)
    private val beamStyle = enumByNamePref(KEY_FLASHLIGHT_BEAM_STYLE, OverlayPreferences.FlashlightBeamStyle.REGULAR)
    private val orientation = enumByNamePref(KEY_FLASHLIGHT_ORIENTATION, OverlayPreferences.FlashlightOrientation.VERTICAL)
    private var migratedLegacyLayout = false

    val flashlightBeamStyleFlow: StateFlow<OverlayPreferences.FlashlightBeamStyle> get() = beamStyle.flow
    val flashlightOrientationFlow: StateFlow<OverlayPreferences.FlashlightOrientation> get() = orientation.flow
    val showFlashlightIslandFlow: StateFlow<Boolean> get() = showFlashlightIsland.flow
    val minimizedLeftSideFlow: StateFlow<OverlayPreferences.MinimizedFlashlightSideContent> get() = minimizedLeftSide.flow
    val minimizedRightSideFlow: StateFlow<OverlayPreferences.MinimizedFlashlightSideContent> get() = minimizedRightSide.flow
    val showExpandedFlashlightOutlineFlow: StateFlow<Boolean> get() = showExpandedOutline.flow
    val showFlashlightStepDotsFlow: StateFlow<Boolean> get() = showStepDots.flow
    val alwaysShowSecondaryInfoFlow: StateFlow<Boolean> get() = alwaysShowSecondaryInfo.flow
    val collapseRightWingFlow: StateFlow<Boolean> get() = collapseRightWing.flow
    val flashlightBoostFlow: StateFlow<Boolean> get() = boost.flow

    private fun migrateLegacyLayoutIfNeeded(prefs: SharedPreferences) {
        if (migratedLegacyLayout) return
        migratedLegacyLayout = true
        val hasStyle = prefs.contains(KEY_FLASHLIGHT_BEAM_STYLE)
        val hasOrientation = prefs.contains(KEY_FLASHLIGHT_ORIENTATION)
        if (hasStyle && hasOrientation) return
        val legacyStyle = prefs.getString(KEY_LEGACY_EXPANDED_STYLE, null)
        val legacyBlur = prefs.getBoolean(KEY_LEGACY_BEAM_BLUR, false)
        if (legacyStyle == null && !prefs.contains(KEY_LEGACY_BEAM_BLUR)) return
        val resolvedStyle = when {
            legacyStyle == "SLIDER" -> OverlayPreferences.FlashlightBeamStyle.SLIDER
            legacyBlur -> OverlayPreferences.FlashlightBeamStyle.BLURRED
            else -> OverlayPreferences.FlashlightBeamStyle.REGULAR
        }
        val resolvedOrientation = if (legacyStyle == "SLIDER") {
            OverlayPreferences.FlashlightOrientation.HORIZONTAL
        } else {
            OverlayPreferences.FlashlightOrientation.VERTICAL
        }
        prefs.edit {
            if (!hasStyle) putString(KEY_FLASHLIGHT_BEAM_STYLE, resolvedStyle.name)
            if (!hasOrientation) putString(KEY_FLASHLIGHT_ORIENTATION, resolvedOrientation.name)
        }
    }

    fun getFlashlightBeamStyle(prefs: SharedPreferences): OverlayPreferences.FlashlightBeamStyle {
        migrateLegacyLayoutIfNeeded(prefs)
        return beamStyle.get(prefs)
    }

    fun setFlashlightBeamStyle(prefs: SharedPreferences, style: OverlayPreferences.FlashlightBeamStyle) {
        migratedLegacyLayout = true
        beamStyle.set(prefs, style)
    }

    fun getFlashlightOrientation(prefs: SharedPreferences): OverlayPreferences.FlashlightOrientation {
        migrateLegacyLayoutIfNeeded(prefs)
        return orientation.get(prefs)
    }

    fun setFlashlightOrientation(prefs: SharedPreferences, value: OverlayPreferences.FlashlightOrientation) {
        migratedLegacyLayout = true
        orientation.set(prefs, value)
    }

    fun isShowFlashlightIslandEnabled(prefs: SharedPreferences): Boolean = showFlashlightIsland.get(prefs)
    fun setShowFlashlightIslandEnabled(prefs: SharedPreferences, enabled: Boolean) = showFlashlightIsland.set(prefs, enabled)

    fun getMinimizedLeftSide(prefs: SharedPreferences): OverlayPreferences.MinimizedFlashlightSideContent =
        minimizedLeftSide.get(prefs)

    fun setMinimizedLeftSide(prefs: SharedPreferences, value: OverlayPreferences.MinimizedFlashlightSideContent) =
        minimizedLeftSide.set(prefs, value)

    fun getMinimizedRightSide(prefs: SharedPreferences): OverlayPreferences.MinimizedFlashlightSideContent =
        minimizedRightSide.get(prefs)

    fun setMinimizedRightSide(prefs: SharedPreferences, value: OverlayPreferences.MinimizedFlashlightSideContent) =
        minimizedRightSide.set(prefs, value)

    fun isShowExpandedFlashlightOutlineEnabled(prefs: SharedPreferences): Boolean = showExpandedOutline.get(prefs)
    fun setShowExpandedFlashlightOutlineEnabled(prefs: SharedPreferences, enabled: Boolean) = showExpandedOutline.set(prefs, enabled)

    fun isShowFlashlightStepDotsEnabled(prefs: SharedPreferences): Boolean = showStepDots.get(prefs)
    fun setShowFlashlightStepDotsEnabled(prefs: SharedPreferences, enabled: Boolean) = showStepDots.set(prefs, enabled)

    fun isAlwaysShowSecondaryInfoEnabled(prefs: SharedPreferences): Boolean = alwaysShowSecondaryInfo.get(prefs)
    fun setAlwaysShowSecondaryInfoEnabled(prefs: SharedPreferences, enabled: Boolean) = alwaysShowSecondaryInfo.set(prefs, enabled)

    fun isCollapseRightWingEnabled(prefs: SharedPreferences): Boolean = collapseRightWing.get(prefs)
    fun setCollapseRightWingEnabled(prefs: SharedPreferences, enabled: Boolean) = collapseRightWing.set(prefs, enabled)

    fun isFlashlightBoostEnabled(prefs: SharedPreferences): Boolean = boost.get(prefs)
    fun setFlashlightBoostEnabled(prefs: SharedPreferences, enabled: Boolean) = boost.set(prefs, enabled)

    fun getBoostStrength(prefs: SharedPreferences): Int = prefs.getInt(KEY_BOOST_STRENGTH, 1)
    fun setBoostStrength(prefs: SharedPreferences, strength: Int) {
        prefs.edit { putInt(KEY_BOOST_STRENGTH, strength) }
    }
}
