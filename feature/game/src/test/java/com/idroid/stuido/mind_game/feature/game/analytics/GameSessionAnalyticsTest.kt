package com.idroid.stuido.mind_game.feature.game.analytics

import androidx.lifecycle.viewModelScope
import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.engine.GameFactory
import com.idroid.stuido.mind_game.feature.game.mvi.GameEffect
import com.idroid.stuido.mind_game.feature.game.mvi.GameEvent
import com.idroid.stuido.mind_game.feature.game.mvi.GameViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class GameSessionAnalyticsTest {

    private val testDispatcher = StandardTestDispatcher()
    private val tracker = FakeAnalyticsTracker()
    private lateinit var vm: GameViewModel
    private lateinit var session: GameSessionAnalytics

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        vm = GameViewModel(
            gameFactory = GameFactory(onGenerated = tracker::puzzleGenerated),
            generationDispatcher = testDispatcher,
        )
        session = GameSessionAnalytics(tracker, GAME_ID, puzzleDay = null, vm = vm)
    }

    @After
    fun tearDown() {
        vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun runGameTest(block: suspend TestScope.() -> Unit) = runTest(testDispatcher) {
        // 与 GameScreenRoute 一致：每个终局效果上报一次，同一局实例只有首次为 firstFinish。
        val finished = mutableSetOf<Int>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.effect.collect { effect ->
                when (effect) {
                    is GameEffect.PuzzleCompleted ->
                        session.completed(GameOutcome.SOLVED, finished.add(effect.gameInstance))
                    is GameEffect.GameOver ->
                        session.completed(GameOutcome.FAILED, finished.add(effect.gameInstance))
                    else -> Unit
                }
            }
        }
        try {
            block()
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    private fun TestScope.startGame(maxMistakes: Int = 3, maxHints: Int = 2) {
        vm.dispatch(
            GameEvent.NewGame(
                GameMode.LADDER,
                BoardSpec.MINI,
                Difficulty.EASY,
                seed = 42L,
                maxMistakes = maxMistakes,
                maxHints = maxHints,
                level = 7,
            ),
        )
        runCurrent()
        assertEquals(GameStatus.RUNNING, vm.uiState.value.progress.status)
    }

    private fun emptyCells(): List<Int> =
        vm.uiState.value.board.values.indices.filter { vm.uiState.value.board.values[it] == 0 }

    private fun solve() {
        val solution = vm.uiState.value.board.solution
        emptyCells().forEach { session.dispatch(GameEvent.InputNumber(it, solution[it])) }
    }

    private fun makeMistake() {
        val board = vm.uiState.value.board
        val index = board.values.indices.first { it !in board.givens && board.values[it] != board.solution[it] }
        val wrong = (1..board.size).first { it != board.solution[index] && it != board.values[index] }
        session.dispatch(GameEvent.InputNumber(index, wrong))
    }

    @Test
    fun `game started waits for the generated board`() = runGameTest {
        backgroundScope.launch { session.startedWhenReady(resumed = false) }
        runCurrent()
        assertTrue(tracker.named("gameStarted").isEmpty())

        startGame()

        val params = tracker.named("gameStarted").single().params
        assertEquals(GAME_ID, params["gameId"])
        assertEquals(GameMode.LADDER, params["mode"])
        assertEquals(7, params["level"])
        assertEquals(emptyCells().size, params["holes"])
        assertEquals(false, params["resumed"])
        assertEquals(1, tracker.named("puzzleGenerated").size)
    }

    @Test
    fun `solving reports game completed exactly once and exit is not abandoned`() = runGameTest {
        startGame()
        makeMistake()
        solve()
        // 错填的格子仍待修正。
        val board = vm.uiState.value.board
        board.values.indices.filter { board.values[it] != board.solution[it] }
            .forEach { session.dispatch(GameEvent.InputNumber(it, board.solution[it])) }
        runCurrent()
        session.exited()

        val params = tracker.named("gameCompleted").single().params
        assertEquals(GameOutcome.SOLVED, params["outcome"])
        assertEquals(1, params["mistakes"])
        assertEquals(true, params["firstFinish"])
        assertTrue(tracker.named("gameAbandoned").isEmpty())
    }

    @Test
    fun `finishing again after a revive is reported as a non-first finish`() = runGameTest {
        startGame(maxMistakes = 1)
        makeMistake()
        runCurrent()
        assertEquals(1, tracker.named("gameCompleted").size)

        session.dispatch(GameEvent.GrantRewardedLives(1))
        makeMistake()
        runCurrent()

        val finishes = tracker.named("gameCompleted").map { it.params }
        assertEquals(listOf(GameOutcome.FAILED, GameOutcome.FAILED), finishes.map { it["outcome"] })
        assertEquals(listOf(true, false), finishes.map { it["firstFinish"] })
        assertEquals(listOf(0, 1), finishes.map { it["bonusLives"] })
        session.exited()
        assertTrue(tracker.named("gameAbandoned").isEmpty())
    }

    @Test
    fun `exit while running or paused is abandoned`() = runGameTest {
        startGame()
        session.exited()
        vm.dispatch(GameEvent.TogglePause)
        assertEquals(GameStatus.PAUSED, vm.uiState.value.progress.status)
        session.exited()

        assertEquals(2, tracker.named("gameAbandoned").size)
        assertTrue(tracker.named("gameCompleted").isEmpty())
    }

    @Test
    fun `exit before the board is ready is not abandoned`() = runGameTest {
        session.exited()
        assertTrue(tracker.calls.isEmpty())
    }

    @Test
    fun `hint used is reported only when a hint is consumed`() = runGameTest {
        startGame(maxHints = 1)
        session.dispatch(GameEvent.RequestHint)
        session.dispatch(GameEvent.RequestHint)
        session.dispatch(GameEvent.GrantRewardedHints(1))
        session.dispatch(GameEvent.RequestHint, fromReward = true)

        val hints = tracker.named("hintUsed").map { it.params["hintsUsedSoFar"] to it.params["fromReward"] }
        assertEquals(listOf<Pair<Any?, Any?>>(1 to false, 2 to true), hints)
    }

    private companion object {
        const val GAME_ID = 11L
    }
}
