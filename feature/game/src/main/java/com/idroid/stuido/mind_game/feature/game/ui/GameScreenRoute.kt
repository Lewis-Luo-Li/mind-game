package com.idroid.stuido.mind_game.feature.game.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.core.logic.config.DifficultyConfig
import com.idroid.stuido.mind_game.core.logic.config.RewardsSection
import com.idroid.stuido.mind_game.core.logic.generator.SudokuGenerator
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.R
import com.idroid.stuido.mind_game.feature.game.ads.BannerAdSlot
import com.idroid.stuido.mind_game.feature.game.ads.FakeRewardedAdController
import com.idroid.stuido.mind_game.feature.game.ads.RewardKind
import com.idroid.stuido.mind_game.feature.game.ads.RewardedAdController
import com.idroid.stuido.mind_game.feature.game.analytics.AnalyticsTracker
import com.idroid.stuido.mind_game.feature.game.analytics.GameSessionAnalytics
import com.idroid.stuido.mind_game.feature.game.mvi.GameEffect
import com.idroid.stuido.mind_game.feature.game.mvi.GameEvent
import com.idroid.stuido.mind_game.feature.game.mvi.GameUiState
import com.idroid.stuido.mind_game.feature.game.mvi.GameViewModel
import com.idroid.stuido.mind_game.feature.game.engine.GameFactory
import com.idroid.stuido.mind_game.feature.game.persistence.shouldPersist
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.launch

/** 终局面板出现到触发插页广告判定之间的小延迟，让玩家先看到结算结果。 */
private const val FINISH_CALLBACK_DELAY_MS = 1_200L

/**
 * App 壳（MainActivity/SudokuApp）引用的 VM 绑定路由：在 Compose 内创建/持有
 * [GameViewModel]，收集 State 并转发事件到纯展示的 [GameScreen]。
 *
 * @param sessionKey 由宿主每次开局传入的唯一值，用作该屏 ViewModel 的 key，
 *                   保证不同对局（不同 spec/difficulty/seed 或反复重开）永远各自
 *                   持有一个全新 ViewModel，互不复用旧盘面。
 * @param rewards    本局生效的奖励规则（extra_hint / extra_life），开局即固化。
 * @param rewardedAds 激励广告控制器；ads.enabled=false 时宿主传
 *                    [FakeRewardedAdController]（点按直接发奖）。
 * @param bannerAd   底部横幅插槽；null = 广告关闭，不预留高度。
 * @param onGameFinished 每次对局到达终局态（SOLVED/FAILED）回调给宿主，
 *                       用于插页广告频控与展示。[firstFinish] 标记同一局实例
 *                       首次到达终局（激励复活后再次终局时为 false）——频控局数
 *                       只在首次时计入，避免一局复活多次被算作多局。
 * @param analytics  埋点上报；默认 NOOP，预览/测试无需接线。
 * @param gameId     埋点用的对局 id（宿主的 PlayRequest.analyticsId）。
 * @param puzzleDay  每日挑战所属期，仅用于埋点。
 */
@Composable
fun GameScreenRoute(
    onExit: () -> Unit,
    onOpenSettings: (() -> Unit)? = null,
    mode: GameMode = GameMode.FREE,
    spec: BoardSpec = BoardSpec.CLASSIC,
    difficulty: Difficulty = Difficulty.EASY,
    seed: Long? = null,
    difficultyConfig: DifficultyConfig = DifficultyConfig.default(),
    maxMistakes: Int = 3,
    maxHints: Int = 3,
    rewards: RewardsSection = RewardsSection(),
    rewardedAds: RewardedAdController = FakeRewardedAdController(),
    bannerAd: BannerAdSlot? = null,
    onGameFinished: (outcome: GameOutcome, firstFinish: Boolean) -> Unit = { _, _ -> },
    sessionKey: String = "default-session",
    level: Int? = null,
    onNextLevel: (() -> Unit)? = null,
    nextDailyAt: Instant? = null,
    onOutcome: (outcome: GameOutcome) -> Unit = {},
    /** 上次未完成的对局存档；非 null 时以恢复代替开局（仅在该 VM 尚未开局时生效）。 */
    restore: GameUiState? = null,
    /** 状态变化时的落盘回调。本模块不接触 Context，存储由宿主决定。 */
    onPersist: (GameUiState) -> Unit = {},
    analytics: AnalyticsTracker = AnalyticsTracker.NOOP,
    gameId: Long = 0L,
    puzzleDay: LocalDate? = null,
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val vm: GameViewModel = viewModel(key = sessionKey) {
        GameViewModel(
            gameFactory = GameFactory(
                generator = SudokuGenerator(maxRetry = difficultyConfig.maxRetry),
                difficultyConfig = difficultyConfig,
                onGenerated = analytics::puzzleGenerated,
            ),
        )
    }
    val state by vm.uiState.collectAsState()
    val sessionAnalytics = remember(vm, analytics, gameId, puzzleDay) {
        GameSessionAnalytics(analytics, gameId, puzzleDay, vm)
    }

    // 同一局实例的终局只计一次局数：复活后再次到达终局不再重复计数。
    // 以 vm 为 key——新会话（新 ViewModel、gameInstance 归 1）重新计数。
    var countedGameInstance by remember(vm) { mutableStateOf(-1) }
    fun firstFinishOfInstance(instance: Int): Boolean {
        if (instance == countedGameInstance) return false
        countedGameInstance = instance
        return true
    }

    // 首次进入（本会话挂载）自动开局；后续由 Restart / FinishPanel 驱动。
    //
    // 必须判 IDLE：屏幕旋转会重建组合（LaunchedEffect(vm) 重新执行），而 ViewModel
    // 存活且状态已是 RUNNING/PAUSED/FINISHED —— 无条件开局会把玩家进度重新洗掉。
    LaunchedEffect(vm) {
        if (vm.uiState.value.progress.status != GameStatus.IDLE) return@LaunchedEffect
        val saved = restore
        if (saved != null) {
            vm.dispatch(GameEvent.RestoreGame(saved))
        } else {
            vm.dispatch(GameEvent.NewGame(mode, spec, difficulty, seed, maxMistakes, maxHints, rewards, level))
        }
        sessionAnalytics.startedWhenReady(resumed = saved != null)
    }

    // 落盘：非计时变化立刻写，纯计时变化每 TIMER_SAVE_INTERVAL_SECONDS 补一次。
    LaunchedEffect(vm) {
        var lastSaved: GameUiState? = null
        vm.uiState.collect { state ->
            if (shouldPersist(lastSaved, state)) {
                lastSaved = state
                onPersist(state)
            }
        }
    }

    LaunchedEffect(vm) {
        vm.effect.collect { effect ->
            when (effect) {
                // 提示条另起协程：showSnackbar 会挂起，不能阻塞后续终局效果（进度落盘）。
                is GameEffect.ShowMessage -> launch { snackbarHostState.showSnackbar(effect.message) }
                is GameEffect.NewGameFailed -> launch { snackbarHostState.showSnackbar(effect.reason) }
                is GameEffect.HintFilled -> launch {
                    snackbarHostState.showSnackbar(context.getString(R.string.hint_filled, effect.value))
                }
                // 终局：先让玩家看到结算面板，再交给宿主做插页广告频控判定。
                is GameEffect.PuzzleCompleted -> {
                    val firstFinish = firstFinishOfInstance(effect.gameInstance)
                    // 延迟前上报：延迟内玩家可能重开（进度清零）或离开本屏（协程取消）。
                    sessionAnalytics.completed(GameOutcome.SOLVED, firstFinish)
                    // 进度立即落盘：玩家可能在延迟内点「下一关」离开本屏。
                    onOutcome(GameOutcome.SOLVED)
                    delay(FINISH_CALLBACK_DELAY_MS)
                    onGameFinished(GameOutcome.SOLVED, firstFinish)
                }
                is GameEffect.GameOver -> {
                    val firstFinish = firstFinishOfInstance(effect.gameInstance)
                    sessionAnalytics.completed(GameOutcome.FAILED, firstFinish)
                    onOutcome(GameOutcome.FAILED)
                    onGameFinished(GameOutcome.FAILED, firstFinish)
                }
            }
        }
    }

    /** 广告不可用/未完成时提示，按钮保持可再次点击。 */
    val adUnavailable: () -> Unit = {
        scope.launch {
            snackbarHostState.showSnackbar(context.getString(R.string.reward_ad_unavailable))
        }
    }

    GameScreen(
        state = state,
        dispatch = { sessionAnalytics.dispatch(it) },
        // 退出前补存一次：计时落盘有节流，否则「继续」时会丢掉最后几秒。
        onExit = {
            val current = vm.uiState.value
            if (shouldPersist(null, current)) onPersist(current)
            sessionAnalytics.exited()
            onExit()
        },
        onOpenSettings = onOpenSettings,
        snackbarHostState = snackbarHostState,
        onHintAd = {
            sessionAnalytics.adPrompted(RewardKind.EXTRA_HINT)
            rewardedAds.show(
                context = context,
                kind = RewardKind.EXTRA_HINT,
                onReward = {
                    sessionAnalytics.adCompleted(RewardKind.EXTRA_HINT)
                    // 先入账奖励配额，再立即消耗一次提示填格（设计文档 §4）。
                    vm.dispatch(GameEvent.GrantRewardedHints(state.config.rewards.extraHint.amount))
                    sessionAnalytics.dispatch(GameEvent.RequestHint, fromReward = true)
                },
                onUnavailable = {
                    sessionAnalytics.adUnavailable(RewardKind.EXTRA_HINT)
                    adUnavailable()
                },
            )
        },
        onLifeAd = {
            sessionAnalytics.adPrompted(RewardKind.EXTRA_LIFE)
            rewardedAds.show(
                context = context,
                kind = RewardKind.EXTRA_LIFE,
                onReward = {
                    sessionAnalytics.adCompleted(RewardKind.EXTRA_LIFE)
                    vm.dispatch(GameEvent.GrantRewardedLives(state.config.rewards.extraLife.amount))
                },
                onUnavailable = {
                    sessionAnalytics.adUnavailable(RewardKind.EXTRA_LIFE)
                    adUnavailable()
                },
            )
        },
        bannerAd = bannerAd,
        // 每次开局（NewGame/Restart/RetrySamePuzzle）gameInstance 递增 → 横幅重载。
        bannerReloadKey = "$sessionKey-${state.progress.gameInstance}",
        onNextLevel = onNextLevel,
        nextDailyAt = nextDailyAt,
    )
}
