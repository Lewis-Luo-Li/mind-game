package com.idroid.stuido.mind_game.analytics

import android.content.Context
import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics
import com.idroid.stuido.mind_game.BuildConfig
import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.core.logic.config.GameRemoteConfig
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.ads.RewardKind
import com.idroid.stuido.mind_game.feature.game.analytics.AnalyticsTracker
import com.idroid.stuido.mind_game.feature.game.analytics.PlaySource
import java.time.LocalDate

/** [AnalyticsTracker] 的 Firebase 实现；每个事件都附带 app_version 与 ads_enabled。 */
class FirebaseAnalyticsTracker internal constructor(
    private val adsEnabled: Boolean,
    private val appVersion: String,
    private val sendEvent: (name: String, params: Map<String, Any>) -> Unit,
    private val sendUserProperty: (name: String, value: String?) -> Unit,
) : AnalyticsTracker {

    private constructor(firebase: FirebaseAnalytics, config: GameRemoteConfig) : this(
        adsEnabled = config.ads.enabled,
        appVersion = BuildConfig.VERSION_NAME,
        sendEvent = { name, params -> firebase.logEvent(name, params.toBundle()) },
        sendUserProperty = firebase::setUserProperty,
    )

    constructor(context: Context, config: GameRemoteConfig) :
        this(FirebaseAnalytics.getInstance(context.applicationContext), config)

    override fun modeSelected(mode: GameMode, level: Int?, puzzleDay: LocalDate?, source: PlaySource) = log(
        "mode_selected",
        "mode" to mode,
        "level" to level,
        "puzzle_day" to puzzleDay,
        "source" to source,
    )

    override fun gameStarted(
        gameId: Long,
        mode: GameMode,
        difficulty: Difficulty,
        level: Int?,
        puzzleDay: LocalDate?,
        holes: Int,
        resumed: Boolean,
    ) = log(
        "game_started",
        "game_id" to gameId,
        "mode" to mode,
        "difficulty" to difficulty,
        "level" to level,
        "puzzle_day" to puzzleDay,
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
    ) = log(
        "game_completed",
        "game_id" to gameId,
        "outcome" to outcome,
        "duration_sec" to durationSec,
        "mistakes" to mistakes,
        "hints_used" to hintsUsed,
        "bonus_hints" to bonusHints,
        "bonus_lives" to bonusLives,
        "hint_rewards_used" to hintRewardsUsed,
        "life_rewards_used" to lifeRewardsUsed,
        "level" to level,
        "difficulty" to difficulty,
        "first_finish" to firstFinish,
    )

    override fun gameAbandoned(gameId: Long, elapsedSec: Int, mistakes: Int, hintsUsed: Int) = log(
        "game_abandoned",
        "game_id" to gameId,
        "elapsed_sec" to elapsedSec,
        "mistakes" to mistakes,
        "hints_used" to hintsUsed,
    )

    override fun hintUsed(gameId: Long, hintsUsedSoFar: Int, fromReward: Boolean) = log(
        "hint_used",
        "game_id" to gameId,
        "hints_used_so_far" to hintsUsedSoFar,
        "from_reward" to fromReward,
    )

    override fun rewardedAdPrompted(kind: RewardKind, gameId: Long, mode: GameMode) = log(
        "rewarded_ad_prompted",
        "kind" to kind,
        "game_id" to gameId,
        "mode" to mode,
    )

    override fun rewardedAdCompleted(kind: RewardKind, gameId: Long, mode: GameMode, level: Int?) = log(
        "rewarded_ad_completed",
        "kind" to kind,
        "game_id" to gameId,
        "mode" to mode,
        "level" to level,
    )

    override fun rewardedAdUnavailable(kind: RewardKind, gameId: Long) = log(
        "rewarded_ad_unavailable",
        "kind" to kind,
        "game_id" to gameId,
    )

    override fun interstitialShown(gamesSinceLast: Int, mode: GameMode) = log(
        "interstitial_shown",
        "games_since_last" to gamesSinceLast,
        "mode" to mode,
    )

    override fun bannerClicked(screen: String) = log("banner_clicked", "screen" to screen)

    override fun puzzleGenerated(spec: BoardSpec, difficulty: Difficulty, genTimeMs: Long) = log(
        "puzzle_generated",
        "spec" to spec,
        "difficulty" to difficulty,
        "gen_time_ms" to genTimeMs,
    )

    override fun setUserProperty(name: String, value: String?) = sendUserProperty(name, value)

    private fun log(name: String, vararg params: Pair<String, Any?>) {
        val merged = buildMap {
            put("app_version", appVersion)
            put("ads_enabled", adsEnabled.toParam())
            params.forEach { (key, value) -> value?.let { put(key, it.toParam()) } }
        }
        sendEvent(name, merged)
    }
}

/** Firebase 参数只支持 String / Long / Double：布尔转 0/1，枚举转小写名。 */
private fun Any.toParam(): Any = when (this) {
    is Boolean -> if (this) 1L else 0L
    is Int -> toLong()
    is Long -> this
    is Enum<*> -> name.lowercase()
    else -> toString()
}

private fun Map<String, Any>.toBundle(): Bundle = Bundle().also { bundle ->
    forEach { (key, value) ->
        if (value is Long) bundle.putLong(key, value) else bundle.putString(key, value.toString())
    }
}
