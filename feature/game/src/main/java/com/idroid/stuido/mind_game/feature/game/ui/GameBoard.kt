package com.idroid.stuido.mind_game.feature.game.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.idroid.stuido.mind_game.feature.game.mvi.BoardCells

/**
 * 自适应渲染 4x4 / 6x6 / 9x9 棋盘。网格线用 Canvas 叠加到均分格子上方，任意规格规整。
 */
@Composable
fun GameBoard(
    board: BoardCells,
    selectedIndex: Int?,
    checkFlags: Set<Int>,
    onCellClick: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val size = board.size
    if (size <= 0 || board.values.size != size * size) return

    val boxWidth = when (size) { 4 -> 2; 6 -> 3; else -> 3 }
    val boxHeight = when (size) { 4 -> 2; 6 -> 2; else -> 3 }

    val selectedValue = selectedIndex?.let { board.values.getOrNull(it) }
    val selectedPeers = selectedIndex?.let { BoardGeometry.peersOf(it, size, boxWidth, boxHeight) } ?: emptySet()
    val duplicates = remember(board.values) {
        BoardGeometry.duplicateCells(board.values, size, boxWidth, boxHeight)
    }
    val completedUnits = remember(board.values, board.solution, size, boxWidth, boxHeight) {
        BoardGeometry.completedUnits(board.values, board.solution, size, boxWidth, boxHeight)
    }
    var previousCompletedUnits by remember(board.size, board.solution) {
        mutableStateOf(completedUnits)
    }
    var flashingCells by remember(board.size, board.solution) {
        mutableStateOf<Set<Int>>(emptySet())
    }
    var flashTrigger by remember(board.size, board.solution) {
        mutableIntStateOf(0)
    }
    val flashAlpha = remember(board.size, board.solution) { Animatable(0f) }

    LaunchedEffect(completedUnits, board.size, board.solution) {
        val update = nextCompletionFlashState(
            previousCompletedUnits = previousCompletedUnits,
            currentCompletedUnits = completedUnits,
            currentFlashingCells = flashingCells,
        )
        previousCompletedUnits = completedUnits
        flashingCells = update.activeFlashingCells
        if (update.shouldStartFlash) {
            flashTrigger++
        } else if (update.activeFlashingCells.isEmpty()) {
            flashTrigger = 0
        }
    }

    LaunchedEffect(flashTrigger, board.size, board.solution) {
        if (flashTrigger == 0 || flashingCells.isEmpty()) {
            flashAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        flashAlpha.snapTo(0f)
        repeat(COMPLETION_FLASH_PULSES) {
            flashAlpha.animateTo(
                targetValue = COMPLETION_FLASH_MAX_ALPHA,
                animationSpec = tween(durationMillis = COMPLETION_FLASH_HALF_PERIOD_MS),
            )
            flashAlpha.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = COMPLETION_FLASH_HALF_PERIOD_MS),
            )
        }
        flashingCells = emptySet()
    }

    BoxWithConstraints(
        modifier = modifier
            .padding(10.dp)
            .aspectRatio(1f),
        contentAlignment = Alignment.Center,
    ) {
        // 字号随实际格宽缩放：固定字号在极小棋盘上会溢出格界、与邻格重叠。
        // 上限按 dp 计算后除以系统字体缩放，避免大字体设置下 sp 撑破格子。
        val cellDp = maxWidth / size
        val fontScale = LocalDensity.current.fontScale
        val digitFontSize: TextUnit = minOf(mainDigitFontSize(size).value, cellDp.value * 0.6f / fontScale).sp
        val noteFontSize: TextUnit = minOf(noteFontSize(size).value, cellDp.value * 0.22f / fontScale).sp
        Column(modifier = Modifier.fillMaxSize()) {
            repeat(size) { r ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    repeat(size) { c ->
                        val i = r * size + c
                        val value = board.values[i]
                        val isGiven = board.isGivenCell(i)
                        val isSelected = i == selectedIndex

                        val sameValueAsSelection = selectedValue != null &&
                            selectedIndex != i && value == selectedValue
                        val isSoft = (selectedIndex != null && selectedIndex != i && i in selectedPeers) ||
                            sameValueAsSelection
                        val inDuplicate = i in duplicates
                        val isCheckFlag = i in checkFlags
                        val conflict = (inDuplicate || isCheckFlag) && !isSelected && value != 0
                        val isWrong = board.isWrongCell(i)

                        val cellFlashAlpha = if (i in flashingCells) flashAlpha.value else 0f

                        CellView(
                            value = value,
                            notes = board.notes[i].orEmpty(),
                            isGiven = isGiven,
                            size = size,
                            visual = CellVisual(
                                isSelected = isSelected,
                                isConflict = conflict,
                                isError = isWrong,
                                isSoftHighlight = isSoft && !inDuplicate && !isSelected,
                                completionFlashAlpha = cellFlashAlpha,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            digitFontSize = digitFontSize,
                            noteFontSize = noteFontSize,
                            onClick = { onCellClick(i) },
                        )
                    }
                }
            }
        }
        GridLinesOverlay(size = size, boxWidth = boxWidth, boxHeight = boxHeight)
    }
}

/** 只有开局给定格按给定样式渲染；玩家填对（已锁定）的格仍保持玩家输入色。 */
internal fun BoardCells.isGivenCell(index: Int): Boolean = index in givens

/** 玩家填入的数字与终盘答案不符（非空格、非开局给定格且终盘存在）。 */
internal fun BoardCells.isWrongCell(index: Int): Boolean {
    val value = values.getOrNull(index) ?: return false
    val expected = solution.getOrNull(index) ?: return false
    return value != 0 && !isGivenCell(index) && value != expected
}

private const val COMPLETION_FLASH_PULSES = 3
private const val COMPLETION_FLASH_MAX_ALPHA = 0.45f
private const val COMPLETION_FLASH_HALF_PERIOD_MS = 180

internal data class CompletionFlashUpdate(
    val activeFlashingCells: Set<Int>,
    val shouldStartFlash: Boolean,
)

/**
 * 对比前后两帧已完成 units，产出本次应闪烁的格子集合以及是否需要触发新一次脉冲动画。
 * - 仅对首次完成的新 unit 触发闪烁；已完成的 unit 不再重复触发。
 * - 若撤销/擦除导致正在闪烁的 unit 不再完成，立即移除对应格子的闪烁态。
 */
internal fun nextCompletionFlashState(
    previousCompletedUnits: Set<Set<Int>>,
    currentCompletedUnits: Set<Set<Int>>,
    currentFlashingCells: Set<Int>,
): CompletionFlashUpdate {
    val completedCells = currentCompletedUnits.flatten().toSet()
    val stillValidFlashing = currentFlashingCells.intersect(completedCells)
    val newlyCompletedCells = (currentCompletedUnits - previousCompletedUnits).flatten().toSet()
    return if (newlyCompletedCells.isNotEmpty()) {
        CompletionFlashUpdate(
            activeFlashingCells = newlyCompletedCells,
            shouldStartFlash = true,
        )
    } else {
        CompletionFlashUpdate(
            activeFlashingCells = stillValidFlashing,
            shouldStartFlash = false,
        )
    }
}


@Composable
private fun GridLinesOverlay(size: Int, boxWidth: Int, boxHeight: Int) {
    val colorScheme = MaterialTheme.colorScheme
    val major = colorScheme.onSurface
    val minor = colorScheme.outlineVariant
    val density = LocalDensity.current
    val majorWidth = with(density) { 2.dp.toPx() }
    val minorWidth = with(density) { 0.75.dp.toPx() }

    Canvas(modifier = Modifier.fillMaxSize()) {
        val w = this.size.width
        val h = this.size.height
        for (i in 1 until size) {
            val x = w * i / size
            val isMajorV = i % boxWidth == 0
            drawLine(
                color = if (isMajorV) major else minor,
                start = Offset(x, 0f),
                end = Offset(x, h),
                strokeWidth = if (isMajorV) majorWidth else minorWidth,
            )
            val y = h * i / size
            val isMajorH = i % boxHeight == 0
            drawLine(
                color = if (isMajorH) major else minor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = if (isMajorH) majorWidth else minorWidth,
            )
        }
    }
}
