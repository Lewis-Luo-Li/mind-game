package com.idroid.stuido.mind_game.sudoku

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import com.idroid.stuido.mind_game.ads.AdMobInterstitialController
import com.idroid.stuido.mind_game.ads.AdMobRewardedAdController
import com.idroid.stuido.mind_game.ads.adMobBannerSlot
import com.idroid.stuido.mind_game.analytics.FirebaseAnalyticsTracker
import com.idroid.stuido.mind_game.config.GameConfigRepository
import com.idroid.stuido.mind_game.core.logic.config.DifficultyConfig
import com.idroid.stuido.mind_game.core.logic.config.GameRemoteConfig
import com.idroid.stuido.mind_game.core.logic.mode.DailySchedule
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.ads.FakeRewardedAdController
import com.idroid.stuido.mind_game.feature.game.ads.InterstitialController
import com.idroid.stuido.mind_game.feature.game.ads.InterstitialFrequencyGate
import com.idroid.stuido.mind_game.feature.game.analytics.PlaySource
import com.idroid.stuido.mind_game.feature.game.ui.GameScreenRoute
import com.idroid.stuido.mind_game.feature.game.persistence.toRestore
import com.idroid.stuido.mind_game.feature.game.persistence.toSavedGame
import com.idroid.stuido.mind_game.main.model.GameId
import com.idroid.stuido.mind_game.main.model.gameCatalog
import com.idroid.stuido.mind_game.main.page.MainScreen
import java.time.Instant

/**
 * 页内导航目标（非对局态）。
 *
 * 用 `sealed interface` 而非 `enum`，是为了携带数据、并让结构天然映射到未来的
 * Nav 路由（每个子类型 ≈ 一条 route）。迁移到 navigation-compose 时替换代价很低。
 */
private sealed interface Dest {
    data object Games : Dest
    data object Settings : Dest
    data class GameDetail(val game: GameId) : Dest
}

/** 把 [Dest] 转为可 `rememberSaveable` 保存的稳定字符串。 */
private fun Dest.encode(): String = when (this) {
    Dest.Games -> "games"
    Dest.Settings -> "settings"
    is Dest.GameDetail -> "game:${game.name}"
}

private fun decodeDest(value: String): Dest = when {
    value == "settings" -> Dest.Settings
    value.startsWith("game:") ->
        Dest.GameDetail(GameId.valueOf(value.removePrefix("game:")))
    else -> Dest.Games
}

/**
 * 应用内导航宿主。极轻量，纯 Compose 状态机在「主菜单 / 游戏详情 / 设置 / 游玩屏」间切换，
 * 暂不引入 Nav 库。
 *
 * 采用 **返回栈列表**（`List<Dest>`）而非单个当前目标：
 *  - `navigate(to)` ≈ 压栈，`pop()` ≈ 出栈 —— 与 `NavController` 语义一一对应；
 *  - 配合 [BackHandler] 响应系统返回键，行为与 Nav 的默认返回一致，
 *    未来迁移到 navigation-compose 时行为不漂移。
 *
 * @param themePrefs 由 [MindgameRoot] 注入；设置页读写它即可即时换肤。
 */
@Composable
fun MindGameApp(themePrefs: ThemePrefs) {
    val context = LocalContext.current
    val gameConfig = remember { GameConfigRepository.fromAssets(context).config }
    val difficultyConfig = remember(gameConfig) { gameConfig.toDifficultyConfig() }
    val analytics = remember { FirebaseAnalyticsTracker(context, gameConfig) }

    // 广告装配：ads.enabled 总开关由 bundled config 驱动。
    // 关闭时横幅不渲染、插页走 NOOP，但激励入口仍在（Fake 直接发奖——设计约定
    // “rewards on + ads off”时奖励按钮可用，作为广告接入前的占位路径）。
    val adsEnabled = gameConfig.ads.enabled
    val bannerAd = remember(adsEnabled) { if (adsEnabled) adMobBannerSlot(analytics) else null }
    val rewardedAds = remember(adsEnabled) {
        if (adsEnabled) AdMobRewardedAdController(context.applicationContext)
        else FakeRewardedAdController()
    }
    val interstitialAds = remember(adsEnabled) {
        if (adsEnabled) AdMobInterstitialController(context.applicationContext)
        else InterstitialController.NOOP
    }
    // 插页频控：进程内内存态（不持久化），跨对局累计完成的局数。
    val interstitialGate = remember { InterstitialFrequencyGate() }

    val progressStore = remember { PlayerProgressStore(context) }
    val savedGameStore = remember { SavedGameStore(context) }

    fun loadResumable() = savedGameStore.loadResumable(
        DailySchedule.from(gameConfig.sudoku.daily).puzzleDay(Instant.now()),
    )

    // 冷启动可恢复的存档：跨期每日挑战 / 版本不符 / 已结束的局都会被判废并清除。
    val resumableGame = remember { loadResumable() }

    // 下一局要铺入的存档：冷启动为上面的存档；主页点「继续」时换成那一刻重新读出的存档。
    var restoreSource by remember { mutableStateOf(resumableGame) }

    // 当前对局以「编码后的 PlayRequest」存放在 rememberSaveable 中：
    //  - 旋转 / 进程重建后仍是同一局（id 不变 → sessionKey 不变 → ViewModel 复用）；
    //  - 冷启动时由存档还原，于是「上次没打完」会自动续上；
    //  - 退出到主菜单置空，此时即使存档还在也不会擅自进入对局。
    var encodedPlayRequest by rememberSaveable {
        val resume = resumableGame?.toResumePlayRequest()?.withAnalyticsId()
        // 恢复的 id 来自上一个进程的计数器，必须先占位，否则新局的 id 会撞上它，
        // 让 viewModel(key) 复用那个还在进行中的旧 VM（玩家点了新局却回到旧局）。
        resume?.let { reserveSessionId(it.id) }
        mutableStateOf(resume?.encode().orEmpty())
    }
    // 进程重建时 rememberSaveable 直接还原旧 id、不走上面的初始化：同样要占位，
    // 否则之后的新局 / 继续会与它撞同一个 ViewModel key。
    val playRequest = remember(encodedPlayRequest) {
        decodePlayRequest(encodedPlayRequest)?.also { reserveSessionId(it.id) }
    }

    fun startPlay(request: PlayRequest, source: PlaySource) {
        analytics.modeSelected(request.mode, request.level, request.puzzleDay, source)
        encodedPlayRequest = request.withAnalyticsId().encode()
    }

    // 启动直接进入 Sudoku 主页（保留 Dest.Games / MainScreen / gameCatalog 以便将来新增游戏时恢复列表页）。
    // 有可恢复存档时同样垫在下面，退出对局回到 Sudoku 主页。
    var backStack by rememberSaveable(
        stateSaver = listSaver(
            save = { stack -> stack.map { it.encode() } },
            restore = { encoded -> encoded.map(::decodeDest) },
        ),
    ) {
        mutableStateOf(listOf<Dest>(Dest.GameDetail(GameId.SUDOKU)))
    }

    fun navigate(to: Dest) { backStack = backStack + to }
    fun pop() { if (backStack.size > 1) backStack = backStack.dropLast(1) }

    // 对局屏：作为覆盖式“页面”，由 playRequest 驱动；退出即回到下方导航栈。
    // 它自带 Scaffold（顶栏/数字键盘），需要满铺到系统栏，故不套 inset 容器。
    val req = playRequest
    if (req != null) {
        // 仅当存档确实属于本局时才铺状态；新开的一局没有匹配的存档（id 不同）。
        // 只在 id 变化时重算，避免每次重组都反序列化一遍盘面。
        val restoreState = remember(req.id, restoreSource) {
            restoreSource?.takeIf { it.requestId == req.id }?.toRestore()
        }
        GameScreenRoute(
            onExit = { encodedPlayRequest = "" },
            onOpenSettings = {
                if (backStack.lastOrNull() != Dest.Settings) navigate(Dest.Settings)
            },
            mode = req.mode,
            spec = req.spec,
            difficulty = req.difficulty,
            seed = req.seed,
            difficultyConfig = req.difficultyConfigFor(difficultyConfig),
            maxMistakes = req.rules.lives,
            maxHints = req.rules.hints,
            rewards = gameConfig.rewards,
            rewardedAds = rewardedAds,
            bannerAd = bannerAd,
            onGameFinished = { outcome, firstFinish ->
                // 一局只计一次（复活后的二次终局不再计入局数）。
                if (firstFinish) interstitialGate.recordGameFinished()
                // FAILED 由激励广告复活承接，不播插页；仅解出（SOLVED）在满足
                // ads.interstitial 的局数/秒数下限时才播，SDK 确认弹出后才 recordShown。
                if (outcome == GameOutcome.SOLVED &&
                    interstitialGate.shouldShow(gameConfig.ads.interstitial, adsEnabled)
                ) {
                    // recordShown 会清零局数，必须在展示前取值。
                    val gamesSinceLast = interstitialGate.gamesCompletedSinceShow
                    if (interstitialAds.maybeShow(context) { interstitialGate.recordShown() }) {
                        analytics.interstitialShown(gamesSinceLast, req.mode)
                    }
                }
            },
            sessionKey = "sudoku-game-${req.id}",
            level = req.level,
            onOutcome = { outcome ->
                progressStore.record(req, outcome)
                val today = DailySchedule.from(gameConfig.sudoku.daily).puzzleDay(Instant.now())
                analytics.setUserProperty("ladder_level", progressStore.ladderLevel.toString())
                analytics.setUserProperty(
                    "daily_solved_today",
                    (progressStore.dailySolvedDay == today).toString(),
                )
                // 终局立刻清档：结算面板停留期间进程被杀，也不会把已结束的局当成可续档。
                savedGameStore.clear()
            },
            restore = restoreState,
            onPersist = { state ->
                savedGameStore.save(state.toSavedGame(req.id, req.puzzleDay?.toString(), req.analyticsId))
            },
            onNextLevel = req.level?.let { level ->
                { startPlay(ladderPlayRequest(nextSessionId(), gameConfig, level + 1), PlaySource.LADDER) }
            },
            nextDailyAt = req.puzzleDay?.let { day ->
                DailySchedule.from(gameConfig.sudoku.daily).windowStart(day.plusDays(1))
            },
            analytics = analytics,
            gameId = req.analyticsId,
            puzzleDay = req.puzzleDay,
        )
        // 对局中打开设置：以覆盖页渲染在游玩屏之上，GameScreenRoute 仍在组合中，
        // ViewModel 与已暂停的对局状态在返回后原样恢复。
        if (backStack.last() is Dest.Settings) {
            BackHandler { pop() }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent()
                            }
                        }
                    }
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            ) {
                SettingsScreen(themePrefs = themePrefs, onBack = ::pop)
            }
        }
        return
    }

    // 非对局态：系统返回键 = 出栈（栈底不响应，交还系统）。
    BackHandler(enabled = backStack.size > 1) { pop() }

    // 唯一的「边到边」处理点：用 safeDrawing 一次性为所有普通页面避开
    // 状态栏 / 导航栏 / 刘海，因此各页面无需各自 Scaffold。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        when (val dest = backStack.last()) {
            Dest.Games -> MainScreen(
                games = gameCatalog,
                onGameClick = { entry -> navigate(Dest.GameDetail(entry.id)) },
            )
            Dest.Settings -> SettingsScreen(
                themePrefs = themePrefs,
                onBack = ::pop,
            )

            is Dest.GameDetail -> GameHost(
                game = dest.game,
                gameConfig = gameConfig,
                progressStore = progressStore,
                savedGameStore = savedGameStore,
                showBackButton = backStack.size > 1,
                onBack = ::pop,
                onOpenSettings = { navigate(Dest.Settings) },
                onPlayDaily = {
                    startPlay(dailyPlayRequest(nextSessionId(), gameConfig, Instant.now()), PlaySource.DAILY)
                },
                onPlayLevel = { level ->
                    startPlay(ladderPlayRequest(nextSessionId(), gameConfig, level), PlaySource.LADDER)
                },
                onContinueLevel = continueLevel@{
                    val saved = loadResumable()
                    val resume = saved?.toResumePlayRequest() ?: return@continueLevel
                    // 换新 id：退出时那局的 ViewModel 仍驻留（计时器可能还在走），
                    // 复用旧 key 会接回它而不是存档；新 id → 新 VM → 按存档原样恢复。
                    val id = nextSessionId()
                    restoreSource = saved.copy(requestId = id)
                    startPlay(resume.copy(id = id), PlaySource.CONTINUE)
                },
            )
        }
    }
}

/**
 * 单个游戏的宿主：Sudoku 以 [HomeRoute] 作为开局入口；
 * Crossword / Zooduku 尚无玩法，显示占位屏（带返回）。
 */
@Composable
private fun GameHost(
    game: GameId,
    gameConfig: GameRemoteConfig,
    progressStore: PlayerProgressStore,
    savedGameStore: SavedGameStore,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onPlayDaily: () -> Unit,
    onPlayLevel: (level: Int) -> Unit,
    onContinueLevel: () -> Unit,
    showBackButton: Boolean = true,
) {
    when (game) {
        GameId.SUDOKU -> HomeRoute(
            gameConfig = gameConfig,
            progressStore = progressStore,
            savedGameStore = savedGameStore,
            onPlayDaily = onPlayDaily,
            onPlayLevel = onPlayLevel,
            onContinueLevel = onContinueLevel,
            onOpenSettings = onOpenSettings,
            onBack = onBack,
            showBackButton = showBackButton,
        )

        GameId.CROSSWORD, GameId.ZOODUKU -> ComingSoonScreen(
            title = game.name,
            onBack = onBack,
        )
    }
}

private var sessionCounter = 0L

private fun nextSessionId(): Long = ++sessionCounter

/** 让后续新局的 id 跳过 [id]，避免与恢复出的对局撞同一个 ViewModel key。 */
private fun reserveSessionId(id: Long) {
    if (id > sessionCounter) sessionCounter = id
}
