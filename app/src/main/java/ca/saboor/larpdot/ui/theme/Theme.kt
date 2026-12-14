package ca.saboor.larpdot.ui.theme

import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.service.OverlayPreferences

// Sleek high-contrast dark palette tailored for native modern Android look
private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFFA5C8FF),
    onPrimary = Color(0xFF00315F),
    primaryContainer = Color(0xFF004785),
    onPrimaryContainer = Color(0xFFD4E3FF),

    secondary = Color(0xFFBCC7DB),
    onSecondary = Color(0xFF263141),
    secondaryContainer = Color(0xFF3D4758),
    onSecondaryContainer = Color(0xFFD8E3F8),

    tertiary = Color(0xFF80D4DB),
    onTertiary = Color(0xFF00363B),
    tertiaryContainer = Color(0xFF004F56),
    onTertiaryContainer = Color(0xFF9CF0F8),

    background = Color(0xFF111318),
    onBackground = Color(0xFFE2E2E9),
    surface = Color(0xFF111318),
    onSurface = Color(0xFFE2E2E9),
    surfaceVariant = Color(0xFF43474E),
    onSurfaceVariant = Color(0xFFC3C7CF),

    surfaceDim = Color(0xFF111318),
    surfaceBright = Color(0xFF37393E),
    surfaceContainerLowest = Color(0xFF0C0E13),
    surfaceContainerLow = Color(0xFF191C20),
    surfaceContainer = Color(0xFF1D2024),
    surfaceContainerHigh = Color(0xFF282A2F),
    surfaceContainerHighest = Color(0xFF33353A),

    outline = Color(0xFF8D9199),
    outlineVariant = Color(0xFF43474E),
)

// Harmonious light palette with rich tonal containers
private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF2360A5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4E3FF),
    onPrimaryContainer = Color(0xFF001C3A),

    secondary = Color(0xFF545F71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD8E3F8),
    onSecondaryContainer = Color(0xFF111C2B),

    tertiary = Color(0xFF006972),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF9CF0F8),
    onTertiaryContainer = Color(0xFF002023),

    background = Color(0xFFF9F9FF),
    onBackground = Color(0xFF191C20),
    surface = Color(0xFFF9F9FF),
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE0E2EC),
    onSurfaceVariant = Color(0xFF43474E),

    surfaceDim = Color(0xFFD9D9E0),
    surfaceBright = Color(0xFFF9F9FF),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF3F3FA),
    surfaceContainer = Color(0xFFEDEDF4),
    surfaceContainerHigh = Color(0xFFE7E8EE),
    surfaceContainerHighest = Color(0xFFE2E2E9),

    outline = Color(0xFF74777F),
    outlineVariant = Color(0xFFC3C7CF),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(34.dp),
)

internal val LocalIslandStill = staticCompositionLocalOf { false }
internal val LocalIslandReducedMotion = staticCompositionLocalOf { false }

internal fun Density.withLarpDotTextScale(percent: Float): Density =
    if (percent == OverlayPreferences.DEFAULT_TEXT_SIZE_PERCENT) this
    else Density(density, fontScale * percent / 100f)

@Composable
private fun systemAnimationsDisabled(): Boolean {
    val resolver = LocalContext.current.contentResolver
    fun read() = Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    var disabled by remember(resolver) { mutableStateOf(read()) }
    DisposableEffect(resolver) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) { disabled = read() }
        }
        resolver.registerContentObserver(
            Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE), false, observer,
        )
        disabled = read()
        onDispose { resolver.unregisterContentObserver(observer) }
    }
    return disabled
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun LarpDotTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val textSizePercent by OverlayPreferences.textSizePercentFlow.collectAsState()
    val textDensity = remember(density, textSizePercent) {
        density.withLarpDotTextScale(textSizePercent)
    }
    val colorScheme: ColorScheme = remember(context, darkTheme, dynamicColor, configuration) {
        when {
            dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            }
            darkTheme -> DarkColorScheme
            else -> LightColorScheme
        }
    }

    CompositionLocalProvider(
        LocalIslandReducedMotion provides systemAnimationsDisabled(),
        LocalDensity provides textDensity,
    ) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = QuickExpressiveMotion,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}

@Composable
internal fun rememberIslandMaterialYouBackgroundColor(): Color {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    return remember(context, configuration) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            dynamicDarkColorScheme(context).surfaceContainer
        } else {
            DarkColorScheme.surfaceContainer
        }
    }
}

internal val CompactIslandBackgroundColor = Color.Black

@Composable
internal fun rememberDefaultExpandedIslandBackgroundColor(): Color {
    val useMaterialYou by OverlayPreferences.islandBackgroundColorMaterialYou.collectAsState()
    if (useMaterialYou) return rememberIslandMaterialYouBackgroundColor()
    val rgb by OverlayPreferences.islandBackgroundColorRgb.collectAsState()
    return rgb.toOpaqueColor()
}

internal fun Int.toOpaqueColor(): Color = Color(this or 0xFF000000.toInt())

internal fun Color.tonedForIslandBackground(): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(toArgb(), hsv)
    hsv[1] = (hsv[1] * 0.85f).coerceIn(0f, 1f)
    hsv[2] = (hsv[2] * 0.38f).coerceIn(0.08f, 0.36f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

@Composable
internal fun resolveExpandedIslandBackgroundColor(
    override: OverlayPreferences.IslandBackgroundColorSetting,
    dominantColor: Color? = null,
): Color {
    return when (override.mode) {
        OverlayPreferences.IslandBackgroundColorMode.DEFAULT -> rememberDefaultExpandedIslandBackgroundColor()
        OverlayPreferences.IslandBackgroundColorMode.BLACK -> Color.Black
        OverlayPreferences.IslandBackgroundColorMode.DOMINANT -> {
            remember(dominantColor) { dominantColor?.tonedForIslandBackground() }
                ?: rememberDefaultExpandedIslandBackgroundColor()
        }
        OverlayPreferences.IslandBackgroundColorMode.MATERIAL_YOU -> rememberIslandMaterialYouBackgroundColor()
        OverlayPreferences.IslandBackgroundColorMode.CUSTOM ->
            override.rgb.toOpaqueColor()
    }
}

