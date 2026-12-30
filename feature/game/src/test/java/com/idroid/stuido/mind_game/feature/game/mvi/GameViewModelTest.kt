package com.idroid.stuido.mind_game.feature.game.mvi

import androidx.lifecycle.viewModelScope
import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.engine.GameFactory
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val viewModels = mutableListOf<GameViewModel>()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    private fun newViewModel(): GameViewModel =
        GameViewModel(
            gameFactory = GameFactory(),
            generationDispatcher = testDispatcher,
        ).also(viewModels::add)

    private fun TestScope.collectEffects(vm: GameViewModel, effects: MutableList<GameEffect>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.toList(effects)
        }
    }

    private fun runGameTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher) {
        try {
            block()
        } finally {
            viewModels.forEach { it.viewModelScope.cancel() }
            viewModels.clear()
        }
    }

    private fun TestScope.startGame(
        vm: GameViewModel,
        maxMistakes: Int = 3,
        maxHints: Int = 2,
    ) {
        vm.dispatch(
            GameEvent.NewGame(
                GameMode.FREE,
                BoardSpec.MINI,
                Difficulty.EASY,
                seed = 42L,
                maxMistakes = maxMistakes,
                maxHints = maxHints,
            ),
        )
        runCurrent()
        assertEquals(GameStatus.RUNNING, vm.uiState.value.progress.status)
    }

    /**
     * 把对局推进到终局：填满所有空格至终盘值 → SOLVED。
     * 原先用 debug 求解入口（GameEvent.RequestSolve）制造终局态，该入口已移除。
     */
    private fun finishBySolving(vm: GameViewModel) {
        val board = vm.uiState.value.board
        board.values.indices.filter { it !in board.givens }.forEach { index ->
            vm.dispatch(GameEvent.InputNumber(index, board.solution[index]))
        }
        assertEquals(GameStatus.FINISHED, vm.uiState.value.progress.status)
    }

    @Test
    fun `filling every empty cell solves the puzzle and emits completion`() = runGameTest {
        val vm = newViewModel()
        val effects = mutableListOf<GameEffect>()
        collectEffects(vm, effects)
        startGame(vm)

        val board = vm.uiState.value.board
        board.values.indices.filter { it !in board.givens }.forEach { index ->
            vm.dispatch(GameEvent.InputNumber(index, board.solution[index]))
        }

        assertEquals(GameStatus.FINISHED, vm.uiState.value.progress.status)
        assertEquals(GameOutcome.SOLVED, vm.uiState.value.progress.outcome)
        assertTrue(effects.any { it is GameEffect.PuzzleCompleted })
    }

    @Test
    fun `keypad digit resolves selection from the latest state at dispatch time`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        val board = vm.uiState.value.board
        val first = board.values.indices.first { it !in board.givens }
        val second = board.values.indices.filter { it !in board.givens }[1]

        // 未选中时不做任何事（不依赖 UI 侧的 state 快照）
        vm.dispatch(GameEvent.KeypadDigit(1))
        assertEquals(0, vm.uiState.value.board.values[first])

        vm.dispatch(GameEvent.SelectCell(first))
        vm.dispatch(GameEvent.SelectCell(second))
        val digit = board.solution[second]
        vm.dispatch(GameEvent.KeypadDigit(digit))

        // 写入的是当前选中的 second（而不是最初选中的 first）
        assertEquals(digit, vm.uiState.value.board.values[second])
        assertEquals(0, vm.uiState.value.board.values[first])
    }

    @Test
    fun `keypad digit on a given cell is ignored`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        val board = vm.uiState.value.board
        val given = board.givens.first()

        vm.dispatch(GameEvent.SelectCell(given))
        vm.dispatch(GameEvent.KeypadDigit(1))

        assertEquals(board.values[given], vm.uiState.value.board.values[given])
    }

    @Test
    fun `keypad digit in note mode toggles a pencil mark`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        val board = vm.uiState.value.board
        val cell = board.values.indices.first { it !in board.givens }
        // 取终盘解作为无冲突候选，避免与同行/列/宫的给定格冲突
        val digit = board.solution[cell]

        vm.dispatch(GameEvent.SelectCell(cell))
        vm.dispatch(GameEvent.ToggleNoteMode)
        vm.dispatch(GameEvent.KeypadDigit(digit))

        assertEquals(0, vm.uiState.value.board.values[cell])
        assertTrue(digit in vm.uiState.value.board.notes[cell].orEmpty())
        assertTrue(vm.uiState.value.selection.conflicts.isEmpty())
    }

    @Test
    fun `keypad digit in note mode highlights conflicting peers without recording note and clears after delay`() =
        runGameTest {
            val vm = newViewModel()
            // 4x4 盘面：0..11 给定，12..15 为空；先清空 12 号格已有笔记方便断言。
            val state = savedState().let {
                it.copy(board = it.board.copy(notes = emptyMap()))
            }
            vm.dispatch(GameEvent.RestoreGame(state))

            // 选中格 12（第 3 行第 0 列，左下宫 {8,9,12,13}）：同列格 0 与同宫格 9 均为 1。
            vm.dispatch(GameEvent.KeypadDigit(1))
            assertEquals(setOf(0, 9), vm.uiState.value.selection.conflicts)
            assertFalse(1 in vm.uiState.value.board.notes[12].orEmpty())

            // 未满 1.5 秒时冲突仍在，满 1.5 秒后自动清除。
            advanceTimeBy(1_400)
            runCurrent()
            assertEquals(setOf(0, 9), vm.uiState.value.selection.conflicts)

            advanceTimeBy(100)
            runCurrent()
            assertTrue(vm.uiState.value.selection.conflicts.isEmpty())
        }

    @Test
    fun `keypad digit in note mode writes note and clears conflicts when digit has no peer conflict`() =
        runGameTest {
            val vm = newViewModel()
            val state = savedState().let {
                it.copy(board = it.board.copy(notes = emptyMap()))
            }
            vm.dispatch(GameEvent.RestoreGame(state))

            // 先按冲突数字 1 触发高亮
            vm.dispatch(GameEvent.KeypadDigit(1))
            assertEquals(setOf(0, 9), vm.uiState.value.selection.conflicts)

            // 再按无冲突数字 4：正常写入笔记并立即清除冲突
            vm.dispatch(GameEvent.KeypadDigit(4))
            assertTrue(4 in vm.uiState.value.board.notes[12].orEmpty())
            assertTrue(vm.uiState.value.selection.conflicts.isEmpty())
        }

    @Test
    fun `keypad digit in note mode cancels previous conflict clear timer on next keypress`() =
        runGameTest {
            val vm = newViewModel()
            val state = savedState().let {
                it.copy(board = it.board.copy(notes = emptyMap()))
            }
            vm.dispatch(GameEvent.RestoreGame(state))

            // 首次按冲突数字 1，启动 1500ms 清除任务
            vm.dispatch(GameEvent.KeypadDigit(1))
            assertEquals(setOf(0, 9), vm.uiState.value.selection.conflicts)

            // 1000ms 后再按冲突数字 3（同列格 4 为 3），应取消前一次定时并重新计时 1500ms
            advanceTimeBy(1_000)
            runCurrent()
            vm.dispatch(GameEvent.KeypadDigit(3))
            assertEquals(setOf(4), vm.uiState.value.selection.conflicts)

            // 再过 1000ms（距首次已 2000ms、距第二次仅 1000ms）：不应被首次任务提前清除
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(setOf(4), vm.uiState.value.selection.conflicts)

            // 再过 500ms（距第二次满 1500ms）：自动清除
            advanceTimeBy(500)
            runCurrent()
            assertTrue(vm.uiState.value.selection.conflicts.isEmpty())
        }

    @Test
    fun `keypad digit in note mode removes an existing pencil mark even if a peer now has that digit`() =
        runGameTest {
            val vm = newViewModel()
            // savedState() 中 12 号格已有笔记 {2, 4}，且同列/同宫格 8 的值为 2。
            vm.dispatch(GameEvent.RestoreGame(savedState()))

            // 再次按 2 应取消该已有笔记，而不是被冲突拦截，且保留其他笔记 4。
            vm.dispatch(GameEvent.KeypadDigit(2))
            assertEquals(setOf(4), vm.uiState.value.board.notes[12])
            assertTrue(vm.uiState.value.selection.conflicts.isEmpty())
        }

    @Test
    fun `three wrong inputs fail the game and later input is ignored`() = runGameTest {
        val vm = newViewModel()
        val effects = mutableListOf<GameEffect>()
        collectEffects(vm, effects)
        startGame(vm)

        val board = vm.uiState.value.board
        board.values.indices.filter { it !in board.givens }.take(3).forEach { index ->
            val wrong = (1..board.size).first { it != board.solution[index] }
            vm.dispatch(GameEvent.InputNumber(index, wrong))
        }

        assertEquals(GameStatus.FINISHED, vm.uiState.value.progress.status)
        assertEquals(GameOutcome.FAILED, vm.uiState.value.progress.outcome)
        assertTrue(effects.any { it is GameEffect.GameOver })

        val valuesAfterFailure = vm.uiState.value.board.values
        val index = board.values.indices.first { it !in board.givens }
        vm.dispatch(GameEvent.InputNumber(index, board.solution[index]))
        assertEquals(valuesAfterFailure, vm.uiState.value.board.values)
    }

    @Test
    fun `retry same puzzle restores original board and resets progress`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        val original = vm.uiState.value.board
        val firstEmpty = original.values.indices.first { it !in original.givens }
        vm.dispatch(GameEvent.RequestHint)

        val remaining = vm.uiState.value.board.values.indices
            .filter { it !in original.givens && it != firstEmpty }
        // 提示格已填对并锁定：三次判错落在其余空格上。
        val secondEmpty = remaining[0]
        val wrong = (1..original.size).filter { it != original.solution[secondEmpty] }
        vm.dispatch(GameEvent.InputNumber(secondEmpty, wrong[0]))
        vm.dispatch(GameEvent.InputNumber(secondEmpty, wrong[1]))
        val thirdEmpty = remaining[1]
        val wrongForThird = (1..original.size).first { it != original.solution[thirdEmpty] }
        vm.dispatch(GameEvent.InputNumber(thirdEmpty, wrongForThird))

        assertEquals(GameStatus.FINISHED, vm.uiState.value.progress.status)
        assertEquals(1, vm.uiState.value.progress.hintsUsed)
        vm.dispatch(GameEvent.RetrySamePuzzle)

        val retried = vm.uiState.value
        assertEquals(original.values, retried.board.values)
        assertEquals(original.givens, retried.board.givens)
        assertEquals(0, retried.progress.mistakes)
        assertEquals(0, retried.progress.hintsUsed)
        assertEquals(GameStatus.RUNNING, retried.progress.status)
        assertNull(retried.progress.outcome)
    }

    @Test
    fun `retry after failed new game restores the last successful config and puzzle`() = runGameTest {
        val vm = newViewModel()
        val effects = mutableListOf<GameEffect>()
        collectEffects(vm, effects)
        vm.dispatch(
            GameEvent.NewGame(
                GameMode.FREE,
                BoardSpec.CLASSIC,
                Difficulty.EASY,
                seed = 42L,
            ),
        )
        runCurrent()
        val originalValues = vm.uiState.value.board.values

        vm.dispatch(GameEvent.NewGame(GameMode.FREE, BoardSpec.MINI, Difficulty.EXPERT))
        runCurrent()

        assertTrue(effects.any { it is GameEffect.NewGameFailed })
        vm.dispatch(GameEvent.RetrySamePuzzle)

        val retried = vm.uiState.value
        assertEquals(BoardSpec.CLASSIC, retried.config.spec)
        assertEquals(Difficulty.EASY, retried.config.difficulty)
        assertEquals(9, retried.board.size)
        assertEquals(originalValues, retried.board.values)
    }

    @Test
    fun `hints select unresolved cells and stop at the configured budget`() = runGameTest {
        val vm = newViewModel()
        val effects = mutableListOf<GameEffect>()
        collectEffects(vm, effects)
        startGame(vm)

        val initial = vm.uiState.value.board
        val firstEmpty = initial.values.indices.first { it !in initial.givens }
        vm.dispatch(GameEvent.RequestHint)
        assertEquals(initial.solution[firstEmpty], vm.uiState.value.board.values[firstEmpty])
        assertEquals(1, vm.uiState.value.progress.hintsUsed)
        assertEquals(0, vm.uiState.value.progress.mistakes)
        assertTrue(effects.contains(GameEffect.HintFilled(firstEmpty, initial.solution[firstEmpty])))

        vm.dispatch(GameEvent.RequestHint)
        val secondHint = effects.filterIsInstance<GameEffect.HintFilled>().last()
        assertTrue(secondHint.index != firstEmpty)
        assertEquals(initial.solution[secondHint.index], vm.uiState.value.board.values[secondHint.index])
        assertEquals(2, vm.uiState.value.progress.hintsUsed)

        val exhausted = vm.uiState.value
        vm.dispatch(GameEvent.RequestHint)
        assertEquals(exhausted, vm.uiState.value)
        assertTrue(effects.contains(GameEffect.ShowMessage("No hints left")))
    }

    @Test
    fun `hint on a correctly filled selected cell targets the first unresolved cell`() =
        runGameTest {
            val vm = newViewModel()
            val effects = mutableListOf<GameEffect>()
            collectEffects(vm, effects)
            startGame(vm)

            val board = vm.uiState.value.board
            val selected = board.values.indices.first { it !in board.givens }
            vm.dispatch(GameEvent.InputNumber(selected, board.solution[selected]))
            val firstUnresolved = vm.uiState.value.board.values.indices.first {
                it !in board.givens && it != selected
            }
            vm.dispatch(GameEvent.RequestHint)

            assertEquals(board.solution[firstUnresolved], vm.uiState.value.board.values[firstUnresolved])
            assertTrue(effects.contains(GameEffect.HintFilled(firstUnresolved, board.solution[firstUnresolved])))
            assertEquals(1, vm.uiState.value.progress.hintsUsed)
        }

    @Test
    fun `restart retains lives and hint budgets from the last request`() = runGameTest {
        val vm = newViewModel()
        startGame(vm, maxMistakes = 5, maxHints = 4)

        vm.dispatch(GameEvent.Restart)
        runCurrent()

        assertEquals(5, vm.uiState.value.config.maxMistakes)
        assertEquals(4, vm.uiState.value.config.maxHints)
    }

    // ---------------- 计时器 ----------------

    @Test
    fun `timer does not tick until the first move`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)

        advanceTimeBy(3_500)
        runCurrent()
        assertEquals(0, vm.uiState.value.progress.timerSeconds)
        assertFalse(vm.uiState.value.progress.timerStarted)

        // 选格不算首个操作。
        vm.dispatch(GameEvent.SelectCell(firstEmpty(vm)))
        advanceTimeBy(2_000)
        runCurrent()
        assertEquals(0, vm.uiState.value.progress.timerSeconds)
    }

    @Test
    fun `timer starts after the first note and stops while paused`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)

        vm.dispatch(GameEvent.ToggleNote(firstEmpty(vm), 1))
        assertTrue(vm.uiState.value.progress.timerStarted)
        advanceTimeBy(3_500)
        runCurrent()
        assertEquals(3, vm.uiState.value.progress.timerSeconds)

        vm.dispatch(GameEvent.TogglePause)
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(3, vm.uiState.value.progress.timerSeconds)
    }

    @Test
    fun `hint starts the timer`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        vm.dispatch(GameEvent.RequestHint)
        assertTrue(vm.uiState.value.progress.timerStarted)
    }

    @Test
    fun `restart resets the timer to not started`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        vm.dispatch(GameEvent.ToggleNote(firstEmpty(vm), 1))
        vm.dispatch(GameEvent.RetrySamePuzzle)
        assertFalse(vm.uiState.value.progress.timerStarted)
        assertEquals(0, vm.uiState.value.progress.timerSeconds)
    }

    private fun firstEmpty(vm: GameViewModel): Int {
        val board = vm.uiState.value.board
        return board.values.indices.first { it !in board.givens && board.values[it] == 0 }
    }

    // ---------------- 存档恢复 ----------------

    @Test
    fun `restore game lays the saved board without generating a new puzzle`() = runGameTest {
        val vm = newViewModel()
        val saved = savedState()

        vm.dispatch(GameEvent.RestoreGame(saved))

        // 不生成、不异步：状态立刻可用，盘面/笔记/计时/计数原样回来。
        assertEquals(saved.board, vm.uiState.value.board)
        assertEquals(GameStatus.RUNNING, vm.uiState.value.progress.status)
        assertEquals(saved.progress, vm.uiState.value.progress)
        assertEquals(187, vm.uiState.value.progress.timerSeconds)
        // 撤销历史不落盘，恢复后从空栈开始。
        assertFalse(vm.uiState.value.canUndo)
    }

    @Test
    fun `retry after restore resets to the original givens`() = runGameTest {
        val vm = newViewModel()
        // 存档里有玩家填写（含一个错数）：重开后都应清掉。
        val saved = savedState().let {
            it.copy(board = it.board.copy(values = it.board.values.toMutableList().apply { this[13] = 3; this[14] = 2 }))
        }
        vm.dispatch(GameEvent.RestoreGame(saved))

        vm.dispatch(GameEvent.RetrySamePuzzle)
        val board = vm.uiState.value.board
        board.values.indices.forEach { i ->
            val expected = if (i in saved.board.givens) saved.board.values[i] else 0
            assertEquals("cell $i", expected, board.values[i])
        }
    }

    @Test
    fun `restored started game keeps ticking from the saved time`() = runGameTest {
        val vm = newViewModel()
        vm.dispatch(GameEvent.RestoreGame(savedState()))

        advanceTimeBy(2_500)
        runCurrent()
        assertEquals(189, vm.uiState.value.progress.timerSeconds)
    }

    @Test
    fun `restored game without a first move waits for one before ticking`() = runGameTest {
        val vm = newViewModel()
        val untouched = savedState().let {
            it.copy(progress = it.progress.copy(timerSeconds = 0, timerStarted = false))
        }
        vm.dispatch(GameEvent.RestoreGame(untouched))

        advanceTimeBy(2_500)
        runCurrent()
        assertEquals(0, vm.uiState.value.progress.timerSeconds)

        vm.dispatch(GameEvent.InputNumber(12, 1))
        assertTrue(vm.uiState.value.progress.timerStarted)
        // 1Hz 节拍相位不变（t=2.5s 落子 → t=3s 首个滴答）。
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(1, vm.uiState.value.progress.timerSeconds)
    }

    @Test
    fun `restore game is ignored once a game already started`() = runGameTest {
        // 屏幕旋转后 ViewModel 仍存活：重复派发存档不能覆盖玩家当前进度。
        val vm = newViewModel()
        startGame(vm)
        val active = vm.uiState.value

        vm.dispatch(GameEvent.RestoreGame(savedState()))

        assertEquals(active, vm.uiState.value)
    }

    @Test
    fun `restored game can still restart with its own config`() = runGameTest {
        val vm = newViewModel()
        vm.dispatch(GameEvent.RestoreGame(savedState()))

        vm.dispatch(GameEvent.Restart)
        runCurrent()

        assertEquals(GameStatus.RUNNING, vm.uiState.value.progress.status)
        assertEquals(BoardSpec.MINI, vm.uiState.value.config.spec)
        // 重开是一局全新的对局：计时与错误数归零。
        assertEquals(0, vm.uiState.value.progress.timerSeconds)
        assertEquals(0, vm.uiState.value.progress.mistakes)
    }

    @Test
    fun `restore ignores a save that is already finished`() = runGameTest {
        val vm = newViewModel()
        val finished = savedState().let {
            it.copy(progress = it.progress.copy(status = GameStatus.FINISHED))
        }

        vm.dispatch(GameEvent.RestoreGame(finished))

        // 状态保持初始 IDLE，屏幕会按「没有存档」走正常开局。
        assertEquals(GameStatus.IDLE, vm.uiState.value.progress.status)
    }

    /** 一份 4x4 的进行中快照：0..11 给定，12 空且有笔记，已计时 187 秒。 */
    private fun savedState(): GameUiState {
        val solution = listOf(
            1, 2, 3, 4,
            3, 4, 1, 2,
            2, 1, 4, 3,
            4, 3, 2, 1,
        )
        val givens = (0..11).toSet()
        return GameUiState(
            config = GameConfig(
                mode = GameMode.FREE,
                spec = BoardSpec.MINI,
                difficulty = Difficulty.EASY,
                seed = 7L,
                maxMistakes = 3,
                maxHints = 2,
            ),
            board = BoardCells(
                size = 4,
                values = solution.mapIndexed { i, v -> if (i in givens) v else 0 },
                givens = givens,
                solution = solution,
                notes = mapOf(12 to setOf(2, 4)),
            ),
            selection = Selection(index = 12, inputMode = InputMode.NOTE),
            progress = GameProgress(
                status = GameStatus.RUNNING,
                mistakes = 1,
                timerSeconds = 187,
                hintsUsed = 1,
                timerStarted = true,
            ),
        )
    }

    @Test
    fun `gameplay events are ignored after finish`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)
        finishBySolving(vm)
        val finished = vm.uiState.value

        vm.dispatch(GameEvent.SelectCell(12))
        assertEquals(finished, vm.uiState.value)
        vm.dispatch(GameEvent.InputNumber(12, 1))
        assertEquals(finished, vm.uiState.value)
        vm.dispatch(GameEvent.ToggleNote(12, 1))
        assertEquals(finished, vm.uiState.value)
        vm.dispatch(GameEvent.Erase)
        assertEquals(finished, vm.uiState.value)
        vm.dispatch(GameEvent.RequestHint)
        assertEquals(finished, vm.uiState.value)
        vm.dispatch(GameEvent.RequestCheck)
        assertEquals(finished, vm.uiState.value)
    }

    @Test
    fun `undo reverts the last input and is ignored after finish`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)

        val board = vm.uiState.value.board
        val index = board.values.indices.first { it !in board.givens }
        val wrong = (1..board.size).first { it != board.solution[index] }
        vm.dispatch(GameEvent.InputNumber(index, wrong))
        assertTrue(vm.uiState.value.canUndo)

        vm.dispatch(GameEvent.Undo)
        assertEquals(0, vm.uiState.value.board.values[index])
        assertFalse(vm.uiState.value.canUndo)

        finishBySolving(vm)
        val finished = vm.uiState.value
        vm.dispatch(GameEvent.Undo)
        assertEquals(finished, vm.uiState.value)
    }

    @Test
    fun `granted rewarded hints refill the hint budget and can fill a cell`() = runGameTest {
        val vm = newViewModel()
        val effects = mutableListOf<GameEffect>()
        collectEffects(vm, effects)
        startGame(vm, maxHints = 1)

        // 用光仅有的一次提示。
        vm.dispatch(GameEvent.RequestHint)
        assertEquals(0, vm.uiState.value.hintsLeft)

        // 激励广告发奖：+1 提示，随后立即消耗填格（路由层的调用顺序）。
        vm.dispatch(GameEvent.GrantRewardedHints(1))
        assertEquals(1, vm.uiState.value.hintsLeft)
        assertEquals(1, vm.uiState.value.progress.hintRewardsUsed)
        vm.dispatch(GameEvent.RequestHint)
        val lastHint = effects.filterIsInstance<GameEffect.HintFilled>().last()
        assertEquals(
            vm.uiState.value.board.solution[lastHint.index],
            vm.uiState.value.board.values[lastHint.index],
        )
        assertEquals(0, vm.uiState.value.hintsLeft)
    }

    @Test
    fun `granted rewarded life revives a failed game back to running`() = runGameTest {
        val vm = newViewModel()
        val effects = mutableListOf<GameEffect>()
        collectEffects(vm, effects)
        startGame(vm, maxMistakes = 1)

        val board = vm.uiState.value.board
        val index = board.values.indices.first { it !in board.givens }
        val wrong = (1..board.size).first { it != board.solution[index] }
        vm.dispatch(GameEvent.InputNumber(index, wrong))
        assertEquals(GameStatus.FINISHED, vm.uiState.value.progress.status)
        assertEquals(GameOutcome.FAILED, vm.uiState.value.progress.outcome)

        vm.dispatch(GameEvent.GrantRewardedLives(1))

        assertEquals(GameStatus.RUNNING, vm.uiState.value.progress.status)
        assertNull(vm.uiState.value.progress.outcome)
        assertEquals(1, vm.uiState.value.livesLeft)
        assertEquals(1, vm.uiState.value.progress.lifeRewardsUsed)

        // 复活后再错一次（另一格）：正常判负终局。
        val board2 = vm.uiState.value.board
        val other = board2.values.indices.first { it !in board2.givens && it != index }
        val wrong2 = (1..board2.size).first { it != board2.solution[other] }
        vm.dispatch(GameEvent.InputNumber(other, wrong2))
        assertEquals(GameStatus.FINISHED, vm.uiState.value.progress.status)
        assertEquals(GameOutcome.FAILED, vm.uiState.value.progress.outcome)
    }

    @Test
    fun `correctly filled cell rejects input erase and keypad digits`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)

        val board = vm.uiState.value.board
        val index = board.values.indices.first { it !in board.givens }
        val answer = board.solution[index]
        val wrong = (1..board.size).first { it != answer }
        vm.dispatch(GameEvent.InputNumber(index, answer))
        val locked = vm.uiState.value
        assertEquals(index, locked.selection.index)

        vm.dispatch(GameEvent.InputNumber(index, wrong))
        assertEquals(locked, vm.uiState.value)
        vm.dispatch(GameEvent.InputNumber(index, 0))
        assertEquals(locked, vm.uiState.value)
        vm.dispatch(GameEvent.Erase)
        assertEquals(locked, vm.uiState.value)
        vm.dispatch(GameEvent.KeypadDigit(wrong))
        assertEquals(locked, vm.uiState.value)
        vm.dispatch(GameEvent.ToggleNoteMode)
        vm.dispatch(GameEvent.KeypadDigit(wrong))
        assertEquals(answer, vm.uiState.value.board.values[index])
        assertTrue(vm.uiState.value.board.notes[index].isNullOrEmpty())
        assertEquals(locked.history, vm.uiState.value.history)
        assertEquals(0, vm.uiState.value.progress.mistakes)
    }

    @Test
    fun `undo does not revert a correctly filled cell`() = runGameTest {
        val vm = newViewModel()
        startGame(vm)

        val board = vm.uiState.value.board
        val empties = board.values.indices.filter { it !in board.givens }
        val first = empties[0]
        val second = empties[1]
        val wrong = (1..board.size).first { it != board.solution[second] }
        vm.dispatch(GameEvent.InputNumber(first, board.solution[first]))
        vm.dispatch(GameEvent.InputNumber(second, wrong))

        vm.dispatch(GameEvent.Undo)
        assertEquals(0, vm.uiState.value.board.values[second])
        assertEquals(board.solution[first], vm.uiState.value.board.values[first])

        vm.dispatch(GameEvent.Undo)
        assertEquals(board.solution[first], vm.uiState.value.board.values[first])
        assertFalse(vm.uiState.value.canUndo)
    }
}
