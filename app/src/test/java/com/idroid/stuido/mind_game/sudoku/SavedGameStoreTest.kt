package com.idroid.stuido.mind_game.sudoku

import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.persistence.SavedGame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 存档的宿主层策略：每日挑战跨期即作废（见 [SavedGameStore.isStaleDaily]）。
 *
 * 纯函数测试，不触碰 SharedPreferences。
 */
class SavedGameStoreTest {

    private val today = LocalDate.of(2026, 11, 10)

    private fun daily(day: String?) = SavedGame(mode = GameMode.DAILY.name, puzzleDay = day)

    @Test
    fun `当天的每日挑战可恢复`() {
        assertFalse(SavedGameStore.isStaleDaily(daily("2026-11-10"), today))
    }

    @Test
    fun `跨期每日挑战判废`() {
        assertTrue(SavedGameStore.isStaleDaily(daily("2026-11-09"), today))
    }

    @Test
    fun `每日挑战缺日期视为脏数据`() {
        assertTrue(SavedGameStore.isStaleDaily(daily(null), today))
        assertTrue(SavedGameStore.isStaleDaily(daily("not-a-date"), today))
    }

    @Test
    fun `自由与天梯模式与日期无关 永远可恢复`() {
        assertFalse(SavedGameStore.isStaleDaily(SavedGame(mode = GameMode.FREE.name), today))
        assertFalse(
            SavedGameStore.isStaleDaily(
                SavedGame(mode = GameMode.LADDER.name, puzzleDay = "2020-01-01"),
                today,
            ),
        )
    }

    @Test
    fun `只有可恢复的天梯存档才给出继续关卡`() {
        assertNull(SavedGameStore.resumableLadderLevel(null))
        // 空盘面无法恢复。
        assertNull(SavedGameStore.resumableLadderLevel(SavedGame(mode = GameMode.LADDER.name, level = 3)))
        val ladder = resumableSave(GameMode.LADDER, level = 3)
        assertEquals(3, SavedGameStore.resumableLadderLevel(ladder))
        assertNull(SavedGameStore.resumableLadderLevel(resumableSave(GameMode.DAILY, level = null)))
    }

    private fun resumableSave(mode: GameMode, level: Int?): SavedGame {
        val solution = listOf(1, 2, 3, 4, 3, 4, 1, 2, 2, 1, 4, 3, 4, 3, 2, 1)
        val givens = (0..11).toList()
        return SavedGame(
            mode = mode.name,
            spec = "MINI",
            level = level,
            puzzleDay = "2026-11-10",
            size = 4,
            values = solution.mapIndexed { i, v -> if (i in givens) v else 0 },
            solution = solution,
            givens = givens,
            status = "RUNNING",
        )
    }
}
