package com.idroid.stuido.mind_game.sudoku

import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.core.logic.config.GameRules
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.mvi.BoardCells
import com.idroid.stuido.mind_game.feature.game.mvi.GameProgress
import com.idroid.stuido.mind_game.feature.game.mvi.GameUiState
import com.idroid.stuido.mind_game.feature.game.persistence.GameSaveCodec
import com.idroid.stuido.mind_game.feature.game.persistence.toSavedGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AnalyticsIdTest {

    private val request = PlayRequest(
        id = 1L,
        mode = GameMode.LADDER,
        spec = BoardSpec.MINI,
        difficulty = Difficulty.EASY,
        seed = 42L,
        rules = GameRules(lives = 3, hints = 3),
        level = 7,
    )

    private val solution = listOf(1, 2, 3, 4, 3, 4, 1, 2, 2, 1, 4, 3, 4, 3, 2, 1)

    private val runningGame = GameUiState(
        board = BoardCells(
            size = 4,
            values = listOf(0) + solution.drop(1),
            givens = (1..15).toSet(),
            solution = solution,
            notes = emptyMap(),
        ),
        progress = GameProgress(status = GameStatus.RUNNING),
    )

    @Test
    fun `new games with the same request id get different analytics ids`() {
        val first = request.withAnalyticsId()
        val second = request.withAnalyticsId()

        assertNotEquals(0L, first.analyticsId)
        assertNotEquals(first.analyticsId, second.analyticsId)
    }

    @Test
    fun `analytics id survives the saveable encoding`() {
        val assigned = request.withAnalyticsId()
        assertEquals(assigned, decodePlayRequest(assigned.encode()))
    }

    @Test
    fun `continuing a saved game keeps its analytics id under a new request id`() {
        val assigned = request.withAnalyticsId()
        val json = GameSaveCodec.encode(runningGame.toSavedGame(assigned.id, analyticsId = assigned.analyticsId))

        val resumed = GameSaveCodec.decode(json)!!.toResumePlayRequest()!!.copy(id = 99L).withAnalyticsId()

        assertEquals(assigned.analyticsId, resumed.analyticsId)
    }

    @Test
    fun `a save written before the field existed still resumes and is assigned an id`() {
        val saved = runningGame.toSavedGame(requestId = 5L, analyticsId = 123L)
        val oldJson = GameSaveCodec.encode(saved).replace("\"analyticsId\":123,", "")
        assertEquals(false, oldJson.contains("analyticsId"))

        val resumed = GameSaveCodec.decode(oldJson)!!.toResumePlayRequest()!!

        assertEquals(0L, resumed.analyticsId)
        assertNotEquals(0L, resumed.withAnalyticsId().analyticsId)
    }
}
