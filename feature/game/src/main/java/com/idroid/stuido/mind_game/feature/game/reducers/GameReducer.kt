package com.idroid.stuido.mind_game.feature.game.reducers

import com.idroid.stuido.mind_game.feature.game.GameOutcome
import com.idroid.stuido.mind_game.feature.game.GameStatus
import com.idroid.stuido.mind_game.feature.game.engine.GameSeed
import com.idroid.stuido.mind_game.feature.game.mvi.BoardCells
import com.idroid.stuido.mind_game.feature.game.mvi.GameConfig
import com.idroid.stuido.mind_game.feature.game.mvi.GameProgress
import com.idroid.stuido.mind_game.feature.game.mvi.GameSnapshot
import com.idroid.stuido.mind_game.feature.game.mvi.GameUiState
import com.idroid.stuido.mind_game.feature.game.mvi.InputMode
import com.idroid.stuido.mind_game.feature.game.mvi.Selection

/**
 * 纯函数 Reducer：`(GameUiState, XxxInput) -> GameUiState`，不含副作用。
 */
object GameReducer {

    fun setGameConfig(state: GameUiState, config: GameConfig): GameUiState =
        state.copy(config = config)

    fun startGame(state: GameUiState, seed: GameSeed): GameUiState {
        val board = BoardCells(
            size = seed.size,
            values = seed.values,
            givens = seed.givens,
            solution = seed.solution,
            notes = emptyMap(),
        )
        return state.copy(
            board = board,
            selection = Selection(),
            progress = GameProgress(
                status = GameStatus.RUNNING,
                mistakes = 0,
                timerSeconds = 0,
                hintsUsed = 0,
                outcome = null,
                // 局内奖励计数随新局清零；gameInstance 递增供横幅重载识别。
                gameInstance = state.progress.gameInstance + 1,
            ),
            history = emptyList(),
        )
    }

    /** 激励广告发放提示奖励：追加 bonusHints 并计一次领取；越限/禁用时不生效。 */
    fun grantRewardedHints(state: GameUiState, amount: Int): GameUiState {
        if (amount <= 0 || !state.hintRewardAvailable) return state
        return state.copy(
            progress = state.progress.copy(
                bonusHints = state.progress.bonusHints + amount,
                hintRewardsUsed = state.progress.hintRewardsUsed + 1,
            ),
        )
    }

    /**
     * 激励广告发放命数奖励：追加 bonusLives 并计一次领取。
     * 若当前处于 FAILED 终态则复活回 RUNNING（命数总额抬高后 livesLeft 恢复 >0）。
     */
    fun grantRewardedLives(state: GameUiState, amount: Int): GameUiState {
        if (amount <= 0 || !state.lifeRewardAvailable) return state
        val revive = state.progress.status == GameStatus.FINISHED &&
            state.progress.outcome == GameOutcome.FAILED
        return state.copy(
            progress = state.progress.copy(
                bonusLives = state.progress.bonusLives + amount,
                lifeRewardsUsed = state.progress.lifeRewardsUsed + 1,
                status = if (revive) GameStatus.RUNNING else state.progress.status,
                outcome = if (revive) null else state.progress.outcome,
            ),
        )
    }

    fun selectCell(state: GameUiState, index: Int): GameUiState {
        val current = state.selection.index
        val toggled = if (current == index) null else index
        return state.copy(
            selection = state.selection.copy(index = toggled, conflicts = emptySet()),
        )
    }

    fun setConflicts(state: GameUiState, conflicts: Set<Int>): GameUiState =
        state.copy(selection = state.selection.copy(conflicts = conflicts))

    fun clearConflicts(state: GameUiState): GameUiState =
        state.copy(selection = state.selection.copy(conflicts = emptySet()))

    fun inputNumber(state: GameUiState, index: Int, value: Int): GameUiState {
        val board = state.board
        if (!board.isMutable(index)) return state
        if (value != 0 && value !in 1..board.size) return state

        val values = board.values.toMutableList()
        values[index] = value
        val notes = when {
            value == 0 -> board.notes - index
            else -> board.notes + (index to emptySet())
        }
        val updated = state.copy(
            board = board.copy(values = values, notes = notes),
            selection = state.selection.copy(index = index, conflicts = emptySet()),
            progress = state.progress.copy(timerStarted = true),
        )
        return updated.recordHistory(state)
    }

    fun useHint(state: GameUiState, index: Int, value: Int): GameUiState {
        if (!state.board.isMutable(index)) return state
        val updated = inputNumber(state, index, value)
        return updated.copy(
            selection = updated.selection.copy(index = index),
            progress = updated.progress.copy(
                hintsUsed = state.progress.hintsUsed + 1,
                timerStarted = true,
            ),
        )
    }

    fun toggleNote(state: GameUiState, index: Int, value: Int): GameUiState {
        val board = state.board
        if (!board.isMutable(index) || board.values[index] != 0) return state
        if (value !in 1..board.size) return state

        val existing = board.notes[index].orEmpty()
        val updated = if (value in existing) existing - value else existing + value
        val notes = board.notes + (index to updated)
        val next = state.copy(
            board = board.copy(notes = notes),
            selection = state.selection.copy(index = index, conflicts = emptySet()),
            progress = state.progress.copy(timerStarted = true),
        )
        return next.recordHistory(state)
    }

    fun erase(state: GameUiState, index: Int): GameUiState {
        // 空格且无笔记：无可擦除，原样返回（不记撤销、不启动计时）。
        if (state.board.values.getOrNull(index) == 0 && state.board.notes[index].isNullOrEmpty()) return state
        return inputNumber(state, index, 0)
    }

    /**
     * 撤销：弹出最近一份快照，恢复盘面与选中；不回滚错误 / 计时 / 提示 / outcome。
     * 已填对（锁定）的格子保留当前值，不被快照回滚。
     */
    fun undo(state: GameUiState): GameUiState {
        val snapshot = state.history.lastOrNull() ?: return state
        val current = state.board
        val locked = current.values.indices.filter { current.isLocked(it) }
        val restored = if (locked.isEmpty()) {
            snapshot.board
        } else {
            val values = snapshot.board.values.toMutableList()
            var notes = snapshot.board.notes
            locked.forEach { i ->
                if (i in values.indices) values[i] = current.values[i]
                notes = notes - i
            }
            snapshot.board.copy(values = values, notes = notes)
        }
        return state.copy(
            board = restored,
            selection = snapshot.selection,
            history = state.history.dropLast(1),
        )
    }

    fun toggleNoteMode(state: GameUiState): GameUiState {
        val next = if (state.selection.inputMode == InputMode.NUMBER) InputMode.NOTE else InputMode.NUMBER
        return state.copy(selection = state.selection.copy(inputMode = next))
    }

    fun setNoteMode(state: GameUiState, mode: InputMode): GameUiState =
        state.copy(selection = state.selection.copy(inputMode = mode))

    fun togglePause(state: GameUiState): GameUiState {
        val status = state.progress.status
        val next = when (status) {
            GameStatus.RUNNING -> GameStatus.PAUSED
            GameStatus.PAUSED -> GameStatus.RUNNING
            else -> status
        }
        if (next == status) return state
        return state.copy(progress = state.progress.copy(status = next))
    }

    fun tick(state: GameUiState, elapsedSeconds: Int): GameUiState =
        state.copy(progress = state.progress.copy(timerSeconds = elapsedSeconds))

    fun incrementMistakes(state: GameUiState, by: Int = 1): GameUiState =
        state.copy(progress = state.progress.copy(mistakes = state.progress.mistakes + by))

    fun finish(state: GameUiState, outcome: GameOutcome): GameUiState =
        state.copy(progress = state.progress.copy(status = GameStatus.FINISHED, outcome = outcome))

    fun setBusy(state: GameUiState, busy: Boolean): GameUiState =
        state.copy(progress = state.progress.copy(isBusy = busy))
}

/** 撤销历史上限：超出时丢弃最旧快照。 */
private const val MAX_HISTORY = 100

/**
 * 仅当盘面或选中态相对 [previous] 真正变化时，才把变更前快照压入历史。
 */
private fun GameUiState.recordHistory(previous: GameUiState): GameUiState =
    if (board == previous.board && selection == previous.selection) {
        this
    } else {
        copy(
            history = (previous.history + GameSnapshot(previous.board, previous.selection))
                .takeLast(MAX_HISTORY),
        )
    }

private fun BoardCells.isMutable(index: Int): Boolean =
    index in values.indices && index !in givens && !isLocked(index)

/** 已填对的格子视为锁定：值非 0 且与终盘一致。 */
internal fun BoardCells.isLocked(index: Int): Boolean {
    val value = values.getOrNull(index) ?: return false
    return value != 0 && value == solution.getOrNull(index)
}
