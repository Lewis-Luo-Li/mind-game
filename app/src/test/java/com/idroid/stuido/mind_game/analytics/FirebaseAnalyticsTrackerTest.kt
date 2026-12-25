package com.idroid.stuido.mind_game.analytics

import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.analytics.PlaySource
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FirebaseAnalyticsTrackerTest {

    private val events = mutableListOf<Pair<String, Map<String, Any>>>()
    private val tracker = FirebaseAnalyticsTracker(
        adsEnabled = true,
        appVersion = "1.0-debug",
        buildType = "debug",
        sendEvent = { name, params -> events += name to params },
        sendUserProperty = { _, _ -> },
    )

    @Test
    fun `values use firebase supported types and base params are merged`() {
        tracker.gameStarted(
            gameId = 3L,
            mode = GameMode.LADDER,
            difficulty = Difficulty.HARD,
            level = 12,
            puzzleDay = null,
            holes = 48,
            resumed = false,
        )

        assertEquals(
            "game_started" to mapOf<String, Any>(
                "app_version" to "1.0-debug",
                "build_type" to "debug",
                "ads_enabled" to 1L,
                "game_id" to 3L,
                "mode" to "ladder",
                "difficulty" to "hard",
                "level" to 12L,
                "holes" to 48L,
                "resumed" to 0L,
            ),
            events.single(),
        )
    }

    @Test
    fun `puzzle day is sent as an iso date`() {
        tracker.modeSelected(GameMode.DAILY, null, LocalDate.of(2026, 12, 25), PlaySource.DAILY)

        val (name, params) = events.single()
        assertEquals("mode_selected", name)
        assertEquals("2026-12-25", params["puzzle_day"])
        assertEquals("daily", params["source"])
    }
}
