package ca.saboor.larpdot.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.click
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import ca.saboor.larpdot.ui.components.LarpSwitchRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SwitchRowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun titleAndThumbShareOneLabeledSwitchAndOneClick() {
        val checked = mutableStateOf(false)
        val enabled = mutableStateOf(true)
        var changes = 0
        compose.setContent {
            MaterialTheme {
                LarpSwitchRow("Network", checked.value, { checked.value = it; changes++ },
                    subtitle = "Show connection information", enabled = enabled.value)
            }
        }
        compose.onAllNodes(isToggleable()).assertCountEquals(1)
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch)).assertCountEquals(1)
        val row = compose.onNodeWithText("Network")
        row.assertIsOff().performTouchInput { click(Offset(24.dp.toPx(), centerY)) }
        row.assertIsOn().performTouchInput { click(Offset(width - 24.dp.toPx(), centerY)) }
        row.assertIsOff().performTouchInput { swipeLeft() }
        row.assertIsOff()
        compose.runOnIdle { enabled.value = false }
        row.assertIsNotEnabled().performTouchInput { click(center) }
        row.assertIsOff()
        compose.runOnIdle { assertEquals(2, changes) }
    }
}
