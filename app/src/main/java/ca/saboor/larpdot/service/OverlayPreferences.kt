package ca.saboor.larpdot.service

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.view.WindowManager
import ca.saboor.larpdot.cutout.CompactContentAlignment
import ca.saboor.larpdot.cutout.IslandCutoutMode
import ca.saboor.larpdot.notification.AutoAlertMode
import ca.saboor.larpdot.notification.NotificationActivitySettings
import ca.saboor.larpdot.ui.overlay.IslandPriorityItem
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val SYSTEM_COLOR_LABEL = "System color"

object OverlayPreferences {
    const val AUTO_ISLAND_CORNER_RADIUS = -1f
    const val MAX_COMPACT_CORNER_RADIUS = 72f
    const val DEFAULT_NOTCH_UPPER_CORNER_RADIUS = 12f
    const val DEFAULT_NOTCH_LOWER_CORNER_RADIUS = 18f
    const val DEFAULT_TEXT_SIZE_PERCENT = 100f
    const val MIN_TEXT_SIZE_PERCENT = 70f
    const val MAX_TEXT_SIZE_PERCENT = 130f
    private const val NARROW_PLAYBACK_WIDTH_DP = 400

    private const val PREFS_NAME = "larpdot_overlay_prefs"
    private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
    private const val KEY_MANUAL_CUTOUT_ENABLED = "manual_cutout_enabled"
    private const val KEY_CUTOUT_OFFSET_X = "cutout_offset_x"
    private const val KEY_CUTOUT_OFFSET_Y = "cutout_offset_y"
    private const val KEY_CUTOUT_DIAMETER = "cutout_diameter"
    private const val KEY_CUTOUT_PROFILES = "cutout_profiles_json"
    private const val KEY_MUTED_NOTIFICATION_CHANNELS = "muted_notification_channels"
    private const val KEY_AUTOMATION_INTENTS_ENABLED = "automation_intents_enabled"
    private const val KEY_SHOW_SONG_ANNOUNCEMENT = "show_song_announcement"
    private const val KEY_SONG_CHANGE_ALERT_MODE = "song_change_alert_mode"
    private const val KEY_MUSIC_PAUSE_TIMEOUT_SECONDS = "music_pause_timeout_seconds"
    const val DEFAULT_MUSIC_PAUSE_TIMEOUT_SECONDS = 5
    private const val KEY_MUSIC_QUICK_SEEK_SECONDS = "music_quick_seek_seconds"
    const val DEFAULT_MUSIC_QUICK_SEEK_SECONDS = 10
    private const val KEY_MUSIC_SECONDARY_BUBBLE_SWIPE_CONTROL = "music_secondary_bubble_swipe_control"
    private const val KEY_MUSIC_ALWAYS_SHOW_SECONDARY_INFO = "music_always_show_secondary_info"
    private const val KEY_MUSIC_COLLAPSE_RIGHT_WING = "music_collapse_right_wing"
    private const val KEY_TAP_TO_EXPAND = "tap_to_expand"
    private const val KEY_SWIPE_DOWN_SENSITIVITY = "swipe_down_sensitivity"
    private const val KEY_ANIMATION_SPEED = "island_animation_speed"
    private const val KEY_HAPTIC_MODE = "haptic_mode"
    private const val KEY_HAPTICS_ENABLED = "haptics_enabled"
    private const val KEY_EXPANDED_AUTO_COLLAPSE_SECONDS = "expanded_auto_collapse_seconds"
    const val DEFAULT_EXPANDED_AUTO_COLLAPSE_SECONDS = 0
    private const val KEY_HOLD_TO_EXPAND_DURATION_MS = "hold_to_expand_duration_ms"
    const val DEFAULT_HOLD_TO_EXPAND_DURATION_MS = 300
    const val MIN_HOLD_TO_EXPAND_DURATION_MS = 100
    const val MAX_HOLD_TO_EXPAND_DURATION_MS = 1000
    private const val KEY_TINT_ISLAND_OUTLINE = "tint_island_outline"
    private const val KEY_ISLAND_OUTLINE_MODE = "island_outline_mode"
    private const val KEY_SMALLER_BUBBLES_MODE = "smaller_bubbles_mode"
    private const val KEY_ISLAND_SPACING_DP = "island_spacing_dp"
    const val DEFAULT_ISLAND_SPACING_DP = 8f
    private const val KEY_MINIMIZED_ALBUM_ART_STYLE = "minimized_album_art_style"
    private const val KEY_EXPANDED_ALBUM_ART_STYLE = "expanded_album_art_style"
    private const val KEY_SHOW_EXPANDED_ALBUM_ART = "show_expanded_album_art"
    private const val KEY_MUSIC_EXPANDED_BACKGROUND_COLOR = "music_expanded_background_color"
    private const val LEGACY_EXPANDED_PLAYER_LAYOUT_KEY = "expanded_player_layout"
    private const val LEGACY_EXPANDED_PLAYER_WIDTH_KEY = "expanded_player_width"
    private const val KEY_EXPANDED_PLAYER_WIDTH_FRACTION = "expanded_player_width_fraction"
    private const val KEY_EXPANDED_ARTWORK_POSITION = "expanded_artwork_position"
    private const val KEY_EXPANDED_APP_ACTIONS_POSITION = "expanded_app_actions_position"
    private const val KEY_SHOW_PROGRESS_SQUIGGLES = "show_progress_squiggles"
    private const val KEY_PROGRESS_BAR_ACCENT_COLOR = "progress_bar_accent_color"
    private const val KEY_PROGRESS_BAR_COLOR_MODE = "progress_bar_color_mode"
    private const val KEY_PLAY_PAUSE_COLOR_MODE = "play_pause_color_mode"
    private const val KEY_TITLE_COLOR_MODE = "title_color_mode"
    private const val KEY_TRACK_DETAILS_COLOR_MODE = "track_details_color_mode"
    private const val KEY_PROGRESS_TIMESTAMP_PLACEMENT = "progress_timestamp_placement"
    private const val KEY_PLAYBACK_PLAY_PAUSE_BG = "playback_play_pause_bg"
    private const val KEY_PLAYBACK_PLAY_PAUSE_ACCENT = "playback_play_pause_accent"
    private const val KEY_PLAYBACK_SKIP_BG = "playback_skip_bg"
    private const val KEY_PLAYBACK_CORNER_RADIUS = "playback_corner_radius"
    private const val KEY_PLAYBACK_M3_BUTTON_GROUP = "playback_m3_button_group"
    private const val KEY_TRACK_INFO_SHOW_TITLE = "track_info_show_title"
    private const val KEY_TRACK_INFO_SHOW_ARTIST = "track_info_show_artist"
    private const val KEY_TRACK_INFO_SHOW_ALBUM = "track_info_show_album"
    private const val KEY_TRACK_INFO_ALBUM_BESIDE_ARTIST = "track_info_album_beside_artist"
    private const val KEY_TRACK_INFO_TITLE_ACCENT = "track_info_title_accent"
    private const val KEY_SHOW_EXPANDED_TRACK_INFO = "show_expanded_track_info"
    private const val KEY_SHOW_EXPANDED_PROGRESS = "show_expanded_progress"
    private const val KEY_SHOW_EXPANDED_MAIN_CONTROLS = "show_expanded_main_controls"
    private const val KEY_SHOW_EXPANDED_SKIP_PREVIOUS = "show_expanded_skip_previous"
    private const val KEY_SHOW_EXPANDED_PLAY_PAUSE = "show_expanded_play_pause"
    private const val KEY_SHOW_EXPANDED_SKIP_NEXT = "show_expanded_skip_next"
    private const val KEY_SHOW_EXPANDED_APP_ACTIONS = "show_expanded_app_actions"
    private const val KEY_SHOW_EXPANDED_VISUALIZER = "show_expanded_visualizer"
    private const val KEY_SHOW_EXPANDED_BPM = "show_expanded_bpm"
    private const val KEY_SHOW_EXPANDED_PLAYBACK_SPEED = "show_expanded_playback_speed"
    private const val KEY_SHOW_EXPANDED_SESSION_SWITCHER = "show_expanded_session_switcher"
    private const val KEY_SHOW_EXPANDED_UP_NEXT = "show_expanded_up_next"
    private const val KEY_SHOW_SYNCED_LYRICS = "show_synced_lyrics"
    private const val KEY_MINIMIZED_ALBUM_ART_SHAPE = "minimized_album_art_shape"
    private const val KEY_EXPANDED_ALBUM_ART_SHAPE = "expanded_album_art_shape"
    private const val KEY_SHOW_MUSIC_ISLAND = "show_music_island"
    private const val KEY_SHOW_MINIMIZED_PROGRESS_OUTLINE = "show_minimized_progress_outline"
    private const val KEY_SHOW_EXPANDED_PROGRESS_OUTLINE = "show_expanded_progress_outline"
    private const val KEY_MINIMIZED_ALBUM_ART_ROTATION = "minimized_album_art_rotation"
    private const val KEY_EXPANDED_ALBUM_ART_ROTATION = "expanded_album_art_rotation"
    private const val KEY_SHOW_MINIMIZED_DOMINANT_COLOR_GLOW = "show_minimized_dominant_color_glow"
    private const val KEY_SHOW_EXPANDED_DOMINANT_COLOR_GLOW = "show_expanded_dominant_color_glow"
    private const val KEY_EXPANDED_GLOW_LEFT = "expanded_glow_left"
    private const val KEY_EXPANDED_GLOW_RIGHT = "expanded_glow_right"
    private const val KEY_EXPANDED_GLOW_BOTTOM = "expanded_glow_bottom"
    private const val KEY_EXPANDED_GLOW_TOP = "expanded_glow_top"
    private const val KEY_MINIMIZED_BPM_PULSE_ENABLED = "minimized_bpm_pulse_enabled"
    private const val KEY_EXPANDED_BPM_PULSE_ENABLED = "expanded_bpm_pulse_enabled"
    private const val KEY_PULSE_ENTIRE_ISLAND_ENABLED = "pulse_entire_island_enabled"
    private const val KEY_PULSE_AMOUNT = "pulse_amount"
    const val DEFAULT_PULSE_AMOUNT = 1.0f
    private const val KEY_HIDE_IN_FULLSCREEN = "hide_in_fullscreen"
    private const val KEY_HIDE_IN_LANDSCAPE = "hide_in_landscape"
    private const val KEY_HIDE_IN_DND = "hide_in_dnd"
    private const val KEY_HIDE_IN_RELATED_APP = "hide_in_related_app"
    private const val KEY_BREADCRUMBS_ENABLED = "breadcrumbs_enabled"
    private const val KEY_BREADCRUMB_OFFSET_X_DP = "breadcrumb_offset_x_dp"
    private const val KEY_BREADCRUMB_OFFSET_Y_DP = "breadcrumb_offset_y_dp"
    private const val KEY_RIGHT_SWIPE_FULL_SHADE = "right_swipe_full_shade"
    private const val KEY_WAKE_ON_PROXIMITY_BLACKOUT = "wake_on_proximity_blackout"
    private const val KEY_CAMERA_COVER_STYLE = "camera_cover_style"
    private const val KEY_CAMERA_COVER_GRADIENT_END = "camera_cover_gradient_end"
    const val DEFAULT_CAMERA_COVER_GRADIENT_END = 1.0f
    private const val KEY_CAMERA_COVER_SOFTNESS = "camera_cover_softness"
    const val DEFAULT_CAMERA_COVER_SOFTNESS = 0.5f
    private const val KEY_DEBUG_MODE = "debug_mode"
    private const val KEY_HIDE_WHEN_SCREEN_OFF = "hide_when_screen_off"
    private const val KEY_HIDE_ON_LOCK_SCREEN = "hide_on_lock_screen"
    private const val KEY_WAVEFORM_BAND_COUNT = "waveform_band_count"
    const val DEFAULT_WAVEFORM_BAND_COUNT = 5
    private const val KEY_WAVEFORM_BAR_WIDTH = "waveform_bar_width"
    const val DEFAULT_WAVEFORM_BAR_WIDTH = 2.2f
    private const val KEY_WAVEFORM_BAR_SPACING = "waveform_bar_spacing"
    const val DEFAULT_WAVEFORM_BAR_SPACING = 2.0f
    const val KEY_PREVIEW_AUDIO_SOURCE = "preview_audio_source"

    enum class CameraCoverStyle(val label: String, val description: String) {
        NONE("None", "Leave the camera cutout uncovered"),
        SWOOP("Swoop", "A wide, curved fade from the top edge"),
        GRADIENT("Gradient", "Black at the camera, fading smoothly down the island"),
        RADIAL("Radial", "A soft circular gradient centered around the camera"),
        ELLIPTICAL("Elliptical", "A wide horizontal oval fade hugging the top edge"),
        VIGNETTE("Vignette", "Soft shadow around the top edge and upper corners"),
    }

    enum class IslandOutlineMode(val label: String) {
        OFF("Off"),
        ON("On"),
        DYNAMIC("Dynamic"),
    }

    enum class BackdropBlurMode(val label: String) {
        OFF("Off"),
        LITE("Lite"),
        FULL("Full");

        val requiresRoundedCorners: Boolean get() = this != OFF

        companion object {
            fun fromSavedValue(mode: String?, legacyEnabled: Boolean): BackdropBlurMode =
                entries.firstOrNull { it.name == mode } ?: if (legacyEnabled) LITE else OFF
        }
    }

    enum class SmallerBubblesMode(val label: String) {
        OFF("Off"),
        ALWAYS("Always"),
        // Keep the serialized name for existing preferences and exported configurations.
        MORE_THAN_THREE("Dynamic");

        fun shouldShrink(activeActivityCount: Int, crowded: Boolean = false): Boolean = when (this) {
            OFF -> false
            ALWAYS -> true
            MORE_THAN_THREE -> activeActivityCount > 3 || crowded
        }
    }

    enum class HapticMode(val label: String) {
        OFF("Off"),
        ON("On"),
        PLAYFUL("Playful");

        companion object {
            fun fromSavedValue(mode: String?, legacyEnabled: Boolean): HapticMode =
                entries.firstOrNull { it.name == mode } ?: if (legacyEnabled) ON else OFF
        }
    }

    enum class AnimationSpeed(
        val key: String,
        val label: String,
        val description: String,
        val durationMultiplier: Float,
    ) {
        AUTOMATIC("automatic", "Automatic", "Matches animation timing to the hold duration", 1.0f),
        SNAPPY("snappy", "Snappy", "Faster expand, collapse, and pill transitions", 0.72f),
        DEFAULT("default", "Balanced", "Balanced Dynamic Island motion timing", 1.0f),
        SMOOTH("smooth", "Smooth", "Slower, silkier expand and morph transitions", 1.32f);

        fun durationMultiplierFor(holdDurationMs: Int): Float =
            if (this == AUTOMATIC) {
                (holdDurationMs.toFloat() / DEFAULT_HOLD_TO_EXPAND_DURATION_MS).coerceIn(0.5f, 2f)
            } else durationMultiplier

        companion object {
            fun fromKey(key: String?): AnimationSpeed =
                entries.firstOrNull { it.key == key || it.name == key } ?: AUTOMATIC
        }
    }

    enum class AlbumArtStyle(val label: String) {
        BASIC_FADED("Basic Faded"),
        BLENDED("Blended"),
        NESTED("Nested"),
        FULL_BACKGROUND("Full Background"),
    }

    enum class ExpandedBackgroundStyle(val label: String) {
        NONE("None"),
        BASIC_FADED("Basic Faded"),
        BLENDED("Blended"),
        FULL_BACKGROUND("Full Background"),
        BLURRED_FULL_BACKGROUND("Blurred Full"),
        PARTICLES("Particles");

        fun baseColor(solidColor: IslandBackgroundColorSetting): IslandBackgroundColorSetting =
            if (this == NONE) solidColor else IslandBackgroundColorSetting(mode = IslandBackgroundColorMode.BLACK)
    }

    enum class IslandBackgroundColorMode(val key: String, val label: String) {
        DEFAULT("default", "Default"),
        BLACK("black", "Black"),
        DOMINANT("dominant", "App Color"),
        CUSTOM("custom", "Custom"),
        MATERIAL_YOU("material_you", SYSTEM_COLOR_LABEL),
        ;

        companion object {
            fun fromKey(raw: String?): IslandBackgroundColorMode =
                entries.firstOrNull { it.key.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                    ?: DEFAULT
        }
    }

    data class IslandBackgroundColorSetting(
        val mode: IslandBackgroundColorMode = IslandBackgroundColorMode.DEFAULT,
        val rgb: Int = 0x000000,
    ) {
        fun serialize(): String = "${mode.key}:${(rgb and 0xFFFFFF).toString(16).padStart(6, '0')}"

        companion object {
            fun parse(raw: String?): IslandBackgroundColorSetting {
                if (raw.isNullOrBlank()) return IslandBackgroundColorSetting()
                val parts = raw.split(':', limit = 2)
                val mode = IslandBackgroundColorMode.fromKey(parts.firstOrNull())
                val rgb = parts.getOrNull(1)?.toIntOrNull(16)?.and(0xFFFFFF) ?: 0x000000
                return IslandBackgroundColorSetting(mode = mode, rgb = rgb)
            }
        }
    }

    data class MusicExpandedBackground(
        val artworkStyle: ExpandedBackgroundStyle = ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND,
        val solidColor: IslandBackgroundColorSetting = IslandBackgroundColorSetting(),
    ) {
        val baseColor: IslandBackgroundColorSetting
            get() = artworkStyle.baseColor(solidColor)

        companion object {
            fun fromSaved(styleName: String?, color: String?): MusicExpandedBackground = MusicExpandedBackground(
                artworkStyle = ExpandedBackgroundStyle.entries.firstOrNull { it.name == styleName }
                    ?: ExpandedBackgroundStyle.BLURRED_FULL_BACKGROUND,
                solidColor = IslandBackgroundColorSetting.parse(color),
            )
        }
    }

    private class BgColorPref(key: String) : PrefState<IslandBackgroundColorSetting>(
        default = IslandBackgroundColorSetting(),
        read = { IslandBackgroundColorSetting.parse(it.getString(key, null)) },
        write = { editor, value -> editor.putString(key, value.serialize()) },
        normalize = { it.copy(rgb = it.rgb and 0xFFFFFF) },
    )

    enum class AudioOutputStyle(val label: String) { CHIP("Chip"), BUTTON("Button") }
    enum class ExpandedAudioOutputPosition(val label: String) {
        TOP_LEFT("Top left"),
        TOP_RIGHT("Top right"),
        BESIDE_ARTIST("Under track info"),
        BESIDE_APP_ACTIONS("Beside actions"),
    }

    internal fun legacyExpandedPlayerWidthFraction(name: String?): Float? = when (name) {
        "COMPACT" -> 0f
        "FULL" -> 1f
        else -> null
    }
    enum class ExpandedArtworkPosition(val label: String) { ABOVE("Above"), BESIDE("Beside") }
    enum class ExpandedArtworkSize(val label: String) { SMALL("Small"), REGULAR("Regular") }
    enum class ExpandedAppActionsPosition(val label: String) {
        BELOW("Below playback"), BESIDE("Beside playback"), BESIDE_PROGRESS("Beside progress"),
    }
    enum class ExpandedPlayPausePosition(val label: String) {
        AUTO("Auto"), HEADER("Beside track info"), PLAYBACK_ROW("Playback row");

        internal fun resolve(smallestWidthDp: Int): ExpandedPlayPausePosition = when {
            this != AUTO -> this
            smallestWidthDp in 1 until NARROW_PLAYBACK_WIDTH_DP -> PLAYBACK_ROW
            else -> HEADER
        }
    }
    enum class ExpandedSkipPosition(val label: String) {
        AUTO("Auto"), BESIDE_PROGRESS("Beside progress"), PLAYBACK_ROW("Playback row");

        internal fun resolve(smallestWidthDp: Int): ExpandedSkipPosition = when {
            this != AUTO -> this
            smallestWidthDp in 1 until NARROW_PLAYBACK_WIDTH_DP -> PLAYBACK_ROW
            else -> BESIDE_PROGRESS
        }
    }
    enum class ExpandedBpmPosition(val label: String) {
        TOP_LEFT("Top left"),
        TOP_RIGHT("Top right"),
        BESIDE_ARTIST("Under track info"),
        BESIDE_APP_ACTIONS("Beside actions"),
    }
    enum class ExpandedLyricsPosition(val label: String) {
        BELOW_PLAYER("Below player"),
        TOP_LEFT("Top left"),
        TOP_RIGHT("Top right"),
        BESIDE_ARTIST("Under track info"),
        BESIDE_APP_ACTIONS("Beside actions"),
    }
    enum class ExpandedTrackTextSize(val label: String) { REGULAR("Regular"), LARGE("Large") }
    enum class ExpandedVisualizerStyle(val label: String) { SLIM("Slim"), ROUNDED("Rounded") }
    enum class ExpandedVisualizerPosition(val label: String) {
        HEADER("Beside track info"),
        TOP_LEFT("Top left"),
        TOP_RIGHT("Top right"),
        BESIDE_ARTIST("Under track info"),
        BESIDE_PLAYBACK("Beside play button"),
        BESIDE_APP_ACTIONS("Beside actions"),
    }

    internal data class LegacyExpandedPlayerOptions(
        val widthFraction: Float = 1f,
        val artworkPosition: ExpandedArtworkPosition = ExpandedArtworkPosition.BESIDE,
        val actionsPosition: ExpandedAppActionsPosition = ExpandedAppActionsPosition.BESIDE_PROGRESS,
        val artworkSize: ExpandedArtworkSize = ExpandedArtworkSize.SMALL,
        val playPausePosition: ExpandedPlayPausePosition = ExpandedPlayPausePosition.AUTO,
        val skipPosition: ExpandedSkipPosition = ExpandedSkipPosition.AUTO,
        val bpmPosition: ExpandedBpmPosition = ExpandedBpmPosition.TOP_RIGHT,
        val trackTextSize: ExpandedTrackTextSize = ExpandedTrackTextSize.LARGE,
        val visualizerStyle: ExpandedVisualizerStyle = ExpandedVisualizerStyle.ROUNDED,
        val usedSavedPositions: Boolean = false,
    )

    internal fun legacyExpandedPlayerOptions(layout: String?): LegacyExpandedPlayerOptions? {
        val expressive = layout == "MATERIAL_3_EXPRESSIVE"
        return when (layout) {
            "ANDROID_MEDIA_CONTROLS" -> LegacyExpandedPlayerOptions()
            "CUSTOM", "IPHONE", "MATERIAL_3_EXPRESSIVE" -> LegacyExpandedPlayerOptions(
                widthFraction = if (expressive) 0f else 1f,
                artworkPosition = if (expressive) ExpandedArtworkPosition.ABOVE else ExpandedArtworkPosition.BESIDE,
                artworkSize = ExpandedArtworkSize.REGULAR,
                actionsPosition = if (expressive) ExpandedAppActionsPosition.BELOW else ExpandedAppActionsPosition.BESIDE,
                playPausePosition = ExpandedPlayPausePosition.PLAYBACK_ROW,
                skipPosition = ExpandedSkipPosition.PLAYBACK_ROW,
                bpmPosition = ExpandedBpmPosition.BESIDE_ARTIST,
                trackTextSize = ExpandedTrackTextSize.REGULAR,
                visualizerStyle = ExpandedVisualizerStyle.SLIM,
                usedSavedPositions = true,
            )
            else -> null
        }
    }

    enum class ProgressTimestampPlacement(val label: String) {
        HIDDEN("Hidden"),
        BELOW("Below"),
        BESIDE("Beside"),
    }

    enum class FlashlightBeamStyle(val label: String) {
        BLURRED("Blurred"),
        REGULAR("Regular"),
        SLIDER("Slider"),
    }

    enum class FlashlightOrientation(val label: String) {
        HORIZONTAL("Horizontal"),
        VERTICAL("Vertical"),
    }

    enum class MinimizedMusicSideContent(val label: String) {
        ALBUM_ART("Album Art"),
        VISUALIZER("Visualizer"),
        SONG_TITLE("Song Title"),
        TIME_LEFT("Time Left"),
        TIME_ELAPSED("Time Elapsed"),
    }

    enum class MinimizedFlashlightSideContent(val label: String) {
        ICON("Icon"),
        RADIAL_PROGRESS("Radial Progress"),
        PERCENTAGE("Percentage"),
    }

    enum class MusicColorMode(val label: String) {
        GRADIENT("Gradient"), SOLID("Solid"), WHITE("White");

        companion object {
            internal fun fromAccent(enabled: Boolean): MusicColorMode = if (enabled) SOLID else WHITE
            internal fun fromName(name: String?): MusicColorMode? = entries.firstOrNull { it.name == name }
        }
    }

    enum class PreviewAudioSource(val key: String, val title: String, val subtitle: String) {
        AUTO("auto", "Auto", "Tries Deezer first, falls back to iTunes"),
        DEEZER("deezer", "Deezer", "Queries Deezer 30s preview catalog"),
        ITUNES("itunes", "iTunes", "Queries iTunes Search API");

        companion object {
            fun fromKey(key: String?): PreviewAudioSource = entries.firstOrNull { it.key == key } ?: AUTO
        }
    }

    data class ExpandedElementVisibility(
        val trackInfo: Boolean = true,
        val progress: Boolean = true,
        val mainControls: Boolean = true,
        val skipPrevious: Boolean = true,
        val playPause: Boolean = true,
        val skipNext: Boolean = true,
        val appActions: Boolean = true,
        val visualizer: Boolean = true,
        val bpm: Boolean = true,
        val playbackSpeed: Boolean = true,
        val sessionSwitcher: Boolean = true,
        val upNext: Boolean = true,
        val syncedLyrics: Boolean = false,
    )

    data class ExpandedGlowSides(
        val left: Boolean = false,
        val right: Boolean = true,
        val bottom: Boolean = true,
        val top: Boolean = false,
    )

    enum class MinimizedMusicTimestamp { NONE, REMAINING, ELAPSED }

    enum class ButtonColorMode(val label: String) {
        DEFAULT("Default"),
        MATERIAL_YOU(SYSTEM_COLOR_LABEL),
        APP_COLOR("App Color"),
    }

    data class PlaybackControlsStyle(
        val playPauseBackground: Boolean = true,
        val playPauseAccentColor: Boolean = false,
        val skipBackground: Boolean = false,
        val cornerRadiusDp: Float = 20f,
        val material3ButtonGroup: Boolean = false,
        val buttonColorMode: ButtonColorMode = ButtonColorMode.DEFAULT,
    )

    data class TrackInfoStyle(
        val showTitle: Boolean = true,
        val showArtist: Boolean = true,
        val showAlbum: Boolean = false,
        val titleColorMode: MusicColorMode = MusicColorMode.WHITE,
        val detailsColorMode: MusicColorMode = MusicColorMode.WHITE,
        val albumBesideArtist: Boolean = false,
    )

    data class CutoutConfig(
        val isManualEnabled: Boolean = false,
        val offsetX: Float = 0f,
        val offsetY: Float = 0f,
        val customDiameterDp: Float = 0f,
        val compactContentAlignment: CompactContentAlignment = CompactContentAlignment.AUTO,
    )

    enum class NestedAlbumArtShape(val label: String) {
        ROUNDED_SQUARE("Square"),
        CIRCLE("Circle"),
        SLANTED("Slanted"),
        ARCH("Arch"),
        FAN("Fan"),
        ARROW("Arrow"),
        SEMI_CIRCLE("Semi Circle"),
        OVAL("Oval"),
        PILL("Pill"),
        TRIANGLE("Triangle"),
        DIAMOND("Diamond"),
        CLAM_SHELL("Clam Shell"),
        PENTAGON("Pentagon"),
        GEM("Gem"),
        SUNNY("Sunny"),
        VERY_SUNNY("Very Sunny"),
        COOKIE("Cookie 4"),
        COOKIE_6("Cookie 6"),
        COOKIE_7("Cookie 7"),
        COOKIE_9("Cookie 9"),
        COOKIE_12("Cookie 12"),
        GHOSTISH("Ghost"),
        CLOVER("Clover 4"),
        CLOVER_8("Clover 8"),
        BURST("Burst"),
        SOFT_BURST("Soft Burst"),
        BOOM("Boom"),
        SOFT_BOOM("Soft Boom"),
        FLOWER("Flower"),
        PUFFY("Puffy"),
        PUFFY_DIAMOND("Puffy Dia."),
        PIXEL_CIRCLE("Pixel Circle"),
        PIXEL_TRIANGLE("Pixel Tri."),
        BUN("Bun"),
        HEART("Heart");

        companion object {
            fun fromName(name: String?): NestedAlbumArtShape =
                entries.firstOrNull { it.name == name } ?: ROUNDED_SQUARE
        }
    }

    private fun getPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun parseAlbumArtStyle(styleName: String?): AlbumArtStyle =
        AlbumArtStyle.entries.firstOrNull { it.name == styleName } ?: AlbumArtStyle.NESTED

    // ---- Scalar / Enum PrefState instances ----
    private val overlayEnabledPref = BooleanPref(KEY_OVERLAY_ENABLED, true)
    private val setupSeenPref = BooleanPref("setup_seen", false)
    private val tapToExpandPref = BooleanPref(KEY_TAP_TO_EXPAND, false)
    private val hapticModePref = PrefState(
        default = HapticMode.ON,
        read = { prefs -> HapticMode.fromSavedValue(
            prefs.getString(KEY_HAPTIC_MODE, null), prefs.getBoolean(KEY_HAPTICS_ENABLED, true),
        ) },
        write = { editor, mode ->
            editor.putString(KEY_HAPTIC_MODE, mode.name)
            editor.putBoolean(KEY_HAPTICS_ENABLED, mode != HapticMode.OFF)
        },
    )
    private val expandedAutoCollapseSecondsPref = IntPref(
        KEY_EXPANDED_AUTO_COLLAPSE_SECONDS,
        DEFAULT_EXPANDED_AUTO_COLLAPSE_SECONDS,
        0,
        120,
    )
    private val holdToExpandDurationMsPref = IntPref(
        KEY_HOLD_TO_EXPAND_DURATION_MS,
        DEFAULT_HOLD_TO_EXPAND_DURATION_MS,
        MIN_HOLD_TO_EXPAND_DURATION_MS,
        MAX_HOLD_TO_EXPAND_DURATION_MS,
    )
    private val wideIdleSwipePref = BooleanPref("wide_idle_swipe", false)
    private val swipeDownSensitivityPref = EnumPref(
        KEY_SWIPE_DOWN_SENSITIVITY,
        ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity.BALANCED,
        parse = ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity::fromKey,
        serialize = { it.key },
    )
    private val animationSpeedPref = EnumPref(
        KEY_ANIMATION_SPEED,
        AnimationSpeed.AUTOMATIC,
        parse = AnimationSpeed::fromKey,
        serialize = { it.key },
    )
    private val tintIslandOutlinePref = BooleanPref(KEY_TINT_ISLAND_OUTLINE, true)
    private val islandOutlineModePref = enumByNamePref(KEY_ISLAND_OUTLINE_MODE, IslandOutlineMode.DYNAMIC)
    private val islandSpacingDpPref = FloatPref(KEY_ISLAND_SPACING_DP, DEFAULT_ISLAND_SPACING_DP, 0f, 24f)
    private val dodgeStatusBarIconsPref = BooleanPref("dodge_status_bar_icons", true)
    private val hideRightStatusBarIconsPref = BooleanPref("hide_right_status_bar_icons", false)
    private val hideRightStatusBarIconOrderPref = PrefState(
        default = DEFAULT_STATUS_BAR_ICON_ORDER,
        read = { prefs ->
            prefs.getString("hide_right_status_bar_icon_order", null)
                ?.split(",")
                ?.mapNotNull(StatusBarHideableIcon::fromId)
                .orEmpty()
        },
        write = { editor, order ->
            editor.putString("hide_right_status_bar_icon_order", order.joinToString(",") { it.id })
        },
        normalize = ::normalizeStatusBarIconOrder,
    )
    private val hideRightStatusBarIconEnabledIdsPref = PrefState(
        default = DEFAULT_STATUS_BAR_ICON_ENABLED_IDS,
        read = { prefs ->
            val raw = prefs.getString("hide_right_status_bar_icon_enabled_ids", null)
            if (raw == null) DEFAULT_STATUS_BAR_ICON_ENABLED_IDS
            else raw.split(",").filter { it.isNotBlank() }.toSet()
        },
        write = { editor, ids ->
            editor.putString("hide_right_status_bar_icon_enabled_ids", ids.joinToString(","))
        },
        normalize = ::normalizeStatusBarIconEnabledIds,
    )
    private val smallerBubblesModePref = enumByNamePref(KEY_SMALLER_BUBBLES_MODE, SmallerBubblesMode.OFF)
    private val minimizedMusicLeftSidePref = enumByNamePref("minimized_music_left_side", MinimizedMusicSideContent.ALBUM_ART)
    private val minimizedMusicRightSidePref = enumByNamePref("minimized_music_right_side", MinimizedMusicSideContent.VISUALIZER)
    private val _songChangeAlertModeFlow = MutableStateFlow(AutoAlertMode.ANNOUNCE)
    val songChangeAlertModeFlow: StateFlow<AutoAlertMode> = _songChangeAlertModeFlow.asStateFlow()
    private var isSongChangeAlertModeInitialized = false
    private val _showSongAnnouncementFlow = MutableStateFlow(true)
    private val minimizedAlbumArtStylePref = EnumPref(
        KEY_MINIMIZED_ALBUM_ART_STYLE,
        AlbumArtStyle.NESTED,
        parse = ::parseAlbumArtStyle,
    )
    private val showExpandedAlbumArtPref = BooleanPref(KEY_SHOW_EXPANDED_ALBUM_ART, true)
    private val audioOutputStylePref = enumByNamePref("music_audio_output_style", AudioOutputStyle.CHIP)
    private val audioOutputBackgroundPref = BooleanPref("music_audio_output_background", true)
    private val bpmChipBackgroundPref = BooleanPref("music_bpm_chip_background", true)

    private val expandedAudioOutputPositionPref = enumByNamePref("expanded_audio_output_position", ExpandedAudioOutputPosition.BESIDE_ARTIST)
    private val expandedPlayerWidthFractionPref = FloatPref(KEY_EXPANDED_PLAYER_WIDTH_FRACTION, 1f, 0f, 1f)
    private val expandedArtworkPositionPref = enumByNamePref(KEY_EXPANDED_ARTWORK_POSITION, ExpandedArtworkPosition.BESIDE)
    private val expandedAppActionsPositionPref = enumByNamePref(KEY_EXPANDED_APP_ACTIONS_POSITION, ExpandedAppActionsPosition.BESIDE_PROGRESS)
    private val expandedArtworkSizePref = enumByNamePref("expanded_artwork_size", ExpandedArtworkSize.SMALL)
    private val expandedPlayPausePositionPref = enumByNamePref("expanded_play_pause_position", ExpandedPlayPausePosition.AUTO)
    private val expandedSkipPositionPref = enumByNamePref("expanded_skip_position", ExpandedSkipPosition.AUTO)
    private val expandedBpmPositionPref = enumByNamePref("expanded_bpm_position", ExpandedBpmPosition.TOP_RIGHT)
    private val expandedLyricsPositionPref = enumByNamePref("expanded_lyrics_position", ExpandedLyricsPosition.BELOW_PLAYER)
    private val expandedTrackTextSizePref = enumByNamePref("expanded_track_text_size", ExpandedTrackTextSize.LARGE)
    private val expandedVisualizerStylePref = enumByNamePref("expanded_visualizer_style", ExpandedVisualizerStyle.ROUNDED)
    private val expandedVisualizerPositionPref = enumByNamePref("expanded_visualizer_position", ExpandedVisualizerPosition.HEADER)
    private val showProgressSquigglesPref = BooleanPref(KEY_SHOW_PROGRESS_SQUIGGLES, true)
    private val progressBarColorModePref = enumByNamePref(KEY_PROGRESS_BAR_COLOR_MODE, MusicColorMode.SOLID)
    private val playPauseColorModePref = enumByNamePref(KEY_PLAY_PAUSE_COLOR_MODE, MusicColorMode.WHITE)
    private val visualizerColorModePref = enumByNamePref("visualizer_color_mode", MusicColorMode.GRADIENT)
    private val progressTimestampPlacementPref = enumByNamePref(KEY_PROGRESS_TIMESTAMP_PLACEMENT, ProgressTimestampPlacement.HIDDEN)
    private val minimizedAlbumArtShapePref = EnumPref(
        KEY_MINIMIZED_ALBUM_ART_SHAPE,
        NestedAlbumArtShape.ROUNDED_SQUARE,
        parse = NestedAlbumArtShape::fromName,
    )
    private val expandedAlbumArtShapePref = EnumPref(
        KEY_EXPANDED_ALBUM_ART_SHAPE,
        NestedAlbumArtShape.ROUNDED_SQUARE,
        parse = NestedAlbumArtShape::fromName,
    )
    private val showMinimizedProgressOutlinePref = BooleanPref(KEY_SHOW_MINIMIZED_PROGRESS_OUTLINE, true)
    private val showExpandedProgressOutlinePref = BooleanPref(KEY_SHOW_EXPANDED_PROGRESS_OUTLINE, true)
    private val minimizedAlbumArtRotationPref = FloatPref(KEY_MINIMIZED_ALBUM_ART_ROTATION, 0f)
    private val expandedAlbumArtRotationPref = FloatPref(KEY_EXPANDED_ALBUM_ART_ROTATION, 0f)
    private val showMinimizedDominantColorGlowPref = BooleanPref(KEY_SHOW_MINIMIZED_DOMINANT_COLOR_GLOW, true)
    private val showExpandedDominantColorGlowPref = BooleanPref(KEY_SHOW_EXPANDED_DOMINANT_COLOR_GLOW, true)
    private val minimizedBpmPulseEnabledPref = BooleanPref(KEY_MINIMIZED_BPM_PULSE_ENABLED, true)
    private val expandedBpmPulseEnabledPref = BooleanPref(KEY_EXPANDED_BPM_PULSE_ENABLED, true)
    private val pulseEntireIslandEnabledPref = BooleanPref(KEY_PULSE_ENTIRE_ISLAND_ENABLED, false)
    private val pulseAmountPref = FloatPref(KEY_PULSE_AMOUNT, DEFAULT_PULSE_AMOUNT)
    private val cameraCoverStylePref = EnumPref(
        KEY_CAMERA_COVER_STYLE,
        CameraCoverStyle.GRADIENT,
        parse = { saved ->
            if (saved == "CANOPY") CameraCoverStyle.RADIAL
            else CameraCoverStyle.entries.firstOrNull { it.name == saved } ?: CameraCoverStyle.GRADIENT
        },
    )
    private val cameraCoverGradientEndPref = FloatPref(
        KEY_CAMERA_COVER_GRADIENT_END,
        DEFAULT_CAMERA_COVER_GRADIENT_END,
        0.25f,
        1.0f,
    )
    private val cameraCoverSoftnessPref = FloatPref(
        KEY_CAMERA_COVER_SOFTNESS,
        DEFAULT_CAMERA_COVER_SOFTNESS,
        0.0f,
        1.0f,
    )
    private val isDebugModePref = BooleanPref(KEY_DEBUG_MODE, false)
    private val hideWhenScreenOffPref = BooleanPref(KEY_HIDE_WHEN_SCREEN_OFF, true)
    private val expandedIslandListPref = enumByNamePref("expanded_island_list", ExpandedIslandListMode.OFF)
    private val fingerprintOpeningPref = PrefState(
        default = FingerprintOpening(),
        read = { prefs ->
            val defaults = FingerprintOpening()
            FingerprintOpening(
                prefs.getBoolean("list_fingerprint_opening", defaults.enabled),
                prefs.getFloat("list_fingerprint_bottom", defaults.bottomPercent),
            )
        },
        write = { editor, opening ->
            editor.putBoolean("list_fingerprint_opening", opening.enabled)
                .putFloat("list_fingerprint_bottom", opening.bottomPercent)
        },
        normalize = FingerprintOpening::normalized,
    )
    private fun listLayoutPref(key: String): PrefState<ExpandedListLayout> {
        val defaults = ExpandedListLayout()
        return PrefState(
            default = defaults,
            read = { prefs ->
                ExpandedListLayout(
                    prefs.getInt("${key}_count", defaults.maxCards),
                    prefs.getInt("${key}_top", defaults.topPercent),
                    prefs.getInt("${key}_horizontal", defaults.horizontalPercent),
                    prefs.getInt("${key}_width", defaults.widthPercent),
                    prefs.getInt("${key}_height", defaults.heightPercent),
                    prefs.getBoolean("${key}_anchor_bottom", defaults.anchorBottom),
                    prefs.getInt("${key}_bottom", defaults.bottomPercent),
                    prefs.getBoolean("${key}_black_outline", defaults.blackWithOutline),
                )
            },
            write = { editor, layout ->
                editor.putInt("${key}_count", layout.maxCards)
                    .putInt("${key}_top", layout.topPercent)
                    .putInt("${key}_horizontal", layout.horizontalPercent)
                    .putInt("${key}_width", layout.widthPercent)
                    .putInt("${key}_height", layout.heightPercent)
                    .putBoolean("${key}_anchor_bottom", layout.anchorBottom)
                    .putInt("${key}_bottom", layout.bottomPercent)
                    .putBoolean("${key}_black_outline", layout.blackWithOutline)
            },
            normalize = ExpandedListLayout::normalized,
        )
    }
    private val lockLayoutPref = listLayoutPref("lock_list")
    private val ambientLayoutPref = listLayoutPref("ambient_list")
    private fun listLayout(ambient: Boolean) = if (ambient) ambientLayoutPref else lockLayoutPref
    private val hideOnLockScreenPref = BooleanPref(KEY_HIDE_ON_LOCK_SCREEN, false)
    private val hideInFullscreenPref = BooleanPref(KEY_HIDE_IN_FULLSCREEN, false)
    private val hideInLandscapePref = BooleanPref(KEY_HIDE_IN_LANDSCAPE, false)
    private val hideInDndPref = BooleanPref(KEY_HIDE_IN_DND, false)
    private val hideInRelatedAppPref = BooleanPref(KEY_HIDE_IN_RELATED_APP, true)
    private val breadcrumbsEnabledPref = BooleanPref(KEY_BREADCRUMBS_ENABLED, true)
    private val breadcrumbOffsetXDpPref = FloatPref(KEY_BREADCRUMB_OFFSET_X_DP, 0f, -30f, 160f)
    private val breadcrumbOffsetYDpPref = FloatPref(KEY_BREADCRUMB_OFFSET_Y_DP, 0f, -10f, 60f)
    private val rightSwipeFullShadeEnabledPref = BooleanPref(KEY_RIGHT_SWIPE_FULL_SHADE, false)
    private val wakeOnProximityBlackoutPref = BooleanPref(KEY_WAKE_ON_PROXIMITY_BLACKOUT, false)
    private val musicPauseTimeoutSecondsPref = IntPref(
        KEY_MUSIC_PAUSE_TIMEOUT_SECONDS,
        DEFAULT_MUSIC_PAUSE_TIMEOUT_SECONDS,
        0,
        300,
    )
    private val musicQuickSeekSecondsPref = IntPref(
        KEY_MUSIC_QUICK_SEEK_SECONDS,
        DEFAULT_MUSIC_QUICK_SEEK_SECONDS,
        5,
        60,
    )
    private val showMusicIslandPref = BooleanPref(KEY_SHOW_MUSIC_ISLAND, true)
    private val musicSecondaryBubbleSwipeControlPref = BooleanPref(KEY_MUSIC_SECONDARY_BUBBLE_SWIPE_CONTROL, false)
    private val musicAlwaysShowSecondaryInfoPref = BooleanPref(KEY_MUSIC_ALWAYS_SHOW_SECONDARY_INFO, false)
    private val musicCollapseRightWingPref = BooleanPref(KEY_MUSIC_COLLAPSE_RIGHT_WING, false)
    private val waveformBandCountPref = IntPref(KEY_WAVEFORM_BAND_COUNT, DEFAULT_WAVEFORM_BAND_COUNT)
    private val waveformBarWidthPref = FloatPref(KEY_WAVEFORM_BAR_WIDTH, DEFAULT_WAVEFORM_BAR_WIDTH)
    private val waveformBarSpacingPref = FloatPref(KEY_WAVEFORM_BAR_SPACING, DEFAULT_WAVEFORM_BAR_SPACING)
    private val visualizerPreviewFallbackPref = BooleanPref("visualizer_preview_fallback", true)
    private val visualizerBpmFallbackPref = BooleanPref("visualizer_bpm_fallback", true)
    private val previewAudioSourcePref = EnumPref(
        KEY_PREVIEW_AUDIO_SOURCE,
        PreviewAudioSource.AUTO,
        parse = PreviewAudioSource::fromKey,
        serialize = { it.key },
    )
    private val islandBackgroundColorRgbPref = IntPref("island_background_color_rgb", 0x000000, 0x000000, 0xFFFFFF)
    private val islandBackgroundColorMaterialYouPref = BooleanPref("island_background_color_material_you", false)
    private val musicExpandedBackgroundPref = PrefState(
        default = MusicExpandedBackground(),
        read = { prefs ->
            MusicExpandedBackground.fromSaved(
                prefs.getString(KEY_EXPANDED_ALBUM_ART_STYLE, null),
                prefs.getString(KEY_MUSIC_EXPANDED_BACKGROUND_COLOR, null),
            )
        },
        write = { editor, background ->
            editor.putString(KEY_EXPANDED_ALBUM_ART_STYLE, background.artworkStyle.name)
            editor.putString(KEY_MUSIC_EXPANDED_BACKGROUND_COLOR, background.solidColor.serialize())
        },
        normalize = { it.copy(solidColor = it.solidColor.copy(rgb = it.solidColor.rgb and 0xFFFFFF)) },
    )
    private val activityExpandedBackgroundColorPref = BgColorPref("activity_expanded_background_color")
    private val flashlightExpandedBackgroundColorPref = BgColorPref("flashlight_expanded_background_color")
    private val expandedBackgroundOpacityPref = FloatPref("expanded_background_opacity", 1f, 0f, 1f)
    private val backdropBlurModePref = PrefState(
        default = BackdropBlurMode.OFF,
        read = { prefs -> BackdropBlurMode.fromSavedValue(
            prefs.getString("backdrop_blur_mode", null), prefs.getBoolean("backdrop_blur_enabled", false),
        ) },
        write = { editor, mode ->
            editor.putString("backdrop_blur_mode", mode.name)
            editor.putBoolean("backdrop_blur_enabled", mode != BackdropBlurMode.OFF)
        },
    )
    private val backdropBlurRadiusPref = FloatPref("backdrop_blur_radius", 40f, 5f, 120f)
    private val minimizedMaxWidthPercentPref = FloatPref("minimized_max_width_percent", 50f, 40f, 100f)
    private val textSizePercentPref = FloatPref(
        "text_size_percent",
        DEFAULT_TEXT_SIZE_PERCENT,
        MIN_TEXT_SIZE_PERCENT,
        MAX_TEXT_SIZE_PERCENT,
    )
    private val islandCutoutModePref = enumByNamePref("island_cutout_mode", IslandCutoutMode.AUTO)
    private val attachSecondaryBubblesPref = BooleanPref("attach_secondary_bubbles", false)
    private val compactCornerRadiusPref = FloatPref("compact_corner_radius", 18f, 0f, MAX_COMPACT_CORNER_RADIUS)
    private val notchUpperCornerRadiusPref = FloatPref(
        "notch_upper_corner_radius", DEFAULT_NOTCH_UPPER_CORNER_RADIUS, 0f, MAX_COMPACT_CORNER_RADIUS,
    )
    private val notchLowerCornerRadiusPref = FloatPref(
        "notch_lower_corner_radius", DEFAULT_NOTCH_LOWER_CORNER_RADIUS, 0f, MAX_COMPACT_CORNER_RADIUS,
    )
    private val islandCornerRadiusPref = FloatPref("island_corner_radius", AUTO_ISLAND_CORNER_RADIUS, AUTO_ISLAND_CORNER_RADIUS, 100f)
    private val islandSquircleEnabledPref = BooleanPref("island_squircle_enabled", true)
    private val automationIntentsEnabledPref = BooleanPref(KEY_AUTOMATION_INTENTS_ENABLED, false)

    // ---- Public StateFlows ----
    val isEnabledFlow: StateFlow<Boolean> = overlayEnabledPref.flow
    val tapToExpandFlow: StateFlow<Boolean> = tapToExpandPref.flow
    val hapticModeFlow: StateFlow<HapticMode> = hapticModePref.flow
    val hapticsEnabled get() = hapticModeFlow.value != HapticMode.OFF
    val expandedAutoCollapseSecondsFlow: StateFlow<Int> = expandedAutoCollapseSecondsPref.flow
    val holdToExpandDurationMsFlow: StateFlow<Int> = holdToExpandDurationMsPref.flow
    val wideIdleSwipeFlow: StateFlow<Boolean> = wideIdleSwipePref.flow
    val swipeDownSensitivityFlow: StateFlow<ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity> =
        swipeDownSensitivityPref.flow
    val animationSpeedFlow: StateFlow<AnimationSpeed> = animationSpeedPref.flow
    val animationDurationMultiplier: Float
        get() = animationSpeedFlow.value.durationMultiplierFor(holdToExpandDurationMsFlow.value)
    val tintIslandOutlineFlow: StateFlow<Boolean> = tintIslandOutlinePref.flow
    val islandOutlineModeFlow: StateFlow<IslandOutlineMode> = islandOutlineModePref.flow
    val dodgeStatusBarIconsFlow: StateFlow<Boolean> = dodgeStatusBarIconsPref.flow
    val hideRightStatusBarIconsFlow: StateFlow<Boolean> = hideRightStatusBarIconsPref.flow
    val hideRightStatusBarIconOrderFlow: StateFlow<List<StatusBarHideableIcon>> = hideRightStatusBarIconOrderPref.flow
    val hideRightStatusBarIconEnabledIdsFlow: StateFlow<Set<String>> = hideRightStatusBarIconEnabledIdsPref.flow
    val smallerBubblesModeFlow: StateFlow<SmallerBubblesMode> = smallerBubblesModePref.flow
    val islandSpacingDpFlow: StateFlow<Float> = islandSpacingDpPref.flow
    val minimizedMusicLeftSideFlow: StateFlow<MinimizedMusicSideContent> = minimizedMusicLeftSidePref.flow
    val minimizedMusicRightSideFlow: StateFlow<MinimizedMusicSideContent> = minimizedMusicRightSidePref.flow
    val showSongAnnouncementFlow: StateFlow<Boolean> = _showSongAnnouncementFlow.asStateFlow()
    val minimizedAlbumArtStyleFlow: StateFlow<AlbumArtStyle> = minimizedAlbumArtStylePref.flow
    val showExpandedAlbumArtFlow: StateFlow<Boolean> = showExpandedAlbumArtPref.flow
    val audioOutputStyleFlow: StateFlow<AudioOutputStyle> = audioOutputStylePref.flow
    val audioOutputBackgroundFlow: StateFlow<Boolean> = audioOutputBackgroundPref.flow
    val bpmChipBackgroundFlow: StateFlow<Boolean> = bpmChipBackgroundPref.flow
    val expandedAudioOutputPositionFlow: StateFlow<ExpandedAudioOutputPosition> = expandedAudioOutputPositionPref.flow
    val expandedPlayerWidthFractionFlow: StateFlow<Float> = expandedPlayerWidthFractionPref.flow
    val expandedArtworkPositionFlow: StateFlow<ExpandedArtworkPosition> = expandedArtworkPositionPref.flow
    val expandedAppActionsPositionFlow: StateFlow<ExpandedAppActionsPosition> = expandedAppActionsPositionPref.flow
    val expandedArtworkSizeFlow: StateFlow<ExpandedArtworkSize> = expandedArtworkSizePref.flow
    val expandedPlayPausePositionFlow: StateFlow<ExpandedPlayPausePosition> = expandedPlayPausePositionPref.flow
    val expandedSkipPositionFlow: StateFlow<ExpandedSkipPosition> = expandedSkipPositionPref.flow
    val expandedBpmPositionFlow: StateFlow<ExpandedBpmPosition> = expandedBpmPositionPref.flow
    val expandedLyricsPositionFlow: StateFlow<ExpandedLyricsPosition> = expandedLyricsPositionPref.flow
    val expandedTrackTextSizeFlow: StateFlow<ExpandedTrackTextSize> = expandedTrackTextSizePref.flow
    val expandedVisualizerStyleFlow: StateFlow<ExpandedVisualizerStyle> = expandedVisualizerStylePref.flow
    val expandedVisualizerPositionFlow: StateFlow<ExpandedVisualizerPosition> = expandedVisualizerPositionPref.flow
    val showProgressSquigglesFlow: StateFlow<Boolean> = showProgressSquigglesPref.flow
    val progressBarColorModeFlow: StateFlow<MusicColorMode> = progressBarColorModePref.flow
    val playPauseColorModeFlow: StateFlow<MusicColorMode> = playPauseColorModePref.flow
    val visualizerColorModeFlow: StateFlow<MusicColorMode> = visualizerColorModePref.flow
    val progressTimestampPlacementFlow: StateFlow<ProgressTimestampPlacement> = progressTimestampPlacementPref.flow
    val minimizedAlbumArtShapeFlow: StateFlow<NestedAlbumArtShape> = minimizedAlbumArtShapePref.flow
    val expandedAlbumArtShapeFlow: StateFlow<NestedAlbumArtShape> = expandedAlbumArtShapePref.flow
    val showMinimizedProgressOutlineFlow: StateFlow<Boolean> = showMinimizedProgressOutlinePref.flow
    val showExpandedProgressOutlineFlow: StateFlow<Boolean> = showExpandedProgressOutlinePref.flow
    val minimizedAlbumArtRotationFlow: StateFlow<Float> = minimizedAlbumArtRotationPref.flow
    val expandedAlbumArtRotationFlow: StateFlow<Float> = expandedAlbumArtRotationPref.flow
    val showMinimizedDominantColorGlowFlow: StateFlow<Boolean> = showMinimizedDominantColorGlowPref.flow
    val showExpandedDominantColorGlowFlow: StateFlow<Boolean> = showExpandedDominantColorGlowPref.flow
    val minimizedBpmPulseEnabledFlow: StateFlow<Boolean> = minimizedBpmPulseEnabledPref.flow
    val expandedBpmPulseEnabledFlow: StateFlow<Boolean> = expandedBpmPulseEnabledPref.flow
    val pulseEntireIslandEnabledFlow: StateFlow<Boolean> = pulseEntireIslandEnabledPref.flow
    val pulseAmountFlow: StateFlow<Float> = pulseAmountPref.flow
    val cameraCoverStyleFlow: StateFlow<CameraCoverStyle> = cameraCoverStylePref.flow
    val cameraCoverGradientEndFlow: StateFlow<Float> = cameraCoverGradientEndPref.flow
    val cameraCoverSoftnessFlow: StateFlow<Float> = cameraCoverSoftnessPref.flow
    val isDebugModeFlow: StateFlow<Boolean> = isDebugModePref.flow
    val hideWhenScreenOffFlow: StateFlow<Boolean> = hideWhenScreenOffPref.flow
    internal val fingerprintOpeningFlow = fingerprintOpeningPref.flow
    val expandedIslandListFlow = expandedIslandListPref.flow
    internal fun expandedListLayoutFlow(ambient: Boolean) = listLayout(ambient).flow
    val hideOnLockScreenFlow: StateFlow<Boolean> = hideOnLockScreenPref.flow
    val hideInFullscreenFlow: StateFlow<Boolean> = hideInFullscreenPref.flow
    val hideInLandscapeFlow: StateFlow<Boolean> = hideInLandscapePref.flow
    val hideInDndFlow: StateFlow<Boolean> = hideInDndPref.flow
    val hideInRelatedAppFlow: StateFlow<Boolean> = hideInRelatedAppPref.flow
    val breadcrumbsEnabledFlow: StateFlow<Boolean> = breadcrumbsEnabledPref.flow
    val breadcrumbOffsetXDpFlow: StateFlow<Float> = breadcrumbOffsetXDpPref.flow
    val breadcrumbOffsetYDpFlow: StateFlow<Float> = breadcrumbOffsetYDpPref.flow
    val rightSwipeFullShadeEnabledFlow: StateFlow<Boolean> = rightSwipeFullShadeEnabledPref.flow
    val wakeOnProximityBlackoutFlow: StateFlow<Boolean> = wakeOnProximityBlackoutPref.flow
    val musicPauseTimeoutSecondsFlow: StateFlow<Int> = musicPauseTimeoutSecondsPref.flow
    val musicQuickSeekSecondsFlow: StateFlow<Int> = musicQuickSeekSecondsPref.flow
    val showMusicIslandFlow: StateFlow<Boolean> = showMusicIslandPref.flow
    val musicSecondaryBubbleSwipeControlFlow: StateFlow<Boolean> = musicSecondaryBubbleSwipeControlPref.flow
    val musicAlwaysShowSecondaryInfoFlow: StateFlow<Boolean> = musicAlwaysShowSecondaryInfoPref.flow
    val musicCollapseRightWingFlow: StateFlow<Boolean> = musicCollapseRightWingPref.flow
    val waveformBandCountFlow: StateFlow<Int> = waveformBandCountPref.flow
    val waveformBarWidthFlow: StateFlow<Float> = waveformBarWidthPref.flow
    val waveformBarSpacingFlow: StateFlow<Float> = waveformBarSpacingPref.flow
    val visualizerPreviewFallbackFlow = visualizerPreviewFallbackPref.flow
    val visualizerBpmFallbackFlow = visualizerBpmFallbackPref.flow
    val previewAudioSourceFlow: StateFlow<PreviewAudioSource> = previewAudioSourcePref.flow
    val islandBackgroundColorRgb: StateFlow<Int> = islandBackgroundColorRgbPref.flow
    val islandBackgroundColorMaterialYou: StateFlow<Boolean> = islandBackgroundColorMaterialYouPref.flow
    val musicExpandedBackgroundFlow: StateFlow<MusicExpandedBackground> = musicExpandedBackgroundPref.flow
    val activityExpandedBackgroundColorFlow: StateFlow<IslandBackgroundColorSetting> = activityExpandedBackgroundColorPref.flow
    val flashlightExpandedBackgroundColorFlow: StateFlow<IslandBackgroundColorSetting> = flashlightExpandedBackgroundColorPref.flow
    val expandedBackgroundOpacity: StateFlow<Float> = expandedBackgroundOpacityPref.flow
    val backdropBlurMode: StateFlow<BackdropBlurMode> = backdropBlurModePref.flow
    val backdropBlurRadius: StateFlow<Float> = backdropBlurRadiusPref.flow
    val minimizedMaxWidthPercent: StateFlow<Float> = minimizedMaxWidthPercentPref.flow
    val textSizePercentFlow: StateFlow<Float> = textSizePercentPref.flow
    val islandCutoutModeFlow: StateFlow<IslandCutoutMode> = islandCutoutModePref.flow
    val attachSecondaryBubblesFlow: StateFlow<Boolean> = attachSecondaryBubblesPref.flow
    val compactCornerRadiusFlow: StateFlow<Float> = compactCornerRadiusPref.flow
    val notchUpperCornerRadiusFlow: StateFlow<Float> = notchUpperCornerRadiusPref.flow
    val notchLowerCornerRadiusFlow: StateFlow<Float> = notchLowerCornerRadiusPref.flow
    val islandCornerRadius: StateFlow<Float> = islandCornerRadiusPref.flow
    val islandSquircleEnabled: StateFlow<Boolean> = islandSquircleEnabledPref.flow

    // ---- Compound / Delegated StateFlows ----
    private val _playbackControlsStyleFlow = MutableStateFlow(PlaybackControlsStyle())
    val playbackControlsStyleFlow: StateFlow<PlaybackControlsStyle> = _playbackControlsStyleFlow.asStateFlow()
    private var isPlaybackControlsStyleInitialized = false

    private val _trackInfoStyleFlow = MutableStateFlow(TrackInfoStyle())
    val trackInfoStyleFlow: StateFlow<TrackInfoStyle> = _trackInfoStyleFlow.asStateFlow()
    private var isTrackInfoStyleInitialized = false

    private val _expandedElementVisibilityFlow = MutableStateFlow(ExpandedElementVisibility())
    val expandedElementVisibilityFlow: StateFlow<ExpandedElementVisibility> = _expandedElementVisibilityFlow.asStateFlow()
    private var isExpandedElementVisibilityInitialized = false

    private val _expandedGlowSidesFlow = MutableStateFlow(ExpandedGlowSides())
    val expandedGlowSidesFlow: StateFlow<ExpandedGlowSides> = _expandedGlowSidesFlow.asStateFlow()
    private var isExpandedGlowSidesInitialized = false

    private val _cutoutConfigFlow = MutableStateFlow(CutoutConfig())
    val cutoutConfigFlow: StateFlow<CutoutConfig> = _cutoutConfigFlow.asStateFlow()
    private val _cutoutProfilesFlow = MutableStateFlow<Map<String, CutoutConfig>>(emptyMap())
    val cutoutProfilesFlow: StateFlow<Map<String, CutoutConfig>> = _cutoutProfilesFlow.asStateFlow()
    private val _activeCutoutProfileKeyFlow = MutableStateFlow("")
    val activeCutoutProfileKeyFlow: StateFlow<String> = _activeCutoutProfileKeyFlow.asStateFlow()
    private var isCutoutInitialized = false

    private val _mutedNotificationChannelsFlow = MutableStateFlow<Set<String>>(emptySet())
    val mutedNotificationChannelsFlow: StateFlow<Set<String>> = _mutedNotificationChannelsFlow.asStateFlow()
    private var isMutedChannelsInitialized = false

    val automationIntentsEnabledFlow: StateFlow<Boolean> = automationIntentsEnabledPref.flow

    val showFlashlightIslandFlow: StateFlow<Boolean> get() = FlashlightPrefsStore.showFlashlightIslandFlow
    val minimizedFlashlightLeftSideFlow: StateFlow<MinimizedFlashlightSideContent> get() = FlashlightPrefsStore.minimizedLeftSideFlow
    val minimizedFlashlightRightSideFlow: StateFlow<MinimizedFlashlightSideContent> get() = FlashlightPrefsStore.minimizedRightSideFlow
    val showExpandedFlashlightOutlineFlow: StateFlow<Boolean> get() = FlashlightPrefsStore.showExpandedFlashlightOutlineFlow
    val showFlashlightStepDotsFlow: StateFlow<Boolean> get() = FlashlightPrefsStore.showFlashlightStepDotsFlow
    val flashlightAlwaysShowSecondaryInfoFlow: StateFlow<Boolean> get() = FlashlightPrefsStore.alwaysShowSecondaryInfoFlow
    val flashlightCollapseRightWingFlow: StateFlow<Boolean> get() = FlashlightPrefsStore.collapseRightWingFlow
    val flashlightBoostFlow: StateFlow<Boolean> get() = FlashlightPrefsStore.flashlightBoostFlow
    val flashlightBeamStyleFlow: StateFlow<FlashlightBeamStyle> get() = FlashlightPrefsStore.flashlightBeamStyleFlow
    val flashlightOrientationFlow: StateFlow<FlashlightOrientation> get() = FlashlightPrefsStore.flashlightOrientationFlow

    val appBlacklistEnabledFlow: StateFlow<Boolean> get() = ActivityAndBlacklistPrefsStore.appBlacklistEnabledFlow
    val blacklistedPackagesFlow: StateFlow<Set<String>> get() = ActivityAndBlacklistPrefsStore.blacklistedPackagesFlow
    val notificationActivitySettingsFlow: StateFlow<NotificationActivitySettings>
        get() = ActivityAndBlacklistPrefsStore.notificationActivitySettingsFlow
    val islandPriorityOrderFlow get() = ActivityAndBlacklistPrefsStore.islandPriority.flow
    internal val expandedListPriorityOrderFlow get() = ActivityAndBlacklistPrefsStore.expandedListPriority.flow

    // ---- Batch loaders ----
    fun initializeAll(context: Context) {
        val prefs = getPrefs(context)
        if (prefs.contains(KEY_OVERLAY_ENABLED)) {
            overlayEnabledPref.get(prefs)
        } else {
            // Older installs that completed setup without toggling LarpDot used the off default.
            overlayEnabledPref.set(prefs, !setupSeenPref.get(prefs))
        }
        isDebugModeEnabled(context)
        getCutoutConfig(context)
        loadIslandAppearance(context)
        initializeMusicSettings(context)
        initializeExpandedPlayerOptions(context)
        initializeMusicColors(context)
        isShowFlashlightIslandEnabled(context)
        isShowExpandedFlashlightOutlineEnabled(context)
        isFlashlightBoostEnabled(context)
        isHideWhenScreenOffEnabled(context)
        getExpandedIslandList(context)
        getFingerprintOpening(context)
        getExpandedListLayout(context, ambient = false)
        getExpandedListLayout(context, ambient = true)
        isHideOnLockScreenEnabled(context)
        isHideInFullscreenEnabled(context)
        isHideInLandscapeEnabled(context)
        isHideInDndEnabled(context)
        isHideInRelatedAppEnabled(context)
        isBreadcrumbsEnabled(context)
        getBreadcrumbOffsetXDp(context)
        getBreadcrumbOffsetYDp(context)
        isRightSwipeFullShadeEnabled(context)
        isWakeOnProximityBlackoutEnabled(context)
        getSongChangeAlertMode(context)
        isAppBlacklistEnabled(context)
        getBlacklistedPackages(context)
        getMutedNotificationChannels(context)
        getNotificationActivitySettings(context)
        ActivityAndBlacklistPrefsStore.initializePriority(prefs)
        isAutomationIntentsEnabled(context)
    }

    fun loadIslandAppearance(context: Context) {
        val prefs = getPrefs(context)
        minimizedMaxWidthPercentPref.reload(prefs)
        textSizePercentPref.reload(prefs)
        islandCutoutModePref.reload(prefs)
        attachSecondaryBubblesPref.reload(prefs)
        compactCornerRadiusPref.reload(prefs)
        notchUpperCornerRadiusPref.reload(prefs)
        notchLowerCornerRadiusPref.reload(prefs)
        islandCornerRadiusPref.reload(prefs)
        islandSquircleEnabledPref.reload(prefs)
        tintIslandOutlinePref.reload(prefs)
        islandOutlineModePref.reload(prefs)
        islandBackgroundColorRgbPref.reload(prefs)
        islandBackgroundColorMaterialYouPref.reload(prefs)
        musicExpandedBackgroundPref.reload(prefs)
        activityExpandedBackgroundColorPref.reload(prefs)
        flashlightExpandedBackgroundColorPref.reload(prefs)
        expandedBackgroundOpacityPref.reload(prefs)
        backdropBlurModePref.reload(prefs)
        backdropBlurRadiusPref.reload(prefs)
        isTapToExpandEnabled(context)
        hapticModePref.reload(prefs)
        getExpandedAutoCollapseSeconds(context)
        getHoldToExpandDurationMs(context)
        getSwipeDownSensitivity(context)
        isWideIdleSwipeEnabled(context)
        getAnimationSpeed(context)
        dodgeStatusBarIconsPref.reload(prefs)
        hideRightStatusBarIconsPref.reload(prefs)
        hideRightStatusBarIconOrderPref.reload(prefs)
        hideRightStatusBarIconEnabledIdsPref.reload(prefs)
        getSmallerBubblesMode(context)
        islandSpacingDpPref.reload(prefs)
    }

    fun initializeMusicSettings(context: Context) {
        val prefs = getPrefs(context)
        loadIslandAppearance(context)
        isShowMusicIslandEnabled(context)
        isShowMinimizedProgressOutlineEnabled(context)
        isShowExpandedProgressOutlineEnabled(context)
        getMinimizedMusicLeftSide(context)
        getMinimizedMusicRightSide(context)
        getMinimizedFlashlightLeftSide(context)
        getMinimizedFlashlightRightSide(context)
        isShowSongAnnouncementEnabled(context)
        getMusicPauseTimeoutSeconds(context)
        getMusicQuickSeekSeconds(context)
        isMusicSecondaryBubbleSwipeControlEnabled(context)
        isMusicAlwaysShowSecondaryInfoEnabled(context)
        isMusicCollapseRightWingEnabled(context)
        isFlashlightAlwaysShowSecondaryInfoEnabled(context)
        isFlashlightCollapseRightWingEnabled(context)
        getFlashlightBeamStyle(context)
        getFlashlightOrientation(context)
        isShowFlashlightStepDotsEnabled(context)
        getPulseAmount(context)
        getMinimizedAlbumArtStyle(context)
        isShowExpandedAlbumArtEnabled(context)
        getAudioOutputStyle(context)
        isAudioOutputBackgroundEnabled(context)
        isBpmChipBackgroundEnabled(context)
        isShowProgressSquigglesEnabled(context)
        getProgressTimestampPlacement(context)
        getPlaybackControlsStyle(context)
        getTrackInfoStyle(context)
        getExpandedElementVisibility(context)
        getMinimizedAlbumArtShape(context)
        getExpandedAlbumArtShape(context)
        getMinimizedAlbumArtRotation(context)
        getExpandedAlbumArtRotation(context)
        isShowMinimizedDominantColorGlowEnabled(context)
        isShowExpandedDominantColorGlowEnabled(context)
        getExpandedGlowSides(context)
        isMinimizedBpmPulseEnabled(context)
        isExpandedBpmPulseEnabled(context)
        isPulseEntireIslandEnabled(context)
        getCameraCoverStyle(context)
        getCameraCoverGradientEnd(context)
        getCameraCoverSoftness(context)
        getWaveformBandCount(context)
        getWaveformBarWidth(context)
        getWaveformBarSpacing(context)
        isVisualizerPreviewFallbackEnabled(context)
        isVisualizerBpmFallbackEnabled(context)
        getPreviewAudioSource(context)
    }

    // ---- Simple Preference Accessors ----
    fun isOverlayEnabled(context: Context): Boolean = overlayEnabledPref.get(getPrefs(context))
    fun setOverlayEnabled(context: Context, enabled: Boolean) = overlayEnabledPref.set(getPrefs(context), enabled)
    fun hasSeenSetup(context: Context): Boolean = setupSeenPref.get(getPrefs(context))
    fun markSetupSeen(context: Context) = setupSeenPref.set(getPrefs(context), true)

    fun isTapToExpandEnabled(context: Context): Boolean = tapToExpandPref.get(getPrefs(context))
    fun setTapToExpandEnabled(context: Context, enabled: Boolean) = tapToExpandPref.set(getPrefs(context), enabled)

    fun getHapticMode(context: Context): HapticMode = hapticModePref.get(getPrefs(context))
    fun setHapticMode(context: Context, mode: HapticMode) = hapticModePref.set(getPrefs(context), mode)

    fun getExpandedAutoCollapseSeconds(context: Context): Int = expandedAutoCollapseSecondsPref.get(getPrefs(context))
    fun setExpandedAutoCollapseSeconds(context: Context, seconds: Int) = expandedAutoCollapseSecondsPref.set(getPrefs(context), seconds)

    fun getHoldToExpandDurationMs(context: Context): Int = holdToExpandDurationMsPref.get(getPrefs(context))
    fun setHoldToExpandDurationMs(context: Context, durationMs: Int) = holdToExpandDurationMsPref.set(getPrefs(context), durationMs)

    fun isWideIdleSwipeEnabled(context: Context): Boolean = wideIdleSwipePref.get(getPrefs(context))
    fun setWideIdleSwipeEnabled(context: Context, enabled: Boolean) = wideIdleSwipePref.set(getPrefs(context), enabled)

    fun getSwipeDownSensitivity(context: Context): ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity =
        swipeDownSensitivityPref.get(getPrefs(context))
    fun setSwipeDownSensitivity(context: Context, sensitivity: ca.saboor.larpdot.ui.overlay.SwipeDownSensitivity) =
        swipeDownSensitivityPref.set(getPrefs(context), sensitivity)

    fun getAnimationSpeed(context: Context): AnimationSpeed = animationSpeedPref.get(getPrefs(context))
    fun setAnimationSpeed(context: Context, speed: AnimationSpeed) = animationSpeedPref.set(getPrefs(context), speed)

    fun isTintIslandOutlineEnabled(context: Context): Boolean = tintIslandOutlinePref.get(getPrefs(context))
    fun setTintIslandOutlineEnabled(context: Context, enabled: Boolean) = tintIslandOutlinePref.set(getPrefs(context), enabled)

    fun getIslandOutlineMode(context: Context): IslandOutlineMode = islandOutlineModePref.get(getPrefs(context))
    fun setIslandOutlineMode(context: Context, mode: IslandOutlineMode) = islandOutlineModePref.set(getPrefs(context), mode)

    fun setDodgeStatusBarIcons(context: Context, enabled: Boolean) = dodgeStatusBarIconsPref.set(getPrefs(context), enabled)

    fun setHideRightStatusBarIcons(context: Context, enabled: Boolean) =
        hideRightStatusBarIconsPref.set(getPrefs(context), enabled)

    fun setHideRightStatusBarIconOrder(context: Context, order: List<StatusBarHideableIcon>) =
        hideRightStatusBarIconOrderPref.set(getPrefs(context), order)

    fun setHideRightStatusBarIconEnabledIds(context: Context, ids: Set<String>) =
        hideRightStatusBarIconEnabledIdsPref.set(getPrefs(context), ids)

    fun getSmallerBubblesMode(context: Context): SmallerBubblesMode = smallerBubblesModePref.get(getPrefs(context))
    fun setSmallerBubblesMode(context: Context, mode: SmallerBubblesMode) = smallerBubblesModePref.set(getPrefs(context), mode)

    fun getIslandSpacingDp(context: Context): Float = islandSpacingDpPref.get(getPrefs(context))
    fun setIslandSpacingDp(context: Context, spacingDp: Float) = islandSpacingDpPref.set(getPrefs(context), spacingDp)

    fun getMinimizedMusicLeftSide(context: Context): MinimizedMusicSideContent =
        minimizedMusicLeftSidePref.get(getPrefs(context))

    fun setMinimizedMusicLeftSide(context: Context, value: MinimizedMusicSideContent) =
        minimizedMusicLeftSidePref.set(getPrefs(context), value)

    fun getMinimizedMusicRightSide(context: Context): MinimizedMusicSideContent =
        minimizedMusicRightSidePref.get(getPrefs(context))

    fun setMinimizedMusicRightSide(context: Context, value: MinimizedMusicSideContent) =
        minimizedMusicRightSidePref.set(getPrefs(context), value)

    fun getSongChangeAlertMode(context: Context): AutoAlertMode {
        if (!isSongChangeAlertModeInitialized) {
            val prefs = getPrefs(context)
            val stored = prefs.getString(KEY_SONG_CHANGE_ALERT_MODE, null)
            val mode = if (stored != null) {
                AutoAlertMode.fromLegacySongPref(stored, AutoAlertMode.ANNOUNCE)
            } else if (prefs.contains(KEY_SHOW_SONG_ANNOUNCEMENT)) {
                val legacy = runCatching { prefs.getBoolean(KEY_SHOW_SONG_ANNOUNCEMENT, true) }.getOrDefault(true)
                if (legacy) AutoAlertMode.ANNOUNCE else AutoAlertMode.OFF
            } else {
                AutoAlertMode.ANNOUNCE
            }
            _songChangeAlertModeFlow.value = mode
            _showSongAnnouncementFlow.value = mode == AutoAlertMode.ANNOUNCE
            isSongChangeAlertModeInitialized = true
        }
        return _songChangeAlertModeFlow.value
    }

    fun setSongChangeAlertMode(context: Context, mode: AutoAlertMode) {
        PrefsBatcher.write(getPrefs(context)) {
            putString(KEY_SONG_CHANGE_ALERT_MODE, mode.name)
            putBoolean(KEY_SHOW_SONG_ANNOUNCEMENT, mode == AutoAlertMode.ANNOUNCE)
        }
        _songChangeAlertModeFlow.value = mode
        _showSongAnnouncementFlow.value = mode == AutoAlertMode.ANNOUNCE
        isSongChangeAlertModeInitialized = true
    }

    fun isShowSongAnnouncementEnabled(context: Context): Boolean =
        getSongChangeAlertMode(context) == AutoAlertMode.ANNOUNCE

    fun setShowSongAnnouncementEnabled(context: Context, enabled: Boolean) =
        setSongChangeAlertMode(context, if (enabled) AutoAlertMode.ANNOUNCE else AutoAlertMode.OFF)

    fun getMinimizedAlbumArtStyle(context: Context): AlbumArtStyle = minimizedAlbumArtStylePref.get(getPrefs(context))
    fun setMinimizedAlbumArtStyle(context: Context, style: AlbumArtStyle) = minimizedAlbumArtStylePref.set(getPrefs(context), style)

    fun isShowExpandedAlbumArtEnabled(context: Context): Boolean = showExpandedAlbumArtPref.get(getPrefs(context))
    fun setShowExpandedAlbumArtEnabled(context: Context, enabled: Boolean) = showExpandedAlbumArtPref.set(getPrefs(context), enabled)

    fun getAudioOutputStyle(context: Context): AudioOutputStyle = audioOutputStylePref.get(getPrefs(context))
    fun setAudioOutputStyle(context: Context, style: AudioOutputStyle) = audioOutputStylePref.set(getPrefs(context), style)
    fun isAudioOutputBackgroundEnabled(context: Context): Boolean = audioOutputBackgroundPref.get(getPrefs(context))
    fun setAudioOutputBackgroundEnabled(context: Context, enabled: Boolean) = audioOutputBackgroundPref.set(getPrefs(context), enabled)
    fun isBpmChipBackgroundEnabled(context: Context): Boolean = bpmChipBackgroundPref.get(getPrefs(context))
    fun setBpmChipBackgroundEnabled(context: Context, enabled: Boolean) = bpmChipBackgroundPref.set(getPrefs(context), enabled)

    internal fun initializeExpandedPlayerOptions(context: Context) {
        val prefs = getPrefs(context)
        migrateExpandedPlayerLayout(prefs)
        expandedAudioOutputPositionPref.reload(prefs)
        audioOutputBackgroundPref.reload(prefs)
        bpmChipBackgroundPref.reload(prefs)
        expandedPlayerWidthFractionPref.reload(prefs)
        expandedArtworkPositionPref.reload(prefs)
        expandedAppActionsPositionPref.reload(prefs)
        expandedArtworkSizePref.reload(prefs)
        expandedPlayPausePositionPref.reload(prefs)
        expandedSkipPositionPref.reload(prefs)
        expandedBpmPositionPref.reload(prefs)
        expandedLyricsPositionPref.reload(prefs)
        expandedTrackTextSizePref.reload(prefs)
        expandedVisualizerStylePref.reload(prefs)
        expandedVisualizerPositionPref.reload(prefs)
    }

    private fun migrateExpandedPlayerLayout(prefs: SharedPreferences) {
        val layout = prefs.getString(LEGACY_EXPANDED_PLAYER_LAYOUT_KEY, null)
        val oldWidth = prefs.getString(LEGACY_EXPANDED_PLAYER_WIDTH_KEY, null)
        if (layout == null && oldWidth == null) return
        val legacy = legacyExpandedPlayerOptions(layout)
        PrefsBatcher.write(prefs) {
            if (!prefs.contains(KEY_EXPANDED_PLAYER_WIDTH_FRACTION)) {
                val savedWidth = oldWidth.takeUnless { legacy?.usedSavedPositions == false }
                val fraction = legacyExpandedPlayerWidthFraction(savedWidth) ?: legacy?.widthFraction
                if (fraction != null) putFloat(KEY_EXPANDED_PLAYER_WIDTH_FRACTION, fraction)
            }
            if (legacy != null) {
                if (!legacy.usedSavedPositions || !prefs.contains(KEY_EXPANDED_ARTWORK_POSITION)) {
                    putString(KEY_EXPANDED_ARTWORK_POSITION, legacy.artworkPosition.name)
                }
                if (!legacy.usedSavedPositions || !prefs.contains(KEY_EXPANDED_APP_ACTIONS_POSITION)) {
                    putString(KEY_EXPANDED_APP_ACTIONS_POSITION, legacy.actionsPosition.name)
                }
                if (!prefs.contains("expanded_artwork_size")) putString("expanded_artwork_size", legacy.artworkSize.name)
                if (!prefs.contains("expanded_play_pause_position")) putString("expanded_play_pause_position", legacy.playPausePosition.name)
                if (!prefs.contains("expanded_skip_position")) putString("expanded_skip_position", legacy.skipPosition.name)
                if (!prefs.contains("expanded_bpm_position")) putString("expanded_bpm_position", legacy.bpmPosition.name)
                if (!prefs.contains("expanded_track_text_size")) putString("expanded_track_text_size", legacy.trackTextSize.name)
                if (!prefs.contains("expanded_visualizer_style")) putString("expanded_visualizer_style", legacy.visualizerStyle.name)
            }
            remove(LEGACY_EXPANDED_PLAYER_LAYOUT_KEY)
            remove(LEGACY_EXPANDED_PLAYER_WIDTH_KEY)
        }
    }

    fun getExpandedAudioOutputPosition(context: Context): ExpandedAudioOutputPosition = expandedAudioOutputPositionPref.get(getPrefs(context))
    fun setExpandedAudioOutputPosition(context: Context, value: ExpandedAudioOutputPosition) = expandedAudioOutputPositionPref.set(getPrefs(context), value)
    fun getExpandedPlayerWidthFraction(context: Context): Float = expandedPlayerWidthFractionPref.get(getPrefs(context))
    fun setExpandedPlayerWidthFraction(context: Context, value: Float) = expandedPlayerWidthFractionPref.set(getPrefs(context), value)
    fun getExpandedArtworkPosition(context: Context): ExpandedArtworkPosition = expandedArtworkPositionPref.get(getPrefs(context))
    fun setExpandedArtworkPosition(context: Context, value: ExpandedArtworkPosition) = expandedArtworkPositionPref.set(getPrefs(context), value)
    fun getExpandedAppActionsPosition(context: Context): ExpandedAppActionsPosition = expandedAppActionsPositionPref.get(getPrefs(context))
    fun setExpandedAppActionsPosition(context: Context, value: ExpandedAppActionsPosition) = expandedAppActionsPositionPref.set(getPrefs(context), value)
    fun getExpandedArtworkSize(context: Context): ExpandedArtworkSize = expandedArtworkSizePref.get(getPrefs(context))
    fun setExpandedArtworkSize(context: Context, value: ExpandedArtworkSize) = expandedArtworkSizePref.set(getPrefs(context), value)
    fun getExpandedPlayPausePosition(context: Context): ExpandedPlayPausePosition = expandedPlayPausePositionPref.get(getPrefs(context))
    fun setExpandedPlayPausePosition(context: Context, value: ExpandedPlayPausePosition) = expandedPlayPausePositionPref.set(getPrefs(context), value)
    fun getExpandedSkipPosition(context: Context): ExpandedSkipPosition = expandedSkipPositionPref.get(getPrefs(context))
    fun setExpandedSkipPosition(context: Context, value: ExpandedSkipPosition) = expandedSkipPositionPref.set(getPrefs(context), value)
    fun getExpandedBpmPosition(context: Context): ExpandedBpmPosition = expandedBpmPositionPref.get(getPrefs(context))
    fun setExpandedBpmPosition(context: Context, value: ExpandedBpmPosition) = expandedBpmPositionPref.set(getPrefs(context), value)
    fun getExpandedLyricsPosition(context: Context): ExpandedLyricsPosition = expandedLyricsPositionPref.get(getPrefs(context))
    fun setExpandedLyricsPosition(context: Context, value: ExpandedLyricsPosition) = expandedLyricsPositionPref.set(getPrefs(context), value)
    fun getExpandedTrackTextSize(context: Context): ExpandedTrackTextSize = expandedTrackTextSizePref.get(getPrefs(context))
    fun setExpandedTrackTextSize(context: Context, value: ExpandedTrackTextSize) = expandedTrackTextSizePref.set(getPrefs(context), value)
    fun getExpandedVisualizerStyle(context: Context): ExpandedVisualizerStyle = expandedVisualizerStylePref.get(getPrefs(context))
    fun setExpandedVisualizerStyle(context: Context, value: ExpandedVisualizerStyle) = expandedVisualizerStylePref.set(getPrefs(context), value)
    fun getExpandedVisualizerPosition(context: Context): ExpandedVisualizerPosition = expandedVisualizerPositionPref.get(getPrefs(context))
    fun setExpandedVisualizerPosition(context: Context, value: ExpandedVisualizerPosition) = expandedVisualizerPositionPref.set(getPrefs(context), value)

    fun isShowProgressSquigglesEnabled(context: Context): Boolean = showProgressSquigglesPref.get(getPrefs(context))
    fun setShowProgressSquigglesEnabled(context: Context, enabled: Boolean) = showProgressSquigglesPref.set(getPrefs(context), enabled)

    internal fun initializeMusicColors(context: Context) {
        val prefs = getPrefs(context)
        if (!prefs.contains(KEY_PROGRESS_BAR_COLOR_MODE)) {
            progressBarColorModePref.set(prefs, MusicColorMode.fromAccent(prefs.getBoolean(KEY_PROGRESS_BAR_ACCENT_COLOR, true)))
        } else {
            progressBarColorModePref.reload(prefs)
        }
        if (!prefs.contains(KEY_PLAY_PAUSE_COLOR_MODE)) {
            playPauseColorModePref.set(prefs, MusicColorMode.fromAccent(prefs.getBoolean(KEY_PLAYBACK_PLAY_PAUSE_ACCENT, false)))
        } else {
            playPauseColorModePref.reload(prefs)
        }
        visualizerColorModePref.reload(prefs)
    }

    fun getProgressBarColorMode(context: Context): MusicColorMode = progressBarColorModePref.get(getPrefs(context))
    fun setProgressBarColorMode(context: Context, mode: MusicColorMode) = progressBarColorModePref.set(getPrefs(context), mode)
    fun getPlayPauseColorMode(context: Context): MusicColorMode = playPauseColorModePref.get(getPrefs(context))
    fun setPlayPauseColorMode(context: Context, mode: MusicColorMode) = playPauseColorModePref.set(getPrefs(context), mode)
    fun getVisualizerColorMode(context: Context): MusicColorMode = visualizerColorModePref.get(getPrefs(context))
    fun setVisualizerColorMode(context: Context, mode: MusicColorMode) = visualizerColorModePref.set(getPrefs(context), mode)

    fun getProgressTimestampPlacement(context: Context): ProgressTimestampPlacement =
        progressTimestampPlacementPref.get(getPrefs(context))

    fun setProgressTimestampPlacement(context: Context, placement: ProgressTimestampPlacement) =
        progressTimestampPlacementPref.set(getPrefs(context), placement)

    fun getMinimizedAlbumArtShape(context: Context): NestedAlbumArtShape = minimizedAlbumArtShapePref.get(getPrefs(context))
    fun setMinimizedAlbumArtShape(context: Context, shape: NestedAlbumArtShape) = minimizedAlbumArtShapePref.set(getPrefs(context), shape)

    fun getExpandedAlbumArtShape(context: Context): NestedAlbumArtShape = expandedAlbumArtShapePref.get(getPrefs(context))
    fun setExpandedAlbumArtShape(context: Context, shape: NestedAlbumArtShape) = expandedAlbumArtShapePref.set(getPrefs(context), shape)

    fun isShowMinimizedProgressOutlineEnabled(context: Context): Boolean = showMinimizedProgressOutlinePref.get(getPrefs(context))
    fun setShowMinimizedProgressOutlineEnabled(context: Context, enabled: Boolean) = showMinimizedProgressOutlinePref.set(getPrefs(context), enabled)

    fun isShowExpandedProgressOutlineEnabled(context: Context): Boolean = showExpandedProgressOutlinePref.get(getPrefs(context))
    fun setShowExpandedProgressOutlineEnabled(context: Context, enabled: Boolean) = showExpandedProgressOutlinePref.set(getPrefs(context), enabled)

    fun getMinimizedAlbumArtRotation(context: Context): Float = minimizedAlbumArtRotationPref.get(getPrefs(context))
    fun setMinimizedAlbumArtRotation(context: Context, degrees: Float) = minimizedAlbumArtRotationPref.set(getPrefs(context), degrees)

    fun getExpandedAlbumArtRotation(context: Context): Float = expandedAlbumArtRotationPref.get(getPrefs(context))
    fun setExpandedAlbumArtRotation(context: Context, degrees: Float) = expandedAlbumArtRotationPref.set(getPrefs(context), degrees)

    fun isShowMinimizedDominantColorGlowEnabled(context: Context): Boolean = showMinimizedDominantColorGlowPref.get(getPrefs(context))
    fun setShowMinimizedDominantColorGlowEnabled(context: Context, enabled: Boolean) = showMinimizedDominantColorGlowPref.set(getPrefs(context), enabled)

    fun isShowExpandedDominantColorGlowEnabled(context: Context): Boolean = showExpandedDominantColorGlowPref.get(getPrefs(context))
    fun setShowExpandedDominantColorGlowEnabled(context: Context, enabled: Boolean) = showExpandedDominantColorGlowPref.set(getPrefs(context), enabled)

    fun isMinimizedBpmPulseEnabled(context: Context): Boolean = minimizedBpmPulseEnabledPref.get(getPrefs(context))
    fun setMinimizedBpmPulseEnabled(context: Context, enabled: Boolean) = minimizedBpmPulseEnabledPref.set(getPrefs(context), enabled)

    fun isExpandedBpmPulseEnabled(context: Context): Boolean = expandedBpmPulseEnabledPref.get(getPrefs(context))
    fun setExpandedBpmPulseEnabled(context: Context, enabled: Boolean) = expandedBpmPulseEnabledPref.set(getPrefs(context), enabled)

    fun isPulseEntireIslandEnabled(context: Context): Boolean = pulseEntireIslandEnabledPref.get(getPrefs(context))
    fun setPulseEntireIslandEnabled(context: Context, enabled: Boolean) = pulseEntireIslandEnabledPref.set(getPrefs(context), enabled)

    fun getPulseAmount(context: Context): Float = pulseAmountPref.get(getPrefs(context))
    fun setPulseAmount(context: Context, amount: Float) = pulseAmountPref.set(getPrefs(context), amount)

    fun getCameraCoverStyle(context: Context): CameraCoverStyle = cameraCoverStylePref.get(getPrefs(context))
    fun setCameraCoverStyle(context: Context, style: CameraCoverStyle) = cameraCoverStylePref.set(getPrefs(context), style)

    fun getCameraCoverGradientEnd(context: Context): Float = cameraCoverGradientEndPref.get(getPrefs(context))
    fun setCameraCoverGradientEnd(context: Context, fraction: Float) = cameraCoverGradientEndPref.set(getPrefs(context), fraction)

    fun getCameraCoverSoftness(context: Context): Float = cameraCoverSoftnessPref.get(getPrefs(context))
    fun setCameraCoverSoftness(context: Context, softness: Float) = cameraCoverSoftnessPref.set(getPrefs(context), softness)

    fun isDebugModeEnabled(context: Context): Boolean = isDebugModePref.get(getPrefs(context))
    fun setDebugModeEnabled(context: Context, enabled: Boolean) = isDebugModePref.set(getPrefs(context), enabled)

    fun isHideWhenScreenOffEnabled(context: Context): Boolean = hideWhenScreenOffPref.get(getPrefs(context))
    fun setHideWhenScreenOffEnabled(context: Context, enabled: Boolean) = hideWhenScreenOffPref.set(getPrefs(context), enabled)

    internal fun getExpandedListLayout(context: Context, ambient: Boolean) = listLayout(ambient).get(getPrefs(context))
    internal fun setExpandedListLayout(context: Context, ambient: Boolean, layout: ExpandedListLayout) =
        listLayout(ambient).set(getPrefs(context), layout)

    internal fun getFingerprintOpening(context: Context) = fingerprintOpeningPref.get(getPrefs(context))
    internal fun setFingerprintOpening(context: Context, value: FingerprintOpening) =
        fingerprintOpeningPref.set(getPrefs(context), value)

    fun getExpandedIslandList(context: Context) = expandedIslandListPref.get(getPrefs(context))
    fun setExpandedIslandList(context: Context, mode: ExpandedIslandListMode) = expandedIslandListPref.set(getPrefs(context), mode)

    fun isHideOnLockScreenEnabled(context: Context): Boolean = hideOnLockScreenPref.get(getPrefs(context))
    fun setHideOnLockScreenEnabled(context: Context, enabled: Boolean) = hideOnLockScreenPref.set(getPrefs(context), enabled)

    fun isHideInFullscreenEnabled(context: Context): Boolean = hideInFullscreenPref.get(getPrefs(context))
    fun setHideInFullscreenEnabled(context: Context, enabled: Boolean) = hideInFullscreenPref.set(getPrefs(context), enabled)

    fun isHideInLandscapeEnabled(context: Context): Boolean = hideInLandscapePref.get(getPrefs(context))
    fun setHideInLandscapeEnabled(context: Context, enabled: Boolean) = hideInLandscapePref.set(getPrefs(context), enabled)

    fun isHideInDndEnabled(context: Context): Boolean = hideInDndPref.get(getPrefs(context))
    fun setHideInDndEnabled(context: Context, enabled: Boolean) = hideInDndPref.set(getPrefs(context), enabled)

    fun isHideInRelatedAppEnabled(context: Context): Boolean = hideInRelatedAppPref.get(getPrefs(context))
    fun setHideInRelatedAppEnabled(context: Context, enabled: Boolean) = hideInRelatedAppPref.set(getPrefs(context), enabled)

    fun isBreadcrumbsEnabled(context: Context): Boolean = breadcrumbsEnabledPref.get(getPrefs(context))
    fun setBreadcrumbsEnabled(context: Context, enabled: Boolean) = breadcrumbsEnabledPref.set(getPrefs(context), enabled)

    fun getBreadcrumbOffsetXDp(context: Context): Float = breadcrumbOffsetXDpPref.get(getPrefs(context))
    fun setBreadcrumbOffsetXDp(context: Context, offsetDp: Float) = breadcrumbOffsetXDpPref.set(getPrefs(context), offsetDp)

    fun getBreadcrumbOffsetYDp(context: Context): Float = breadcrumbOffsetYDpPref.get(getPrefs(context))
    fun setBreadcrumbOffsetYDp(context: Context, offsetDp: Float) = breadcrumbOffsetYDpPref.set(getPrefs(context), offsetDp)

    fun isRightSwipeFullShadeEnabled(context: Context): Boolean = rightSwipeFullShadeEnabledPref.get(getPrefs(context))
    fun setRightSwipeFullShadeEnabled(context: Context, enabled: Boolean) = rightSwipeFullShadeEnabledPref.set(getPrefs(context), enabled)

    fun isWakeOnProximityBlackoutEnabled(context: Context): Boolean = wakeOnProximityBlackoutPref.get(getPrefs(context))
    fun setWakeOnProximityBlackoutEnabled(context: Context, enabled: Boolean) = wakeOnProximityBlackoutPref.set(getPrefs(context), enabled)

    /** Seconds to keep the music island visible after pausing; 0 means keep until dismissed. */
    fun getMusicPauseTimeoutSeconds(context: Context): Int = musicPauseTimeoutSecondsPref.get(getPrefs(context))
    fun setMusicPauseTimeoutSeconds(context: Context, seconds: Int) = musicPauseTimeoutSecondsPref.set(getPrefs(context), seconds)

    /** Step in seconds jumped on long-press of Previous/Next in the expanded music player. */
    fun getMusicQuickSeekSeconds(context: Context): Int = musicQuickSeekSecondsPref.get(getPrefs(context))
    fun setMusicQuickSeekSeconds(context: Context, seconds: Int) = musicQuickSeekSecondsPref.set(getPrefs(context), seconds)

    fun isMusicSecondaryBubbleSwipeControlEnabled(context: Context): Boolean =
        musicSecondaryBubbleSwipeControlPref.get(getPrefs(context))
    fun setMusicSecondaryBubbleSwipeControlEnabled(context: Context, enabled: Boolean) =
        musicSecondaryBubbleSwipeControlPref.set(getPrefs(context), enabled)

    fun isMusicAlwaysShowSecondaryInfoEnabled(context: Context): Boolean =
        musicAlwaysShowSecondaryInfoPref.get(getPrefs(context))
    fun setMusicAlwaysShowSecondaryInfoEnabled(context: Context, enabled: Boolean) =
        musicAlwaysShowSecondaryInfoPref.set(getPrefs(context), enabled)

    fun isShowMusicIslandEnabled(context: Context): Boolean =
        showMusicIslandPref.get(getPrefs(context))
    fun setShowMusicIslandEnabled(context: Context, enabled: Boolean) =
        showMusicIslandPref.set(getPrefs(context), enabled)

    fun isMusicCollapseRightWingEnabled(context: Context): Boolean =
        musicCollapseRightWingPref.get(getPrefs(context))
    fun setMusicCollapseRightWingEnabled(context: Context, enabled: Boolean) =
        musicCollapseRightWingPref.set(getPrefs(context), enabled)

    fun getWaveformBandCount(context: Context): Int = waveformBandCountPref.get(getPrefs(context))
    fun setWaveformBandCount(context: Context, count: Int) = waveformBandCountPref.set(getPrefs(context), count)

    fun getWaveformBarWidth(context: Context): Float = waveformBarWidthPref.get(getPrefs(context))
    fun setWaveformBarWidth(context: Context, widthDp: Float) = waveformBarWidthPref.set(getPrefs(context), widthDp)

    fun getWaveformBarSpacing(context: Context): Float = waveformBarSpacingPref.get(getPrefs(context))
    fun setWaveformBarSpacing(context: Context, spacingDp: Float) = waveformBarSpacingPref.set(getPrefs(context), spacingDp)

    fun isVisualizerPreviewFallbackEnabled(context: Context) = visualizerPreviewFallbackPref.get(getPrefs(context))
    fun setVisualizerPreviewFallbackEnabled(context: Context, enabled: Boolean) = visualizerPreviewFallbackPref.set(getPrefs(context), enabled)
    fun isVisualizerBpmFallbackEnabled(context: Context) = visualizerBpmFallbackPref.get(getPrefs(context))
    fun setVisualizerBpmFallbackEnabled(context: Context, enabled: Boolean) = visualizerBpmFallbackPref.set(getPrefs(context), enabled)

    fun getPreviewAudioSource(context: Context): PreviewAudioSource = previewAudioSourcePref.get(getPrefs(context))
    fun setPreviewAudioSource(context: Context, source: PreviewAudioSource) = previewAudioSourcePref.set(getPrefs(context), source)

    fun setMinimizedMaxWidthPercent(context: Context, value: Float) = minimizedMaxWidthPercentPref.set(getPrefs(context), value)
    fun setIslandCutoutMode(context: Context, mode: IslandCutoutMode) = islandCutoutModePref.set(getPrefs(context), mode)
    fun setTextSizePercent(context: Context, percent: Float) = textSizePercentPref.set(getPrefs(context), percent)
    fun setAttachSecondaryBubbles(context: Context, enabled: Boolean) = attachSecondaryBubblesPref.set(getPrefs(context), enabled)
    fun setCompactCornerRadius(context: Context, radius: Float) = compactCornerRadiusPref.set(getPrefs(context), radius)
    fun setNotchUpperCornerRadius(context: Context, radius: Float) = notchUpperCornerRadiusPref.set(getPrefs(context), radius)
    fun setNotchLowerCornerRadius(context: Context, radius: Float) = notchLowerCornerRadiusPref.set(getPrefs(context), radius)
    fun setIslandCornerRadius(context: Context, value: Float) = islandCornerRadiusPref.set(getPrefs(context), value)
    fun setIslandSquircleEnabled(context: Context, enabled: Boolean) = islandSquircleEnabledPref.set(getPrefs(context), enabled)
    fun setIslandBackgroundColorRgb(context: Context, rgb: Int) = islandBackgroundColorRgbPref.set(getPrefs(context), rgb and 0xFFFFFF)
    fun setIslandBackgroundColorMaterialYou(context: Context, enabled: Boolean) =
        islandBackgroundColorMaterialYouPref.set(getPrefs(context), enabled)
    fun getMusicExpandedBackground(context: Context): MusicExpandedBackground =
        musicExpandedBackgroundPref.get(getPrefs(context))
    fun setMusicExpandedBackground(context: Context, background: MusicExpandedBackground) =
        musicExpandedBackgroundPref.set(getPrefs(context), background)
    fun getActivityExpandedBackgroundColor(context: Context): IslandBackgroundColorSetting =
        activityExpandedBackgroundColorPref.get(getPrefs(context))
    fun setActivityExpandedBackgroundColor(context: Context, setting: IslandBackgroundColorSetting) =
        activityExpandedBackgroundColorPref.set(getPrefs(context), setting)
    fun getFlashlightExpandedBackgroundColor(context: Context): IslandBackgroundColorSetting =
        flashlightExpandedBackgroundColorPref.get(getPrefs(context))
    fun setFlashlightExpandedBackgroundColor(context: Context, setting: IslandBackgroundColorSetting) =
        flashlightExpandedBackgroundColorPref.set(getPrefs(context), setting)
    fun setExpandedBackgroundOpacity(context: Context, value: Float) = expandedBackgroundOpacityPref.set(getPrefs(context), value)
    fun setBackdropBlurMode(context: Context, mode: BackdropBlurMode) = backdropBlurModePref.set(getPrefs(context), mode)
    fun setBackdropBlurRadius(context: Context, value: Float) = backdropBlurRadiusPref.set(getPrefs(context), value)

    fun <R> withBatchEdit(context: Context, block: () -> R): R =
        PrefsBatcher.runBatch(getPrefs(context), block)

    // ---- Per-display / foldable cutout profile helpers ----
    internal fun resolveDisplayProfileKey(widthPx: Int, heightPx: Int): String =
        "${widthPx.coerceAtLeast(1)}x${heightPx.coerceAtLeast(1)}"

    fun resolveActiveDisplayProfileKey(context: Context): String {
        val (w, h) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = runCatching {
                (context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.currentWindowMetrics?.bounds
            }.getOrNull()
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                bounds.width() to bounds.height()
            } else {
                val dm = context.resources.displayMetrics
                dm.widthPixels to dm.heightPixels
            }
        } else {
            val dm = context.resources.displayMetrics
            dm.widthPixels to dm.heightPixels
        }
        return resolveDisplayProfileKey(w, h)
    }

    fun formatDisplayProfileLabel(profileKey: String): String {
        val parts = profileKey.split('x')
        val w = parts.getOrNull(0)?.toIntOrNull()
        val h = parts.getOrNull(1)?.toIntOrNull()
        if (w == null || h == null) return profileKey
        val orientation = when {
            w > h -> "Landscape"
            h > w -> "Portrait"
            else -> "Square"
        }
        return "${w}×${h} ($orientation)"
    }

    internal fun encodeCutoutProfilesJson(profiles: Map<String, CutoutConfig>): String {
        val root = JsonObject()
        profiles.entries.sortedBy { it.key }.forEach { (key, cfg) ->
            if (key.isNotBlank()) {
                val obj = JsonObject().apply {
                    addProperty("enabled", cfg.isManualEnabled)
                    addProperty("x", if (cfg.offsetX.isFinite()) cfg.offsetX else 0f)
                    addProperty("y", if (cfg.offsetY.isFinite()) cfg.offsetY else 0f)
                    addProperty("d", if (cfg.customDiameterDp.isFinite()) cfg.customDiameterDp else 0f)
                    if (cfg.compactContentAlignment != CompactContentAlignment.AUTO) {
                        addProperty("contentAlignment", cfg.compactContentAlignment.name)
                    }
                }
                root.add(key, obj)
            }
        }
        return root.toString()
    }

    internal fun decodeCutoutProfilesJson(raw: String?): Map<String, CutoutConfig> {
        if (raw.isNullOrBlank()) return emptyMap()
        fun JsonObject.finiteFloat(key: String): Float =
            get(key)?.takeIf { it.isJsonPrimitive }?.asString?.toFloatOrNull()?.takeIf { it.isFinite() } ?: 0f

        return runCatching {
            val root = JsonParser.parseString(raw).asJsonObject
            buildMap {
                for ((key, value) in root.entrySet()) {
                    if (key.isBlank() || !value.isJsonObject) continue
                    val obj = value.asJsonObject
                    val enabled = obj.get("enabled")?.takeIf { it.isJsonPrimitive }?.asBoolean ?: false
                    val alignment = obj.get("contentAlignment")?.takeIf { it.isJsonPrimitive }?.asString
                    put(
                        key,
                        CutoutConfig(
                            isManualEnabled = enabled,
                            offsetX = obj.finiteFloat("x"),
                            offsetY = obj.finiteFloat("y"),
                            customDiameterDp = obj.finiteFloat("d"),
                            compactContentAlignment = CompactContentAlignment.entries.firstOrNull { it.name == alignment }
                                ?: CompactContentAlignment.AUTO,
                        ),
                    )
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun ensureCutoutProfilesLoaded(context: Context): String {
        val prefs = getPrefs(context)
        val profileKey = resolveActiveDisplayProfileKey(context)
        if (!isCutoutInitialized) {
            val stored = decodeCutoutProfilesJson(prefs.getString(KEY_CUTOUT_PROFILES, null)).toMutableMap()
            val legacyConfig = CutoutConfig(
                isManualEnabled = prefs.getBoolean(KEY_MANUAL_CUTOUT_ENABLED, false),
                offsetX = prefs.getFloat(KEY_CUTOUT_OFFSET_X, 0f),
                offsetY = prefs.getFloat(KEY_CUTOUT_OFFSET_Y, 0f),
                customDiameterDp = prefs.getFloat(KEY_CUTOUT_DIAMETER, 0f),
            )
            if (stored.isEmpty() && (legacyConfig.isManualEnabled || legacyConfig.offsetX != 0f || legacyConfig.offsetY != 0f || legacyConfig.customDiameterDp != 0f)) {
                stored[profileKey] = legacyConfig
                PrefsBatcher.write(prefs) {
                    putString(KEY_CUTOUT_PROFILES, encodeCutoutProfilesJson(stored))
                }
            }
            _cutoutProfilesFlow.value = stored
            _activeCutoutProfileKeyFlow.value = profileKey
            _cutoutConfigFlow.value = stored[profileKey] ?: CutoutConfig()
            isCutoutInitialized = true
        } else if (_activeCutoutProfileKeyFlow.value != profileKey) {
            _activeCutoutProfileKeyFlow.value = profileKey
            _cutoutConfigFlow.value = _cutoutProfilesFlow.value[profileKey] ?: CutoutConfig()
        }
        return profileKey
    }

    fun syncCutoutProfileForDisplay(context: Context): CutoutConfig = getCutoutConfig(context)

    // ---- Compound Preference Accessors ----
    fun getCutoutConfig(context: Context): CutoutConfig {
        ensureCutoutProfilesLoaded(context)
        return _cutoutConfigFlow.value
    }

    fun setCutoutConfig(context: Context, config: CutoutConfig) {
        val profileKey = ensureCutoutProfilesLoaded(context)
        val updatedProfiles = _cutoutProfilesFlow.value.toMutableMap()
        if (config == CutoutConfig()) {
            updatedProfiles.remove(profileKey)
        } else {
            updatedProfiles[profileKey] = config
        }
        PrefsBatcher.write(getPrefs(context)) {
            putBoolean(KEY_MANUAL_CUTOUT_ENABLED, config.isManualEnabled)
            putFloat(KEY_CUTOUT_OFFSET_X, config.offsetX)
            putFloat(KEY_CUTOUT_OFFSET_Y, config.offsetY)
            putFloat(KEY_CUTOUT_DIAMETER, config.customDiameterDp)
            putString(KEY_CUTOUT_PROFILES, encodeCutoutProfilesJson(updatedProfiles))
        }
        _cutoutProfilesFlow.value = updatedProfiles
        _cutoutConfigFlow.value = config
        isCutoutInitialized = true
    }

    fun getAllCutoutProfiles(context: Context): Map<String, CutoutConfig> {
        ensureCutoutProfilesLoaded(context)
        return _cutoutProfilesFlow.value
    }

    fun setAllCutoutProfiles(context: Context, profiles: Map<String, CutoutConfig>) {
        val profileKey = ensureCutoutProfilesLoaded(context)
        val cleaned = profiles.filterKeys { it.isNotBlank() }
        val active = cleaned[profileKey] ?: CutoutConfig()
        PrefsBatcher.write(getPrefs(context)) {
            putString(KEY_CUTOUT_PROFILES, encodeCutoutProfilesJson(cleaned))
            putBoolean(KEY_MANUAL_CUTOUT_ENABLED, active.isManualEnabled)
            putFloat(KEY_CUTOUT_OFFSET_X, active.offsetX)
            putFloat(KEY_CUTOUT_OFFSET_Y, active.offsetY)
            putFloat(KEY_CUTOUT_DIAMETER, active.customDiameterDp)
        }
        _cutoutProfilesFlow.value = cleaned
        _cutoutConfigFlow.value = active
        isCutoutInitialized = true
    }

    fun resetActiveCutoutProfile(context: Context) {
        setCutoutConfig(context, CutoutConfig())
    }

    fun getPlaybackControlsStyle(context: Context): PlaybackControlsStyle {
        if (!isPlaybackControlsStyleInitialized) {
            val prefs = getPrefs(context)
            _playbackControlsStyleFlow.value = PlaybackControlsStyle(
                playPauseBackground = prefs.getBoolean(KEY_PLAYBACK_PLAY_PAUSE_BG, true),
                playPauseAccentColor = prefs.getBoolean(KEY_PLAYBACK_PLAY_PAUSE_ACCENT, false),
                skipBackground = prefs.getBoolean(KEY_PLAYBACK_SKIP_BG, false),
                cornerRadiusDp = prefs.getFloat(KEY_PLAYBACK_CORNER_RADIUS, 20f).coerceIn(0f, 32f),
                material3ButtonGroup = prefs.getBoolean(KEY_PLAYBACK_M3_BUTTON_GROUP, false),
            )
            isPlaybackControlsStyleInitialized = true
        }
        return _playbackControlsStyleFlow.value
    }

    fun setPlaybackControlsStyle(context: Context, style: PlaybackControlsStyle) {
        val clamped = style.copy(cornerRadiusDp = style.cornerRadiusDp.coerceIn(0f, 32f))
        PrefsBatcher.write(getPrefs(context)) {
            putBoolean(KEY_PLAYBACK_PLAY_PAUSE_BG, clamped.playPauseBackground)
            putBoolean(KEY_PLAYBACK_PLAY_PAUSE_ACCENT, clamped.playPauseAccentColor)
            putBoolean(KEY_PLAYBACK_SKIP_BG, clamped.skipBackground)
            putFloat(KEY_PLAYBACK_CORNER_RADIUS, clamped.cornerRadiusDp)
            putBoolean(KEY_PLAYBACK_M3_BUTTON_GROUP, clamped.material3ButtonGroup)
        }
        _playbackControlsStyleFlow.value = clamped
        isPlaybackControlsStyleInitialized = true
    }

    fun getTrackInfoStyle(context: Context): TrackInfoStyle {
        if (!isTrackInfoStyleInitialized) {
            val prefs = getPrefs(context)
            _trackInfoStyleFlow.value = TrackInfoStyle(
                showTitle = prefs.getBoolean(KEY_TRACK_INFO_SHOW_TITLE, true),
                showArtist = prefs.getBoolean(KEY_TRACK_INFO_SHOW_ARTIST, true),
                showAlbum = prefs.getBoolean(KEY_TRACK_INFO_SHOW_ALBUM, false),
                albumBesideArtist = prefs.getBoolean(KEY_TRACK_INFO_ALBUM_BESIDE_ARTIST, false),
                titleColorMode = MusicColorMode.fromName(prefs.getString(KEY_TITLE_COLOR_MODE, null))
                    ?: MusicColorMode.fromAccent(prefs.getBoolean(KEY_TRACK_INFO_TITLE_ACCENT, false)),
                detailsColorMode = MusicColorMode.fromName(prefs.getString(KEY_TRACK_DETAILS_COLOR_MODE, null)) ?: MusicColorMode.WHITE,
            )
            isTrackInfoStyleInitialized = true
        }
        return _trackInfoStyleFlow.value
    }

    fun setTrackInfoStyle(context: Context, style: TrackInfoStyle) {
        PrefsBatcher.write(getPrefs(context)) {
            putBoolean(KEY_TRACK_INFO_SHOW_TITLE, style.showTitle)
            putBoolean(KEY_TRACK_INFO_SHOW_ARTIST, style.showArtist)
            putBoolean(KEY_TRACK_INFO_SHOW_ALBUM, style.showAlbum)
            putBoolean(KEY_TRACK_INFO_ALBUM_BESIDE_ARTIST, style.albumBesideArtist)
            putString(KEY_TITLE_COLOR_MODE, style.titleColorMode.name)
            putString(KEY_TRACK_DETAILS_COLOR_MODE, style.detailsColorMode.name)
        }
        _trackInfoStyleFlow.value = style
        isTrackInfoStyleInitialized = true
    }

    fun getExpandedElementVisibility(context: Context): ExpandedElementVisibility {
        if (!isExpandedElementVisibilityInitialized) {
            val prefs = getPrefs(context)
            _expandedElementVisibilityFlow.value = ExpandedElementVisibility(
                trackInfo = prefs.getBoolean(KEY_SHOW_EXPANDED_TRACK_INFO, true),
                progress = prefs.getBoolean(KEY_SHOW_EXPANDED_PROGRESS, true),
                mainControls = prefs.getBoolean(KEY_SHOW_EXPANDED_MAIN_CONTROLS, true),
                skipPrevious = prefs.getBoolean(KEY_SHOW_EXPANDED_SKIP_PREVIOUS, true),
                playPause = prefs.getBoolean(KEY_SHOW_EXPANDED_PLAY_PAUSE, true),
                skipNext = prefs.getBoolean(KEY_SHOW_EXPANDED_SKIP_NEXT, true),
                appActions = prefs.getBoolean(KEY_SHOW_EXPANDED_APP_ACTIONS, true),
                visualizer = prefs.getBoolean(KEY_SHOW_EXPANDED_VISUALIZER, true),
                bpm = prefs.getBoolean(KEY_SHOW_EXPANDED_BPM, true),
                playbackSpeed = prefs.getBoolean(KEY_SHOW_EXPANDED_PLAYBACK_SPEED, true),
                sessionSwitcher = prefs.getBoolean(KEY_SHOW_EXPANDED_SESSION_SWITCHER, true),
                upNext = prefs.getBoolean(KEY_SHOW_EXPANDED_UP_NEXT, true),
                syncedLyrics = prefs.getBoolean(KEY_SHOW_SYNCED_LYRICS, false),
            )
            isExpandedElementVisibilityInitialized = true
        }
        return _expandedElementVisibilityFlow.value
    }

    fun setExpandedElementVisibility(context: Context, visibility: ExpandedElementVisibility) {
        PrefsBatcher.write(getPrefs(context)) {
            putBoolean(KEY_SHOW_EXPANDED_TRACK_INFO, visibility.trackInfo)
            putBoolean(KEY_SHOW_EXPANDED_PROGRESS, visibility.progress)
            putBoolean(KEY_SHOW_EXPANDED_MAIN_CONTROLS, visibility.mainControls)
            putBoolean(KEY_SHOW_EXPANDED_SKIP_PREVIOUS, visibility.skipPrevious)
            putBoolean(KEY_SHOW_EXPANDED_PLAY_PAUSE, visibility.playPause)
            putBoolean(KEY_SHOW_EXPANDED_SKIP_NEXT, visibility.skipNext)
            putBoolean(KEY_SHOW_EXPANDED_APP_ACTIONS, visibility.appActions)
            putBoolean(KEY_SHOW_EXPANDED_VISUALIZER, visibility.visualizer)
            putBoolean(KEY_SHOW_EXPANDED_BPM, visibility.bpm)
            putBoolean(KEY_SHOW_EXPANDED_PLAYBACK_SPEED, visibility.playbackSpeed)
            putBoolean(KEY_SHOW_EXPANDED_SESSION_SWITCHER, visibility.sessionSwitcher)
            putBoolean(KEY_SHOW_EXPANDED_UP_NEXT, visibility.upNext)
            putBoolean(KEY_SHOW_SYNCED_LYRICS, visibility.syncedLyrics)
        }
        _expandedElementVisibilityFlow.value = visibility
        isExpandedElementVisibilityInitialized = true
    }

    fun getExpandedGlowSides(context: Context): ExpandedGlowSides {
        if (!isExpandedGlowSidesInitialized) {
            val prefs = getPrefs(context)
            _expandedGlowSidesFlow.value = ExpandedGlowSides(
                left = prefs.getBoolean(KEY_EXPANDED_GLOW_LEFT, false),
                right = prefs.getBoolean(KEY_EXPANDED_GLOW_RIGHT, true),
                bottom = prefs.getBoolean(KEY_EXPANDED_GLOW_BOTTOM, true),
                top = prefs.getBoolean(KEY_EXPANDED_GLOW_TOP, false),
            )
            isExpandedGlowSidesInitialized = true
        }
        return _expandedGlowSidesFlow.value
    }

    fun setExpandedGlowSides(context: Context, sides: ExpandedGlowSides) {
        PrefsBatcher.write(getPrefs(context)) {
            putBoolean(KEY_EXPANDED_GLOW_LEFT, sides.left)
            putBoolean(KEY_EXPANDED_GLOW_RIGHT, sides.right)
            putBoolean(KEY_EXPANDED_GLOW_BOTTOM, sides.bottom)
            putBoolean(KEY_EXPANDED_GLOW_TOP, sides.top)
        }
        _expandedGlowSidesFlow.value = sides
        isExpandedGlowSidesInitialized = true
    }

    // ---- Delegated Store Accessors (Flashlight, Blacklist, Live Activities, Priority) ----
    fun getFlashlightBeamStyle(context: Context): FlashlightBeamStyle =
        FlashlightPrefsStore.getFlashlightBeamStyle(getPrefs(context))
    fun setFlashlightBeamStyle(context: Context, style: FlashlightBeamStyle) =
        FlashlightPrefsStore.setFlashlightBeamStyle(getPrefs(context), style)
    fun getFlashlightOrientation(context: Context): FlashlightOrientation =
        FlashlightPrefsStore.getFlashlightOrientation(getPrefs(context))
    fun setFlashlightOrientation(context: Context, orientation: FlashlightOrientation) =
        FlashlightPrefsStore.setFlashlightOrientation(getPrefs(context), orientation)
    fun getMinimizedFlashlightLeftSide(context: Context): MinimizedFlashlightSideContent =
        FlashlightPrefsStore.getMinimizedLeftSide(getPrefs(context))
    fun setMinimizedFlashlightLeftSide(context: Context, value: MinimizedFlashlightSideContent) =
        FlashlightPrefsStore.setMinimizedLeftSide(getPrefs(context), value)
    fun getMinimizedFlashlightRightSide(context: Context): MinimizedFlashlightSideContent =
        FlashlightPrefsStore.getMinimizedRightSide(getPrefs(context))
    fun setMinimizedFlashlightRightSide(context: Context, value: MinimizedFlashlightSideContent) =
        FlashlightPrefsStore.setMinimizedRightSide(getPrefs(context), value)
    fun isShowFlashlightIslandEnabled(context: Context): Boolean =
        FlashlightPrefsStore.isShowFlashlightIslandEnabled(getPrefs(context))
    fun setShowFlashlightIslandEnabled(context: Context, enabled: Boolean) =
        FlashlightPrefsStore.setShowFlashlightIslandEnabled(getPrefs(context), enabled)
    fun isShowExpandedFlashlightOutlineEnabled(context: Context): Boolean =
        FlashlightPrefsStore.isShowExpandedFlashlightOutlineEnabled(getPrefs(context))
    fun setShowExpandedFlashlightOutlineEnabled(context: Context, enabled: Boolean) =
        FlashlightPrefsStore.setShowExpandedFlashlightOutlineEnabled(getPrefs(context), enabled)
    fun isShowFlashlightStepDotsEnabled(context: Context): Boolean =
        FlashlightPrefsStore.isShowFlashlightStepDotsEnabled(getPrefs(context))
    fun setShowFlashlightStepDotsEnabled(context: Context, enabled: Boolean) =
        FlashlightPrefsStore.setShowFlashlightStepDotsEnabled(getPrefs(context), enabled)
    fun isFlashlightAlwaysShowSecondaryInfoEnabled(context: Context): Boolean =
        FlashlightPrefsStore.isAlwaysShowSecondaryInfoEnabled(getPrefs(context))
    fun setFlashlightAlwaysShowSecondaryInfoEnabled(context: Context, enabled: Boolean) =
        FlashlightPrefsStore.setAlwaysShowSecondaryInfoEnabled(getPrefs(context), enabled)
    fun isFlashlightCollapseRightWingEnabled(context: Context): Boolean =
        FlashlightPrefsStore.isCollapseRightWingEnabled(getPrefs(context))
    fun setFlashlightCollapseRightWingEnabled(context: Context, enabled: Boolean) =
        FlashlightPrefsStore.setCollapseRightWingEnabled(getPrefs(context), enabled)
    fun isFlashlightBoostEnabled(context: Context): Boolean =
        FlashlightPrefsStore.isFlashlightBoostEnabled(getPrefs(context))
    fun setFlashlightBoostEnabled(context: Context, enabled: Boolean) =
        FlashlightPrefsStore.setFlashlightBoostEnabled(getPrefs(context), enabled)
    fun getBoostStrength(context: Context): Int = FlashlightPrefsStore.getBoostStrength(getPrefs(context))
    fun setBoostStrength(context: Context, strength: Int) =
        FlashlightPrefsStore.setBoostStrength(getPrefs(context), strength)

    fun getNotificationActivitySettings(context: Context): NotificationActivitySettings =
        ActivityAndBlacklistPrefsStore.getNotificationActivitySettings(getPrefs(context))
    fun setNotificationActivitySettings(context: Context, settings: NotificationActivitySettings) =
        ActivityAndBlacklistPrefsStore.setNotificationActivitySettings(context, getPrefs(context), settings)

    fun isPackageBlacklisted(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return false
        if (!appBlacklistEnabledFlow.value) return false
        return blacklistedPackagesFlow.value.contains(packageName)
    }

    fun isAppBlacklistEnabled(context: Context): Boolean =
        ActivityAndBlacklistPrefsStore.isAppBlacklistEnabled(getPrefs(context))
    fun setAppBlacklistEnabled(context: Context, enabled: Boolean) =
        ActivityAndBlacklistPrefsStore.setAppBlacklistEnabled(getPrefs(context), enabled)
    fun getBlacklistedPackages(context: Context): Set<String> =
        ActivityAndBlacklistPrefsStore.getBlacklistedPackages(getPrefs(context))
    fun setBlacklistedPackages(context: Context, packages: Set<String>) =
        ActivityAndBlacklistPrefsStore.setBlacklistedPackages(context, getPrefs(context), packages)
    fun addBlacklistedPackage(context: Context, packageName: String) =
        ActivityAndBlacklistPrefsStore.addBlacklistedPackage(context, getPrefs(context), packageName)
    fun removeBlacklistedPackage(context: Context, packageName: String) =
        ActivityAndBlacklistPrefsStore.removeBlacklistedPackage(context, getPrefs(context), packageName)
    fun toggleBlacklistedPackage(context: Context, packageName: String) =
        ActivityAndBlacklistPrefsStore.toggleBlacklistedPackage(context, getPrefs(context), packageName)
    fun clearBlacklistedPackages(context: Context) =
        ActivityAndBlacklistPrefsStore.clearBlacklistedPackages(context, getPrefs(context))
    fun getIslandPriorityOrder(context: Context) = ActivityAndBlacklistPrefsStore.islandPriority.get(getPrefs(context))
    fun setIslandPriorityOrder(context: Context, order: List<IslandPriorityItem>) =
        ActivityAndBlacklistPrefsStore.islandPriority.set(getPrefs(context), order)
    internal fun getExpandedListPriorityOrder(context: Context) =
        ActivityAndBlacklistPrefsStore.expandedListPriority.get(getPrefs(context))
    internal fun setExpandedListPriorityOrder(context: Context, order: List<IslandPriorityItem>) =
        ActivityAndBlacklistPrefsStore.expandedListPriority.set(getPrefs(context), order)

    fun isAutomationIntentsEnabled(context: Context): Boolean =
        automationIntentsEnabledPref.get(getPrefs(context))

    fun setAutomationIntentsEnabled(context: Context, enabled: Boolean) =
        automationIntentsEnabledPref.set(getPrefs(context), enabled)

    private fun ensureMutedChannelsInitialized(prefs: SharedPreferences) {
        if (!isMutedChannelsInitialized) {
            _mutedNotificationChannelsFlow.value =
                prefs.getStringSet(KEY_MUTED_NOTIFICATION_CHANNELS, emptySet())
                    ?.filter { it.contains('|') }
                    ?.toSet()
                    ?: emptySet()
            isMutedChannelsInitialized = true
        }
    }

    fun getMutedNotificationChannels(context: Context): Set<String> {
        ensureMutedChannelsInitialized(getPrefs(context))
        return _mutedNotificationChannelsFlow.value
    }

    fun setMutedNotificationChannels(context: Context, channels: Set<String>) {
        val prefs = getPrefs(context)
        ensureMutedChannelsInitialized(prefs)
        val cleaned = channels.filter { it.contains('|') && it.isNotBlank() }.toSet()
        PrefsBatcher.write(prefs) { putStringSet(KEY_MUTED_NOTIFICATION_CHANNELS, HashSet(cleaned)) }
        _mutedNotificationChannelsFlow.value = cleaned
    }

    fun addMutedNotificationChannel(context: Context, entry: String) {
        if (!entry.contains('|') || entry.isBlank()) return
        val current = getMutedNotificationChannels(context)
        if (entry !in current) {
            setMutedNotificationChannels(context, current + entry)
        }
    }

    fun removeMutedNotificationChannel(context: Context, entry: String) {
        val current = getMutedNotificationChannels(context)
        if (entry in current) {
            setMutedNotificationChannels(context, current - entry)
        }
    }
}
