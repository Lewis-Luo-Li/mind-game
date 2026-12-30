package com.idroid.stuido.mind_game.feature.game.ui

import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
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

    // -------------- 填错数字 error 持久提示 --------------

    @Test
    fun `玩家填入错误数字时显示 error 色，改正或擦除后恢复`() {
        val wrongDigit = if (solution[12] == 1) 2 else 1
        val wrongState = GameReducer.inputNumber(startedState(), 12, wrongDigit)
        assertTrue(wrongState.board.isWrongCell(12))

        val wrongStyle = cellDigitStyle(
            value = wrongState.board.values[12],
            isGiven = wrongState.board.isGivenCell(12),
            isConflict = false,
            isError = wrongState.board.isWrongCell(12),
            colorScheme = colorScheme,
            conflictAlpha = 0.35f,
        )
        assertEquals(colorScheme.error, wrongStyle.color)
        assertEquals(FontWeight.SemiBold, wrongStyle.fontWeight)

        val correctedState = GameReducer.inputNumber(wrongState, 12, solution[12])
        assertFalse(correctedState.board.isWrongCell(12))
        val correctedStyle = cellDigitStyle(
            value = correctedState.board.values[12],
            isGiven = correctedState.board.isGivenCell(12),
            isConflict = false,
            isError = correctedState.board.isWrongCell(12),
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.primary, correctedStyle.color)

        val erasedState = GameReducer.erase(wrongState, 12)
        assertFalse(erasedState.board.isWrongCell(12))
        val erasedStyle = cellDigitStyle(
            value = erasedState.board.values[12],
            isGiven = erasedState.board.isGivenCell(12),
            isConflict = false,
            isError = erasedState.board.isWrongCell(12),
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.onSurfaceVariant, erasedStyle.color)
    }

    @Test
    fun `给定格不受 isError 影响，保持 onSurface 与 Bold`() {
        val board = startedState().board
        assertTrue(board.isGivenCell(0))
        assertFalse(board.isWrongCell(0))

        val style = cellDigitStyle(
            value = board.values[0],
            isGiven = true,
            isConflict = false,
            isError = true,
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.onSurface, style.color)
        assertEquals(FontWeight.Bold, style.fontWeight)
    }

    @Test
    fun `选中态下错误格仍显示 error 数字色，且背景保持选中态不闪烁`() {
        val wrongDigit = if (solution[12] == 1) 2 else 1
        val wrongState = GameReducer.inputNumber(startedState(), 12, wrongDigit)
        val visual = CellVisual(
            isSelected = true,
            isConflict = false,
            isError = wrongState.board.isWrongCell(12),
        )
        val digitStyle = cellDigitStyle(
            value = wrongState.board.values[12],
            isGiven = wrongState.board.isGivenCell(12),
            isConflict = visual.isConflict,
            isError = visual.isError,
            colorScheme = colorScheme,
            conflictAlpha = 0.35f,
        )
        val bg = cellBackgroundColor(
            visual = visual,
            colorScheme = colorScheme,
            conflictAlpha = 0.35f,
        )
        assertEquals(colorScheme.error, digitStyle.color)
        assertEquals(colorScheme.primaryContainer, bg)
    }

    @Test
    fun `冲突与错误同时存在时仍优先按 conflict 闪烁显示`() {
        val style = cellDigitStyle(
            value = 2,
            isGiven = false,
            isConflict = true,
            isError = true,
            colorScheme = colorScheme,
            conflictAlpha = 0.5f,
        )
        assertEquals(colorScheme.onErrorContainer.copy(alpha = 0.5f), style.color)
    }

    @Test
    fun `终盘缺失时 isWrongCell 安全返回 false`() {
        val boardWithoutSolution = startedState().board.copy(solution = emptyList())
        assertFalse(boardWithoutSolution.isWrongCell(12))
    }

    // -------------- cellBackgroundColor 优先级 --------------

    @Test
    fun `背景优先级：conflict 压过 completionFlash 与 selected`() {
        val bg = cellBackgroundColor(
            visual = CellVisual(
                isSelected = true,
                isConflict = true,
                isSoftHighlight = true,
                completionFlashAlpha = 0.45f,
            ),
            colorScheme = colorScheme,
            conflictAlpha = 0.6f,
        )
        assertEquals(colorScheme.errorContainer.copy(alpha = 0.6f), bg)
    }

    @Test
    fun `背景优先级：completionFlash 压过 selected 与 softHighlight`() {
        val bg = cellBackgroundColor(
            visual = CellVisual(
                isSelected = true,
                isConflict = false,
                isSoftHighlight = true,
                completionFlashAlpha = 0.4f,
            ),
            colorScheme = colorScheme,
        )
        assertEquals(colorScheme.primary.copy(alpha = 0.4f), bg)
    }

    @Test
    fun `背景优先级：flashAlpha 为 0 时回落到 selected、softHighlight 或透明`() {
        assertEquals(
            colorScheme.primaryContainer,
            cellBackgroundColor(
                visual = CellVisual(
                    isSelected = true,
                    isSoftHighlight = true,
                    completionFlashAlpha = 0f,
                ),
                colorScheme = colorScheme,
            ),
        )
        assertEquals(
            colorScheme.surfaceVariant.copy(alpha = 0.5f),
            cellBackgroundColor(
                visual = CellVisual(
                    isSelected = false,
                    isSoftHighlight = true,
                    completionFlashAlpha = 0f,
                ),
                colorScheme = colorScheme,
            ),
        )
        assertEquals(
            Color.Transparent,
            cellBackgroundColor(
                visual = CellVisual(completionFlashAlpha = 0f),
                colorScheme = colorScheme,
            ),
        )
    }
}
