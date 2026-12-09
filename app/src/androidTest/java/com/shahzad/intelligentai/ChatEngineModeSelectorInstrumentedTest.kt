package com.shahzad.intelligentai

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ChatEngineModeSelectorInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun algorithmAndOnlineAiModesAreVisibleAndSelectable() {
        val selectedMode = mutableStateOf("AUTO")
        composeRule.setContent {
            MaterialTheme {
                ChatEngineModeSelector(
                    selectedMode = selectedMode.value,
                    onModeSelected = { selectedMode.value = it }
                )
            }
        }

        composeRule.onNodeWithText("Online AI • Auto fallback").assertIsDisplayed()
        composeRule.onNodeWithText("No API Key • Algorithm + Internet").assertIsDisplayed()
        composeRule.onNodeWithText("No API Key • Algorithm + Internet").performClick()

        composeRule.runOnIdle {
            assertEquals("ALGORITHM", selectedMode.value)
        }
        composeRule.onNodeWithText(
            "API key ke baghair bhi chat chalegi • built-in algorithms + internet research"
        ).assertIsDisplayed()

        composeRule.onNodeWithText("Online AI • Auto fallback").performClick()
        composeRule.runOnIdle {
            assertEquals("AUTO", selectedMode.value)
        }
    }
}
