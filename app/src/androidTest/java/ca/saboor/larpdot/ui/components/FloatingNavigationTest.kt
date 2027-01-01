package ca.saboor.larpdot.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.navigation.Destination
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class FloatingNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun tabsShareTheWidthEvenWhenTheLongestLabelIsSelected() {
        compose.setContent {
            var selected by remember { mutableStateOf(Destination.Islands) }
            Box(Modifier.width(320.dp)) {
                FloatingBottomNavigation(selected) {
                    Destination.entries.forEach { item ->
                        FloatingNavigationTab(
                            selected = item == selected,
                            label = item.label,
                            icon = item.icon,
                            onClick = { selected = item },
                        )
                    }
                }
            }
        }

        fun assertEqualWidths() {
            val widths = Destination.entries.map {
                compose.onNodeWithText(it.label).fetchSemanticsNode().size.width
            }
            // The row distributes indivisible pixels among the tabs.
            assertTrue("Tab widths were $widths", widths.max() - widths.min() <= 1)
        }
        assertEqualWidths()
        compose.onNodeWithText("Appearance").performClick().assertIsSelected()
        assertEqualWidths()
    }
}
