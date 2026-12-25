package com.idroid.stuido.mind_game.feature.game.analytics

import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.ads.RewardKind
import java.time.LocalDate

/** 开局入口，对应 mode_selected 的 source。 */
enum class PlaySource {
    DAILY,
    LADDER,
    CONTINUE,
}

/**
 * 埋点抽象层：游戏模块只面向本接口，不 import 任何 Firebase 类型（实现位于 :app）。
 * 预览 / 单测使用 [NOOP]。[puzzleGenerated] 会在生成线程回调，实现必须线程安全。
 */
interface AnalyticsTracker {
    fun modeSelected(mode: GameMode, level: Int?, puzzleDay: LocalDate?, source: PlaySource)

    fun gameStarted(
        gameId: Long,
        mode: GameMode,
        difficulty: Difficulty,
        level: Int?,
        puzzleDay: LocalDate?,
        holes: Int,
        resumed: Boolean,
    )

    fun gameCompleted(
        gameId: Long,
        outcome: GameOutcome,
        durationSec: Int,
        mistakes: Int,
        hintsUsed: Int,
        bonusHints: Int,
        bonusLives: Int,
        hintRewardsUsed: Int,
        lifeRewardsUsed: Int,
        level: Int?,
        difficulty: Difficulty,
        firstFinish: Boolean,
    )

    fun gameAbandoned(gameId: Long, elapsedSec: Int, mistakes: Int, hintsUsed: Int)

    fun hintUsed(gameId: Long, hintsUsedSoFar: Int, fromReward: Boolean)

    fun rewardedAdPrompted(kind: RewardKind, gameId: Long, mode: GameMode)

    fun rewardedAdCompleted(kind: RewardKind, gameId: Long, mode: GameMode, level: Int?)

    fun rewardedAdUnavailable(kind: RewardKind, gameId: Long)

    fun interstitialShown(gamesSinceLast: Int, mode: GameMode)

    fun bannerClicked(screen: String)

    fun puzzleGenerated(spec: BoardSpec, difficulty: Difficulty, genTimeMs: Long)

    fun setUserProperty(name: String, value: String?)

    companion object {
        val NOOP: AnalyticsTracker = object : AnalyticsTracker {
            override fun modeSelected(mode: GameMode, level: Int?, puzzleDay: LocalDate?, source: PlaySource) = Unit

            override fun gameStarted(
                gameId: Long,
                mode: GameMode,
                difficulty: Difficulty,
                level: Int?,
                puzzleDay: LocalDate?,
                holes: Int,
                resumed: Boolean,
            ) = Unit

            override fun gameCompleted(
                gameId: Long,
                outcome: GameOutcome,
                durationSec: Int,
                mistakes: Int,
                hintsUsed: Int,
                bonusHints: Int,
                bonusLives: Int,
                hintRewardsUsed: Int,
                lifeRewardsUsed: Int,
                level: Int?,
                difficulty: Difficulty,
                firstFinish: Boolean,
            ) = Unit

            override fun gameAbandoned(gameId: Long, elapsedSec: Int, mistakes: Int, hintsUsed: Int) = Unit
            override fun hintUsed(gameId: Long, hintsUsedSoFar: Int, fromReward: Boolean) = Unit
            override fun rewardedAdPrompted(kind: RewardKind, gameId: Long, mode: GameMode) = Unit
            override fun rewardedAdCompleted(kind: RewardKind, gameId: Long, mode: GameMode, level: Int?) = Unit
            override fun rewardedAdUnavailable(kind: RewardKind, gameId: Long) = Unit
            override fun interstitialShown(gamesSinceLast: Int, mode: GameMode) = Unit
            override fun bannerClicked(screen: String) = Unit
            override fun puzzleGenerated(spec: BoardSpec, difficulty: Difficulty, genTimeMs: Long) = Unit
            override fun setUserProperty(name: String, value: String?) = Unit
        }
    }
}
