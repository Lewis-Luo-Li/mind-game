package com.idroid.stuido.mind_game.sudoku

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.idroid.stuido.mind_game.BuildConfig
import com.idroid.stuido.mind_game.core.ui.theme.AppThemeMode
import com.idroid.stuido.mind_game.core.ui.theme.AppThemeScheme
import com.idroid.stuido.mind_game.core.ui.theme.MindgameTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsScreenTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun topBarShowsCenteredTitleBackIconAndHidesSettingsIcon() {
        var backTaps = 0
        composeTestRule.setContent {
            MindgameTheme {
                SettingsContent(
                    mode = AppThemeMode.SYSTEM,
                    scheme = AppThemeScheme.LILAC,
                    onSelectMode = {},
                    onSelectScheme = {},
                    onBack = { backTaps++ },
                )
            }
        }

        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Back").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Settings").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Back").assertIsDisplayed().performClick()
        assertEquals(1, backTaps)
    }

    @Test
    fun displaysThemeSectionsAndVersionFooter() {
        var selectedMode = AppThemeMode.SYSTEM
        var selectedScheme = AppThemeScheme.LILAC
        composeTestRule.setContent {
            MindgameTheme {
                SettingsContent(
                    mode = selectedMode,
                    scheme = selectedScheme,
                    onSelectMode = { selectedMode = it },
                    onSelectScheme = { selectedScheme = it },
                    onBack = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Theme (Light / Dark)").assertIsDisplayed()
        composeTestRule.onNodeWithText("Dark").performClick()
        assertEquals(AppThemeMode.DARK, selectedMode)

        composeTestRule.onNodeWithText("Accent color").assertIsDisplayed()
        composeTestRule.onNodeWithText("Version ${BuildConfig.VERSION_NAME}")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
