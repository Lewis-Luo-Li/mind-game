package com.idroid.stuido.mind_game.feature.game.reducers

import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.core.logic.config.RewardRule
import com.idroid.stuido.mind_game.core.logic.config.RewardsSection
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.engine.GameSeed
import com.idroid.stuido.mind_game.feature.game.mvi.GameConfig
import com.idroid.stuido.mind_game.feature.game.mvi.GameProgress
import com.idroid.stuido.mind_game.feature.game.mvi.GameUiState
import com.idroid.stuido.mind_game.feature.game.mvi.InputMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 2 —— GameReducer 纯函数单元测试。
 */
class GameReducerTest {

    private val solution = listOf(
        1, 2, 3, 4,
        3, 4, 1, 2,
        2, 1, 4, 3,
        4, 3, 2, 1,
    )

    private fun seed(): GameSeed {
        val givens = listOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11)
        return GameSeed(
            size = 4,
            values = solution.mapIndexed { i, v -> if (i in givens) v else 0 },
            solution = solution,
            givens = givens.toSet(),
        )
    }

    private fun startedState(): GameUiState {
        var s = GameUiState()
        s = GameReducer.setGameConfig(
            s,
            GameConfig(mode = GameMode.FREE, spec = BoardSpec.MINI, difficulty = Difficulty.EASY),
        )
        return GameReducer.startGame(s, seed())
    }

    // 配置与开局
    @Test
    fun `setGameConfig 记录对局配置`() {
        val state = GameReducer.setGameConfig(
            GameUiState(),
            GameConfig(
                mode = GameMode.DAILY,
                spec = BoardSpec.CLASSIC,
                difficulty = Difficulty.EXPERT,
                seed = 42L,
            ),
        )
        assertEquals(GameMode.DAILY, state.config.mode)
        assertEquals(BoardSpec.CLASSIC.size, state.config.size)
        assertEquals(Difficulty.EXPERT, state.config.difficulty)
        assertEquals(42L, state.config.seed)
    }

    @Test
    fun `startGame 铺盘并重置进度与选中`() {
        val s = startedState()
        assertEquals(4, s.board.size)
        assertEquals(seed().values, s.board.values)
        assertEquals(seed().givens, s.board.givens)
        assertEquals(GameStatus.RUNNING, s.progress.status)
        assertEquals(0, s.progress.mistakes)
        assertEquals(0, s.progress.timerSeconds)
        assertNull(s.selection.index)
        assertTrue(s.selection.conflicts.isEmpty())
    }

    @Test
    fun `startGame 重置提示次数和 outcome`() {
        val state = startedState().copy(
            progress = GameProgress(
                status = GameStatus.FINISHED,
                hintsUsed = 2,
                outcome = GameOutcome.FAILED,
            ),
        )
        val restarted = GameReducer.startGame(state, seed())
        assertEquals(0, restarted.progress.hintsUsed)
        assertNull(restarted.progress.outcome)
    }

    @Test
    fun `startGame 之后可在允许格输入真实值`() {
        val after = GameReducer.inputNumber(startedState(), 12, 2)
        assertEquals(2, after.board.values[12])
        assertEquals(12, after.selection.index)
    }

    // 批量断言辅助
    private fun id(v: Int) = v

    // 选中与高亮
    @Test
    fun `selectCell 初次选中与再次点击取消`() {
        var s = startedState()
        s = GameReducer.selectCell(s, 3)
        assertEquals(3, s.selection.index)
        s = GameReducer.selectCell(s, 3)
        assertNull(s.selection.index)
    }

    @Test
    fun `selectCell 切换不同格子`() {
        var s = GameReducer.selectCell(startedState(), 0)
        s = GameReducer.selectCell(s, 1)
        assertEquals(1, s.selection.index)
    }

    @Test
    fun `selectCell 清除既有判错高亮`() {
        var s = GameReducer.setConflicts(startedState(), setOf(1, 2))
        s = GameReducer.selectCell(s, 5)
        assertTrue(s.selection.conflicts.isEmpty())
    }

    @Test
    fun `setConflicts 与 clearConflicts`() {
        var s = GameReducer.setConflicts(startedState(), setOf(0, 3))
        assertEquals(setOf(0, 3), s.selection.conflicts)
        s = GameReducer.clearConflicts(s)
        assertTrue(s.selection.conflicts.isEmpty())
    }

    // 输入 / 边界
    @Test
    fun `inputNumber 非法 index 不改动盘面`() {
        val s = startedState()
        assertEquals(s, GameReducer.inputNumber(s, 200, 1))
        assertEquals(s, GameReducer.inputNumber(s, -1, 1))
    }

    @Test
    fun `inputNumber 超出规格的值不落盘`() {
        val s = GameReducer.inputNumber(startedState(), 12, 5) // 4x4 max = 4
        assertEquals(0, s.board.values[12])
        assertNotEquals(5, s.board.values[12])
    }

    @Test
    fun `inputNumber 对给定格不可改动`() {
        val s = startedState()
        assertEquals(s.board.values[0], GameReducer.inputNumber(s, 0, 4).board.values[0])
    }

    @Test
    fun `inputNumber 输入真实值后清空同格笔记`() {
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        s = GameReducer.inputNumber(s, 12, 1)
        assertTrue(s.board.notes.getOrDefault(12, emptySet()).isEmpty())
    }

    @Test
    fun `inputNumber value=0 等价清空`() {
        var s = GameReducer.inputNumber(startedState(), 12, 3)
        s = GameReducer.inputNumber(s, 12, 0)
        assertEquals(0, s.board.values[12])
    }

    @Test
    fun `useHint 填入值并增加提示次数但不增加错误`() {
        val state = startedState()
        val hinted = GameReducer.useHint(state, 12, solution[12])
        assertEquals(solution[12], hinted.board.values[12])
        assertFalse(12 in hinted.board.givens)
        assertEquals(1, hinted.progress.hintsUsed)
        assertEquals(state.progress.mistakes, hinted.progress.mistakes)
        assertEquals(12, hinted.selection.index)
    }

    @Test
    fun `useHint 对给定格无效`() {
        val state = startedState()
        assertEquals(state, GameReducer.useHint(state, 0, solution[0]))
    }

    // 笔记
    @Test
    fun `toggleNote 在空白非给定格添加并可再切移除`() {
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        assertEquals(setOf(2), s.board.notes[12])
        s = GameReducer.toggleNote(s, 12, 2)
        assertTrue(s.board.notes.getOrDefault(12, emptySet()).isEmpty())
    }

    @Test
    fun `toggleNote 多个候选共存而非互相替换`() {
        // 4x4 规格：合法候选只有 1..4。
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        s = GameReducer.toggleNote(s, 12, 3)
        s = GameReducer.toggleNote(s, 12, 4)
        // 后点的数字必须「追加」，不能顶掉之前点的：否则候选集永远只有 1 个，笔记失去意义。
        assertEquals(setOf(2, 3, 4), s.board.notes[12])
    }

    @Test
    fun `toggleNote 移除其中一个不影响其余候选`() {
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        s = GameReducer.toggleNote(s, 12, 3)
        s = GameReducer.toggleNote(s, 12, 4)
        s = GameReducer.toggleNote(s, 12, 3)
        assertEquals(setOf(2, 4), s.board.notes[12])
    }

    @Test
    fun `toggleNote 只作用于当前格不影响其他格`() {
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        s = GameReducer.toggleNote(s, 13, 3)
        assertEquals(setOf(2), s.board.notes[12])
        assertEquals(setOf(3), s.board.notes[13])
    }

    @Test
    fun `toggleNote 拒绝对给定格或已填数字格`() {
        val s = startedState()
        assertTrue(GameReducer.toggleNote(s, 0, 2).board.notes.getOrDefault(0, emptySet()).isEmpty())
        val filled = GameReducer.inputNumber(s, 12, 2)
        assertTrue(GameReducer.toggleNote(filled, 12, 1).board.notes.getOrDefault(12, emptySet()).isEmpty())
    }

    @Test
    fun `toggleNote 越界候选值被忽略`() {
        val s = GameReducer.toggleNote(startedState(), 12, 99)
        assertTrue(s.board.notes.getOrDefault(12, emptySet()).isEmpty())
    }

    // 擦除
    @Test
    fun `erase 清空内容`() {
        var s = GameReducer.inputNumber(startedState(), 12, 2)
        assertEquals(0, GameReducer.erase(s, 12).board.values[12])
    }

    @Test
    fun `erase 对给定格无效`() {
        val s = startedState()
        assertEquals(s.board.values[1], GameReducer.erase(s, 1).board.values[1])
    }

    // 模式
    @Test
    fun `toggleNoteMode 轮换`() {
        var s = startedState()
        assertEquals(InputMode.NUMBER, s.selection.inputMode)
        s = GameReducer.toggleNoteMode(s)
        assertEquals(InputMode.NOTE, s.selection.inputMode)
        s = GameReducer.toggleNoteMode(s)
        assertEquals(InputMode.NUMBER, s.selection.inputMode)
    }

    @Test
    fun `setNoteMode 显式设定到 NOTE`() {
        val s = GameReducer.setNoteMode(startedState(), InputMode.NOTE)
        assertEquals(InputMode.NOTE, s.selection.inputMode)
    }

    // 计时器首次操作启动
    @Test
    fun `startGame 后计时器未启动 选格不启动`() {
        val s = startedState()
        assertFalse(s.progress.timerStarted)
        assertFalse(GameReducer.selectCell(s, 12).progress.timerStarted)
        assertFalse(GameReducer.toggleNoteMode(s).progress.timerStarted)
    }

    @Test
    fun `inputNumber 启动计时器`() {
        assertTrue(GameReducer.inputNumber(startedState(), 12, 2).progress.timerStarted)
    }

    @Test
    fun `toggleNote 启动计时器`() {
        assertTrue(GameReducer.toggleNote(startedState(), 12, 2).progress.timerStarted)
    }

    @Test
    fun `useHint 启动计时器`() {
        assertTrue(GameReducer.useHint(startedState(), 12, solution[12]).progress.timerStarted)
    }

    @Test
    fun `无效操作不启动计时器`() {
        val s = startedState()
        // 给定格不可改：状态原样返回。
        assertFalse(GameReducer.inputNumber(s, 0, 1).progress.timerStarted)
        assertFalse(GameReducer.toggleNote(s, 0, 1).progress.timerStarted)
    }

    @Test
    fun `擦除空格不启动计时器也不记撤销`() {
        val s = startedState()
        val erased = GameReducer.erase(s, 12)
        assertFalse(erased.progress.timerStarted)
        assertEquals(s, erased)
    }

    @Test
    fun `擦除带笔记的空格启动计时器`() {
        val noted = GameReducer.toggleNote(startedState(), 12, 2)
            .let { it.copy(progress = it.progress.copy(timerStarted = false)) }
        val erased = GameReducer.erase(noted, 12)
        assertTrue(erased.progress.timerStarted)
        assertTrue(erased.board.notes[12].isNullOrEmpty())
    }

    @Test
    fun `startGame 重开时计时器复位为未启动`() {
        val played = GameReducer.inputNumber(startedState(), 12, 2)
        assertFalse(GameReducer.startGame(played, seed()).progress.timerStarted)
    }

    // 暂停 / 计时 / 错误
    @Test
    fun `togglePause 在 RUNNING 与 PAUSED 之间切换`() {
        var s = startedState()
        s = GameReducer.togglePause(s)
        assertEquals(GameStatus.PAUSED, s.progress.status)
        s = GameReducer.togglePause(s)
        assertEquals(GameStatus.RUNNING, s.progress.status)
    }

    @Test
    fun `tick 写入已经时间`() {
        assertEquals(137, GameReducer.tick(startedState(), 137).progress.timerSeconds)
    }

    @Test
    fun `incrementMistakes 累加错误计数`() {
        var s = GameReducer.incrementMistakes(startedState(), 2)
        s = GameReducer.incrementMistakes(s)
        assertEquals(3, s.progress.mistakes)
    }

    // 终态
    @Test
    fun `finish 记录 outcome 并置为 FINISHED`() {
        val s = GameReducer.finish(GameReducer.tick(startedState(), 9), GameOutcome.SOLVED)
        assertEquals(GameStatus.FINISHED, s.progress.status)
        assertEquals(GameOutcome.SOLVED, s.progress.outcome)
        assertFalse(s.progress.isRunning)
        assertTrue(s.progress.isFinished)
    }

    @Test
    fun `finished 态再次 togglePause 不会改变`() {
        val finished = GameReducer.finish(startedState(), GameOutcome.SOLVED)
        assertEquals(GameStatus.FINISHED, GameReducer.togglePause(finished).progress.status)
    }

    @Test
    fun `finish 记录错误用尽的失败 outcome`() {
        val s = GameReducer.finish(GameReducer.incrementMistakes(startedState(), 3), GameOutcome.FAILED)
        assertEquals(GameStatus.FINISHED, s.progress.status)
        assertEquals(3, s.progress.mistakes)
        assertEquals(GameOutcome.FAILED, s.progress.outcome)
    }

    // 撤销
    @Test
    fun `undo 恢复最近一次填入的数字`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 12, 2)
        assertTrue(s.canUndo)
        val undone = GameReducer.undo(s)
        assertEquals(0, undone.board.values[12])
        assertFalse(undone.canUndo)
    }

    @Test
    fun `undo 恢复笔记变更`() {
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        val undone = GameReducer.undo(s)
        assertTrue(undone.board.notes.getOrDefault(12, emptySet()).isEmpty())
    }

    @Test
    fun `undo 恢复擦除前的内容与笔记`() {
        var s = startedState()
        s = GameReducer.toggleNote(s, 12, 2)
        s = GameReducer.inputNumber(s, 12, 3)
        val beforeErase = s.board
        s = GameReducer.erase(s, 12)
        assertEquals(0, s.board.values[12])
        val undone = GameReducer.undo(s)
        assertEquals(beforeErase, undone.board)
    }

    @Test
    fun `undo 空历史是无操作`() {
        val s = startedState()
        assertFalse(s.canUndo)
        assertEquals(s, GameReducer.undo(s))
    }

    @Test
    fun `undo 连续弹出按后进先出`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 12, 2)
        s = GameReducer.inputNumber(s, 13, 1)
        s = GameReducer.undo(s)
        assertEquals(0, s.board.values[13])
        assertEquals(2, s.board.values[12])
        s = GameReducer.undo(s)
        assertEquals(0, s.board.values[12])
        assertFalse(s.canUndo)
    }

    @Test
    fun `undo 不回滚错误计时与提示次数`() {
        var s = GameReducer.useHint(startedState(), 12, solution[12])
        s = s.copy(progress = s.progress.copy(mistakes = 2, timerSeconds = 99))
        val undone = GameReducer.undo(s)
        // 提示填入的是正确值：已锁定，撤销不回滚。
        assertEquals(solution[12], undone.board.values[12])
        assertEquals(2, undone.progress.mistakes)
        assertEquals(99, undone.progress.timerSeconds)
        assertEquals(1, undone.progress.hintsUsed)
    }

    // 锁定（已填对）
    @Test
    fun `填对的格子不可改写擦除或加笔记`() {
        val s = GameReducer.inputNumber(startedState(), 12, solution[12])
        assertFalse(12 in s.board.givens)
        assertEquals(s, GameReducer.inputNumber(s, 12, 1))
        assertEquals(s, GameReducer.erase(s, 12))
        assertEquals(s, GameReducer.toggleNote(s, 12, 1))
        assertEquals(s, GameReducer.useHint(s, 12, solution[12]))
    }

    @Test
    fun `填错的格子仍可改写与擦除`() {
        var s = GameReducer.inputNumber(startedState(), 12, 2)
        s = GameReducer.inputNumber(s, 12, 1)
        assertEquals(1, s.board.values[12])
        assertEquals(0, GameReducer.erase(s, 12).board.values[12])
    }

    @Test
    fun `undo 不回滚已锁定的格子但恢复其他格`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 13, 1)
        s = GameReducer.toggleNote(s, 12, 2)
        s = GameReducer.inputNumber(s, 12, solution[12])
        s = GameReducer.undo(s)
        assertEquals(solution[12], s.board.values[12])
        assertTrue(s.board.notes[12].isNullOrEmpty())
        s = GameReducer.undo(s)
        s = GameReducer.undo(s)
        assertEquals(solution[12], s.board.values[12])
        assertEquals(0, s.board.values[13])
        assertFalse(s.canUndo)
    }

    @Test
    fun `startGame 清空撤销历史`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 12, 2)
        assertTrue(s.canUndo)
        val restarted = GameReducer.startGame(s, seed())
        assertFalse(restarted.canUndo)
        assertTrue(restarted.history.isEmpty())
    }

    @Test
    fun `无效输入不记录撤销历史`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 0, 4) // 给定格
        s = GameReducer.inputNumber(s, 12, 9) // 超出 4x4 范围
        s = GameReducer.toggleNote(s, 0, 2) // 给定格
        assertFalse(s.canUndo)
    }

    @Test
    fun `相同输入不产生新历史`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 12, 2)
        s = GameReducer.inputNumber(s, 12, 2)
        assertEquals(1, s.history.size)
    }

    @Test
    fun `历史上限 100 丢弃最旧`() {
        var s = startedState()
        s = GameReducer.inputNumber(s, 12, 2)
        repeat(99) {
            s = GameReducer.toggleNote(s, 13, (it % 4) + 1)
        }
        assertEquals(100, s.history.size)
        s = GameReducer.inputNumber(s, 13, 1)
        assertEquals(100, s.history.size)
    }

    // 激励广告奖励发放
    private fun rewardsState(
        mode: GameMode = GameMode.FREE,
        extraHint: RewardRule = RewardRule(enabled = true, amount = 1, maxPerGame = 3),
        extraLife: RewardRule = RewardRule(enabled = true, amount = 1, maxPerGame = 2),
    ): GameUiState {
        var s = GameUiState()
        s = GameReducer.setGameConfig(
            s,
            GameConfig(
                mode = mode,
                spec = BoardSpec.MINI,
                difficulty = Difficulty.EASY,
                rewards = RewardsSection(extraLife = extraLife, extraHint = extraHint),
            ),
        )
        return GameReducer.startGame(s, seed())
    }

    @Test
    fun `grantRewardedHints 追加奖励提示并计数`() {
        val s = rewardsState()
        val granted = GameReducer.grantRewardedHints(s, 1)
        assertEquals(1, granted.progress.bonusHints)
        assertEquals(1, granted.progress.hintRewardsUsed)
        assertEquals(4, granted.hintsTotal) // 默认 3 + 奖励 1
    }

    @Test
    fun `grantRewardedHints 达 max_per_game 后不再生效`() {
        var s = rewardsState()
        repeat(3) { s = GameReducer.grantRewardedHints(s, 1) }
        val capped = GameReducer.grantRewardedHints(s, 1)
        assertEquals(3, capped.progress.bonusHints)
        assertEquals(3, capped.progress.hintRewardsUsed)
    }

    @Test
    fun `grantRewardedLives 在 FAILED 终态复活为 RUNNING`() {
        var s = rewardsState()
        repeat(3) { s = GameReducer.incrementMistakes(s) }
        s = GameReducer.finish(s, GameOutcome.FAILED)
        val revived = GameReducer.grantRewardedLives(s, 1)
        assertEquals(GameStatus.RUNNING, revived.progress.status)
        assertNull(revived.progress.outcome)
        assertEquals(1, revived.progress.bonusLives)
        assertEquals(1, revived.livesLeft)
    }

    @Test
    fun `grantRewardedLives 在 SOLVED 终态不复活`() {
        var s = rewardsState()
        s = GameReducer.finish(s, GameOutcome.SOLVED)
        val granted = GameReducer.grantRewardedLives(s, 1)
        assertEquals(GameStatus.FINISHED, granted.progress.status)
        assertEquals(GameOutcome.SOLVED, granted.progress.outcome)
        assertEquals(1, granted.progress.bonusLives)
    }

    @Test
    fun `grantRewardedLives 达 max_per_game 后 FAILED 不复活`() {
        var s = rewardsState()
        repeat(3) { s = GameReducer.incrementMistakes(s) }
        s = GameReducer.finish(s, GameOutcome.FAILED)
        s = GameReducer.grantRewardedLives(s, 1)
        s = GameReducer.grantRewardedLives(s, 1)
        // 第 3 次越限：次数不增、也不应再把已结束的局拉起。
        val s3 = GameReducer.grantRewardedLives(s, 1)
        assertEquals(2, s3.progress.lifeRewardsUsed)
        assertEquals(2, s3.progress.bonusLives)
        assertEquals(GameStatus.RUNNING, s3.progress.status)
    }

    @Test
    fun `daily 模式 allow_in_daily=false 时发放不生效`() {
        val rule = RewardRule(enabled = true, amount = 1, maxPerGame = 2, allowInDaily = false)
        val s = rewardsState(mode = GameMode.DAILY, extraLife = rule, extraHint = rule)
        assertEquals(s, GameReducer.grantRewardedHints(s, 1))
        assertEquals(s, GameReducer.grantRewardedLives(s, 1))
    }

    @Test
    fun `startGame 清零本局奖励计数并递增 gameInstance`() {
        var s = rewardsState()
        s = GameReducer.grantRewardedHints(s, 1)
        assertEquals(1, s.progress.gameInstance)
        val restarted = GameReducer.startGame(s, seed())
        assertEquals(0, restarted.progress.bonusHints)
        assertEquals(0, restarted.progress.hintRewardsUsed)
        assertEquals(0, restarted.progress.bonusLives)
        assertEquals(0, restarted.progress.lifeRewardsUsed)
        assertEquals(2, restarted.progress.gameInstance)
    }

    @Suppress("unused")
    private fun _idUnused(v: Int) = v
}
