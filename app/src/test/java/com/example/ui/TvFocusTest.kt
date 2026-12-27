package com.example.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.example.ui.components.tvFocusable
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-television")
class TvFocusTest {

    @get:Rule
    val rule = createComposeRule()

    @Test
    fun onePressOfOkClicksOnce() {
        var clicks = 0
        rule.setContent {
            Text("A", Modifier.size(80.dp).testTag("a").tvFocusable(onClick = { clicks++ }))
        }
        rule.onNodeWithTag("a").requestFocus().assertIsFocused()
        rule.onNodeWithTag("a").performKeyInput { pressKey(Key.DirectionCenter) }
        rule.waitForIdle()
        assertEquals(1, clicks)
        rule.onNodeWithTag("a").performKeyInput { pressKey(Key.Enter) }
        rule.waitForIdle()
        assertEquals(2, clicks)
    }

    @Test
    fun oneDpadStepMovesToTheNextButton() {
        lateinit var focus: androidx.compose.ui.focus.FocusManager
        rule.setContent {
            focus = LocalFocusManager.current
            Column {
                Text("A", Modifier.size(80.dp).testTag("a").tvFocusable(onClick = {}))
                Text("B", Modifier.size(80.dp).testTag("b").tvFocusable(onClick = {}))
            }
        }
        rule.onNodeWithTag("a").requestFocus()
        rule.runOnIdle { focus.moveFocus(FocusDirection.Down) }
        // A second focus target inside the same button would keep focus on "a" here.
        rule.onNodeWithTag("b").assertIsFocused()
    }
}
