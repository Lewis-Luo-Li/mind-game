package com.idroid.stuido.mind_game.feature.game.ui

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.text.font.FontWeight
import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.engine.GameSeed
import com.idroid.stuido.mind_game.feature.game.mvi.GameConfig
import com.idroid.stuido.mind_game.feature.game.mvi.GameUiState
import com.idroid.stuido.mind_game.feature.game.reducers.GameReducer
import com.idroid.stuido.mind_game.feature.game.reducers.isLocked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 格子数字样式单元测试：确认玩家填对（已锁定）或提示填入的格仍使用玩家色（primary + SemiBold），
 * 不与开局给定格（onSurface + Bold）混淆。
 */
class CellViewStyleTest {

    private val colorScheme = lightColorScheme()

    private val solution = listOf(
        1, 2, 3, 4,
        3, 4, 1, 2,
        2, 1, 4, 3,
        4, 3, 2, 1,
    )

    private fun startedState(): GameUiState {
        val givens = (0..11).toSet()
        val seed = GameSeed(
            size = 4,
            values = solution.mapIndexed { i, v -> if (i in givens) v else 0 },
            solution = solution,
            givens = givens,
        )
        val config = GameConfig(GameMode.FREE, BoardSpec.MINI, Difficulty.EASY)
        return GameReducer.startGame(GameUiState(config = config), seed)
    }

    @Test
    fun `开局给定格使用 onSurface 与 Bold`() {
        val board = startedState().board
        assertTrue(board.isGivenCell(0))
        val style = cellDigitStyle(
            value = board.values[0],
            isGiven = board.isGivenCell(0),
            isConflict = false,
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.onSurface, style.color)
        assertEquals(FontWeight.Bold, style.fontWeight)
    }

    @Test
    fun `玩家填对并锁定后仍保持 primary 与 SemiBold`() {
        val state = GameReducer.inputNumber(startedState(), 12, solution[12])
        val board = state.board
        assertTrue(board.isLocked(12))
        assertFalse(board.isGivenCell(12))

        val style = cellDigitStyle(
            value = board.values[12],
            isGiven = board.isGivenCell(12),
            isConflict = false,
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.primary, style.color)
        assertEquals(FontWeight.SemiBold, style.fontWeight)
    }

    @Test
    fun `提示填入的格子保持 primary 与 SemiBold`() {
        val state = GameReducer.useHint(startedState(), 12, solution[12])
        val board = state.board
        assertTrue(board.isLocked(12))
        assertFalse(board.isGivenCell(12))

        val style = cellDigitStyle(
            value = board.values[12],
            isGiven = board.isGivenCell(12),
            isConflict = false,
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.primary, style.color)
        assertEquals(FontWeight.SemiBold, style.fontWeight)
    }

    @Test
    fun `冲突格优先使用 onErrorContainer`() {
        val style = cellDigitStyle(
            value = 2,
            isGiven = false,
            isConflict = true,
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.onErrorContainer, style.color)
        assertEquals(FontWeight.SemiBold, style.fontWeight)
    }

    @Test
    fun `冲突格将闪烁 alpha 应用到 onErrorContainer 且非冲突格不受影响`() {
        val conflictStyle = cellDigitStyle(
            value = 2,
            isGiven = true,
            isConflict = true,
            colorScheme = colorScheme,
            conflictAlpha = 0.35f,
        )
        assertEquals(colorScheme.onErrorContainer.copy(alpha = 0.35f), conflictStyle.color)

        val normalStyle = cellDigitStyle(
            value = 2,
            isGiven = true,
            isConflict = false,
            colorScheme = colorScheme,
            conflictAlpha = 0.35f,
        )
        assertEquals(colorScheme.onSurface, normalStyle.color)
    }

    @Test
    fun `空格回退为 onSurfaceVariant`() {
        val style = cellDigitStyle(
            value = 0,
            isGiven = false,
            isConflict = false,
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.onSurfaceVariant, style.color)
        assertEquals(FontWeight.SemiBold, style.fontWeight)
    }
}
