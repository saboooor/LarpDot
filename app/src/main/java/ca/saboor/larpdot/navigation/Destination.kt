package ca.saboor.larpdot.navigation

import ca.saboor.larpdot.ui.theme.LarpIcons

import androidx.compose.ui.graphics.vector.ImageVector

enum class Destination(
    val label: String,
    val icon: ImageVector,
) {
    Home(
        label = "Home",
        icon = LarpIcons.Home,
    ),
    Appearance(
        label = "Appearance",
        icon = LarpIcons.Palette,
    ),
    Islands(
        label = "Islands",
        icon = LarpIcons.Apps,
    ),
}
