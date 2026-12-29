package com.idroid.stuido.mind_game.feature.game.analytics

import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.ads.RewardKind
import com.idroid.stuido.mind_game.feature.game.mvi.GameEvent
import com.idroid.stuido.mind_game.feature.game.mvi.GameViewModel
import kotlinx.coroutines.flow.first
import java.time.LocalDate

/** 单局埋点：读取 [vm] 的最新状态并上报，不依赖 Compose，便于单测。 */
internal class GameSessionAnalytics(
    private val tracker: AnalyticsTracker,
    private val gameId: Long,
    private val puzzleDay: LocalDate?,
    private val vm: GameViewModel,
) {
    /** 出题是异步的：等盘面就绪后再上报；生成失败则不会上报。 */
    suspend fun startedWhenReady(resumed: Boolean) {
        val state = vm.uiState.first { it.progress.status != GameStatus.IDLE }
        tracker.gameStarted(
            gameId = gameId,
            mode = state.config.mode,
            difficulty = state.config.difficulty,
            level = state.config.level,
            puzzleDay = puzzleDay,
            holes = state.board.totalCells - state.board.givens.size,
            resumed = resumed,
        )
    }

    fun completed(outcome: GameOutcome, firstFinish: Boolean) {
        val state = vm.uiState.value
        val progress = state.progress
        tracker.gameCompleted(
            gameId = gameId,
            outcome = outcome,
            durationSec = progress.timerSeconds,
            mistakes = progress.mistakes,
            hintsUsed = progress.hintsUsed,
            bonusHints = progress.bonusHints,
            bonusLives = progress.bonusLives,
            hintRewardsUsed = progress.hintRewardsUsed,
            lifeRewardsUsed = progress.lifeRewardsUsed,
            level = state.config.level,
            difficulty = state.config.difficulty,
            firstFinish = firstFinish,
        )
    }

    /** 仅未完成（进行中 / 暂停）的对局退出才算放弃。 */
    fun exited() {
        val progress = vm.uiState.value.progress
        if (progress.status != GameStatus.RUNNING && progress.status != GameStatus.PAUSED) return
        tracker.gameAbandoned(gameId, progress.timerSeconds, progress.mistakes, progress.hintsUsed)
    }

    /** 派发事件；提示真正生效（hintsUsed 增加）时才上报 hint_used。 */
    fun dispatch(event: GameEvent, fromReward: Boolean = false) {
        val hintsBefore = vm.uiState.value.progress.hintsUsed
        vm.dispatch(event)
        if (event != GameEvent.RequestHint) return
        val hintsAfter = vm.uiState.value.progress.hintsUsed
        if (hintsAfter > hintsBefore) tracker.hintUsed(gameId, hintsAfter, fromReward)
    }

    fun adPrompted(kind: RewardKind) =
        tracker.rewardedAdPrompted(kind, gameId, vm.uiState.value.config.mode)

    fun adCompleted(kind: RewardKind) {
        val config = vm.uiState.value.config
        tracker.rewardedAdCompleted(kind, gameId, config.mode, config.level)
    }

    fun adUnavailable(kind: RewardKind) = tracker.rewardedAdUnavailable(kind, gameId)
}
