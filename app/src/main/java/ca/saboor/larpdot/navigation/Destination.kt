package ca.saboor.larpdot.navigation

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector
import ca.saboor.larpdot.R
import ca.saboor.larpdot.ui.theme.LarpIcons

enum class Destination(
    val label: String,
    @param:StringRes val labelRes: Int,
    val icon: ImageVector,
) {
    Islands(
        label = "Islands",
        labelRes = R.string.nav_islands,
        icon = LarpIcons.Apps,
    ),
    Appearance(
        label = "Appearance",
        labelRes = R.string.nav_appearance,
        icon = LarpIcons.Palette,
    ),
    Misc(
        label = "Misc",
        labelRes = R.string.nav_misc,
        icon = LarpIcons.MoreHoriz,
    ),
    Settings(
        label = "Settings",
        labelRes = R.string.nav_settings,
        icon = LarpIcons.Settings,
    ),
}
