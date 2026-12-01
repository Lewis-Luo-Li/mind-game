package com.idroid.stuido.mind_game.sudoku

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import com.idroid.stuido.mind_game.core.ui.theme.AppThemeMode
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

class MindgameRootTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var originalMode: AppThemeMode
    private lateinit var themePrefs: ThemePrefs

    @Before
    fun setUp() {
        originalMode = ThemePrefs(composeTestRule.activity).mode
        ThemePrefs(composeTestRule.activity).setMode(AppThemeMode.LIGHT)
        composeTestRule.setContent {
            MindgameRoot { prefs -> themePrefs = prefs }
        }
        composeTestRule.waitForIdle()
    }

    @After
    fun tearDown() {
        ThemePrefs(composeTestRule.activity).setMode(originalMode)
    }

    private fun insetsController() = composeTestRule.activity.window.let { window ->
        WindowCompat.getInsetsController(window, window.decorView)
    }

    @Test
    fun systemBarIconsFollowAppThemeNotSystemTheme() {
        // 浅色主题 → 深色图标（appearance light = true）。
        assertTrue(insetsController().isAppearanceLightStatusBars)
        assertTrue(insetsController().isAppearanceLightNavigationBars)

        composeTestRule.runOnUiThread { themePrefs.setMode(AppThemeMode.DARK) }
        composeTestRule.waitForIdle()
        assertFalse(insetsController().isAppearanceLightStatusBars)
        assertFalse(insetsController().isAppearanceLightNavigationBars)

        composeTestRule.runOnUiThread { themePrefs.setMode(AppThemeMode.LIGHT) }
        composeTestRule.waitForIdle()
        assertTrue(insetsController().isAppearanceLightStatusBars)
    }
}
