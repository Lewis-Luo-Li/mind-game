package com.idroid.stuido.mind_game.feature.game.analytics

import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.ads.RewardKind
import java.time.LocalDate

/** 记录全部调用的假埋点，供单测断言。 */
class FakeAnalyticsTracker : AnalyticsTracker {
    data class Call(val name: String, val params: Map<String, Any?>)

    val calls = mutableListOf<Call>()

    fun named(name: String): List<Call> = calls.filter { it.name == name }

    private fun record(name: String, vararg params: Pair<String, Any?>) {
        calls += Call(name, params.toMap())
    }

    override fun modeSelected(mode: GameMode, level: Int?, puzzleDay: LocalDate?, source: PlaySource) =
        record("modeSelected", "mode" to mode, "level" to level, "puzzleDay" to puzzleDay, "source" to source)

    override fun gameStarted(
        gameId: Long,
        mode: GameMode,
        difficulty: Difficulty,
        level: Int?,
        puzzleDay: LocalDate?,
        holes: Int,
        resumed: Boolean,
    ) = record(
        "gameStarted",
        "gameId" to gameId,
        "mode" to mode,
        "difficulty" to difficulty,
        "level" to level,
        "puzzleDay" to puzzleDay,
        "holes" to holes,
        "resumed" to resumed,
    )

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
    ) = record(
        "gameCompleted",
        "gameId" to gameId,
        "outcome" to outcome,
        "durationSec" to durationSec,
        "mistakes" to mistakes,
        "hintsUsed" to hintsUsed,
        "bonusHints" to bonusHints,
        "bonusLives" to bonusLives,
        "hintRewardsUsed" to hintRewardsUsed,
        "lifeRewardsUsed" to lifeRewardsUsed,
        "level" to level,
        "difficulty" to difficulty,
        "firstFinish" to firstFinish,
    )

    override fun gameAbandoned(gameId: Long, elapsedSec: Int, mistakes: Int, hintsUsed: Int) = record(
        "gameAbandoned",
        "gameId" to gameId,
        "elapsedSec" to elapsedSec,
        "mistakes" to mistakes,
        "hintsUsed" to hintsUsed,
    )

    override fun hintUsed(gameId: Long, hintsUsedSoFar: Int, fromReward: Boolean) =
        record("hintUsed", "gameId" to gameId, "hintsUsedSoFar" to hintsUsedSoFar, "fromReward" to fromReward)

    override fun rewardedAdPrompted(kind: RewardKind, gameId: Long, mode: GameMode) =
        record("rewardedAdPrompted", "kind" to kind, "gameId" to gameId, "mode" to mode)

    override fun rewardedAdCompleted(kind: RewardKind, gameId: Long, mode: GameMode, level: Int?) =
        record("rewardedAdCompleted", "kind" to kind, "gameId" to gameId, "mode" to mode, "level" to level)

    override fun rewardedAdUnavailable(kind: RewardKind, gameId: Long) =
        record("rewardedAdUnavailable", "kind" to kind, "gameId" to gameId)

    override fun interstitialShown(gamesSinceLast: Int, mode: GameMode) =
        record("interstitialShown", "gamesSinceLast" to gamesSinceLast, "mode" to mode)

    override fun bannerClicked(screen: String) = record("bannerClicked", "screen" to screen)

    override fun puzzleGenerated(spec: BoardSpec, difficulty: Difficulty, genTimeMs: Long) =
        record("puzzleGenerated", "spec" to spec, "difficulty" to difficulty, "genTimeMs" to genTimeMs)

    override fun setUserProperty(name: String, value: String?) =
        record("setUserProperty", "name" to name, "value" to value)
}
