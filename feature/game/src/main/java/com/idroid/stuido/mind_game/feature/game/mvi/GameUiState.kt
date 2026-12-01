package com.idroid.stuido.mind_game.feature.game.mvi

import com.idroid.stuido.mind_game.core.logic.config.BoardSpec
import com.idroid.stuido.mind_game.core.logic.config.Difficulty
import com.idroid.stuido.mind_game.core.logic.config.RewardRule
import com.idroid.stuido.mind_game.core.logic.config.RewardsSection
import com.idroid.stuido.mind_game.feature.game.GameMode
import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus

/**
 * 输入模式：玩家在当前选中的格子上进行"输入数值"还是"做铅笔笔记"。
 */
enum class InputMode {
    /** 输入实际数值（覆盖笔记）。 */
    NUMBER,

    /** 铅笔/笔记模式：在一格内同时保留多个候选数字。 */
    NOTE,
}

/**
 * 游戏 UI State：一局游戏的**不可变快照**，作为 Compose 渲染与 Reducer 变换的唯一数据源。
 *
 * @property config 对局配置（模式 / 规格 / 难度 / 种子 / 允许错误次数）。
 * @property board  当前盘面进展（值 + 给定标记 + 每格笔记 + 冲突高亮）。
 * @property selection 当前选中信息与输入模式。
 * @property progress 进度、状态、计时与忙碌标记。
 * @property history 撤销历史：每次盘面变更前压入的 [GameSnapshot]，新局清空。
 */
data class GameUiState(
    val config: GameConfig = GameConfig(),
    val board: BoardCells = BoardCells.EMPTY,
    val selection: Selection = Selection(),
    val progress: GameProgress = GameProgress(),
    val history: List<GameSnapshot> = emptyList(),
) {
    /** 提示/命数总额 = 开局配置 + 本局已通过激励广告获得的奖励。 */
    val hintsTotal: Int get() = config.maxHints + progress.bonusHints
    val livesTotal: Int get() = config.maxMistakes + progress.bonusLives

    val hintsLeft: Int get() = (hintsTotal - progress.hintsUsed).coerceAtLeast(0)
    val livesLeft: Int get() = (livesTotal - progress.mistakes).coerceAtLeast(0)
    val canUndo: Boolean get() = history.isNotEmpty()

    /** 提示奖励广告是否仍可领取（rewards.extra_hint 的开关/次数上限/每日限制）。 */
    val hintRewardAvailable: Boolean
        get() = rewardAvailable(config.rewards.extraHint, progress.hintRewardsUsed)

    /** 命数奖励广告是否仍可领取（rewards.extra_life 的开关/次数上限/每日限制）。 */
    val lifeRewardAvailable: Boolean
        get() = rewardAvailable(config.rewards.extraLife, progress.lifeRewardsUsed)

    private fun rewardAvailable(rule: RewardRule, used: Int): Boolean =
        rule.enabled && used < rule.maxPerGame &&
            (rule.allowInDaily || config.mode != GameMode.DAILY)
}

/**
 * 撤销快照：记录一次盘面变更前的 (board, selection)，供撤销时回滚。
 * 错误数 / 计时 / 已用提示 / outcome 属于 progress，不在快照内，撤销不回滚它们。
 */
data class GameSnapshot(
    val board: BoardCells,
    val selection: Selection,
)

/**
 * 对局静态配置（开局后一般在整局内不变）。
 */
data class GameConfig(
    val mode: GameMode = GameMode.FREE,
    val spec: BoardSpec = BoardSpec.CLASSIC,
    val difficulty: Difficulty = Difficulty.EASY,
    val seed: Long? = null,
    val maxMistakes: Int = 3,
    val maxHints: Int = 3,
    val rewards: RewardsSection = RewardsSection(),
    /** 天梯关卡号（仅 [GameMode.LADDER]），用于顶栏标题。 */
    val level: Int? = null,
) {
    val size: Int get() = spec.size
}

/**
 * 当前盘面（不可变视图）。
 *
 * @property values 每个格子的当前值；0 表示空格。索引规则 `row * size + col`。
 * @property givens 开局"给定数字"的格子索引集合（玩家不可改动，也不能计入错误）。
 * @property solution 完整终盘，用于提示(FillHint)、判错与胜利判定。
 * @property notes 每格的铅笔笔记：cell 索引 -> 候选数字集合。仅空格有意义。
 */
data class BoardCells(
    val size: Int,
    val values: List<Int>,
    val givens: Set<Int>,
    val solution: List<Int>,
    val notes: Map<Int, Set<Int>>,
) {
    val totalCells: Int get() = size * size

    /**
     * 各数字剩余可填次数：`size - 已放对该数字的格数`，索引 0..size-1 对应数字 1..size。
     * 仅"放对"（值与终盘一致）才消耗配额，填错不消耗；givens 与提示填入同样消耗。
     */
    fun remainingCounts(): List<Int> {
        if (size <= 0) return emptyList()
        val placed = IntArray(size + 1)
        values.forEachIndexed { index, value ->
            if (value in 1..size && index < solution.size && value == solution[index]) {
                placed[value]++
            }
        }
        return List(size) { digit -> size - placed[digit + 1] }
    }

    companion object {
        val EMPTY = BoardCells(
            size = 0,
            values = emptyList(),
            givens = emptySet(),
            solution = emptyList(),
            notes = emptyMap(),
        )
    }
}

/**
 * 选中态与输入模式。
 *
 * @property index 当前选中的格子；null 表示无选中。
 * @property conflicts 与当前选中/输入同值且在同行列宫的可疑格（红色高亮）。
 * @property inputMode 当前输入模式（数值 or 笔记）。
 */
data class Selection(
    val index: Int? = null,
    val conflicts: Set<Int> = emptySet(),
    val inputMode: InputMode = InputMode.NUMBER,
)

/**
 * 对局进度与状态。
 */
data class GameProgress(
    val status: GameStatus = GameStatus.IDLE,
    val mistakes: Int = 0,
    val timerSeconds: Int = 0,
    val isBusy: Boolean = false,
    val hintsUsed: Int = 0,
    val outcome: GameOutcome? = null,
    /** 激励广告已补充的提示数（进入 hintsTotal）。 */
    val bonusHints: Int = 0,
    /** 激励广告已补充的命数（进入 livesTotal，复活路径）。 */
    val bonusLives: Int = 0,
    /** 本局已领取的提示奖励次数（对 max_per_game 计数）。 */
    val hintRewardsUsed: Int = 0,
    /** 本局已领取的命数奖励次数（对 max_per_game 计数）。 */
    val lifeRewardsUsed: Int = 0,
    /** 本 ViewModel 内第几局（新开/重开 +1），横幅广告按它触发重载。 */
    val gameInstance: Int = 0,
    /** 计时器是否已开始：开局后首个落子/笔记/提示才置 true，之前不计时。 */
    val timerStarted: Boolean = false,
) {
    val isRunning: Boolean get() = status == GameStatus.RUNNING
    val isFinished: Boolean get() = status == GameStatus.FINISHED

    /** 计时器是否在走：RUNNING 且玩家已做过首个操作。 */
    val isTimerTicking: Boolean get() = status == GameStatus.RUNNING && timerStarted
}
