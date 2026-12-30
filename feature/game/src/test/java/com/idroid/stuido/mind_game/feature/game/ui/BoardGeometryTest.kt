package com.idroid.stuido.mind_game.feature.game.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Phase 3 —— 纯 UDF 几何/高亮工具 [BoardGeometry] 单元测试（4x4 与 9x9）。
 */
class BoardGeometryTest {

    // -------------- peersOf --------------

    @Test
    fun `4x4 peersOf 返回同行同列同宫且不含自身`() {
        val peers = BoardGeometry.peersOf(0, size = 4, boxWidth = 2, boxHeight = 2)
        assertEquals(setOf(1, 2, 3, 4, 5, 8, 12), peers)
        assertFalse("自身不在 peers", 0 in peers)
    }

    @Test
    fun `9x9 中央格 peersOf 精确`() {
        val peers = BoardGeometry.peersOf(40, size = 9, boxWidth = 3, boxHeight = 3)
        val row = (36..44).toSet() - 40
        val col = ((4 until 81) step 9).toSet() - 40
        val box = setOf(30, 31, 32, 39, 40, 41, 48, 49, 50) - 40
        assertEquals(row + col + box, peers)
        assertFalse(40 in peers)
    }

    @Test
    fun `越界 cell 返回空 peers`() {
        assertTrue(BoardGeometry.peersOf(999, 4, 2, 2).isEmpty())
    }

    // -------------- duplicateCells --------------

    private fun grid(vararg filled: Pair<Int, Int>): List<Int> {
        val a = MutableList(16) { 0 }
        filled.forEach { (idx, v) -> a[idx] = v }
        return a
    }

    @Test
    fun `同行重复的两格均被标出`() {
        val repeated = BoardGeometry.duplicateCells(grid(0 to 1, 1 to 1), 4, 2, 2)
        assertTrue(repeated.contains(0) && repeated.contains(1))
    }

    @Test
    fun `同列重复的两格均被标出`() {
        val repeated = BoardGeometry.duplicateCells(grid(0 to 1, 4 to 1), 4, 2, 2)
        assertTrue(repeated.contains(0) && repeated.contains(4))
    }

    @Test
    fun `同宫重复的两格均被标出`() {
        val repeated = BoardGeometry.duplicateCells(grid(0 to 1, 5 to 1), 4, 2, 2)
        assertTrue(repeated.contains(0) && repeated.contains(5))
    }

    @Test
    fun `无重复的合法面返回空`() {
        val solved = listOf(1, 2, 3, 4, 3, 4, 1, 2, 2, 1, 4, 3, 4, 3, 2, 1)
        assertTrue(BoardGeometry.duplicateCells(solved, 4, 2, 2).isEmpty())
    }

    @Test
    fun `空格(值为0)不参与冲突判定`() {
        assertTrue(BoardGeometry.duplicateCells(grid(2 to 1), 4, 2, 2).isEmpty())
    }

    @Test
    fun `远离的同值(不同行不同列不同宫)不冲突`() {
        // 格0(row0,col0,左上宫) 与 格10(row2,col2,右下宫) 值相同互不影响
        val repeated = BoardGeometry.duplicateCells(grid(0 to 1, 10 to 1), 4, 2, 2)
        assertTrue(repeated.isEmpty())
    }

    // -------------- completedUnitCells / completedUnits --------------

    private val solution4 = listOf(
        1, 2, 3, 4,
        3, 4, 1, 2,
        2, 1, 4, 3,
        4, 3, 2, 1,
    )

    @Test
    fun `4x4 空盘面与未填满的 unit 返回空集`() {
        val partial = grid(0 to 1, 1 to 2, 2 to 3) // 第 0 行缺格 3
        assertTrue(BoardGeometry.completedUnitCells(partial, solution4, 4, 2, 2).isEmpty())
    }

    @Test
    fun `4x4 仅第 0 行与 solution 一致时返回该行 4 格`() {
        val values = grid(0 to 1, 1 to 2, 2 to 3, 3 to 4)
        assertEquals(
            setOf(0, 1, 2, 3),
            BoardGeometry.completedUnitCells(values, solution4, 4, 2, 2),
        )
    }

    @Test
    fun `4x4 仅第 1 列与 solution 一致时返回该列 4 格`() {
        val values = grid(1 to 2, 5 to 4, 9 to 1, 13 to 3)
        assertEquals(
            setOf(1, 5, 9, 13),
            BoardGeometry.completedUnitCells(values, solution4, 4, 2, 2),
        )
    }

    @Test
    fun `4x4 仅右下宫与 solution 一致时返回该宫 4 格`() {
        val values = grid(10 to 4, 11 to 3, 14 to 2, 15 to 1)
        assertEquals(
            setOf(10, 11, 14, 15),
            BoardGeometry.completedUnitCells(values, solution4, 4, 2, 2),
        )
    }

    @Test
    fun `4x4 填满但存在重复或与 solution 不一致时不判为完成`() {
        // 第 0 行填满但有重复 [1, 1, 3, 4]
        val dupRow = grid(0 to 1, 1 to 1, 2 to 3, 3 to 4)
        assertTrue(BoardGeometry.completedUnitCells(dupRow, solution4, 4, 2, 2).isEmpty())

        // 第 0 行填满且无重复 [2, 1, 3, 4]，但与 solution [1, 2, 3, 4] 不一致
        val wrongOrderRow = grid(0 to 2, 1 to 1, 2 to 3, 3 to 4)
        assertTrue(BoardGeometry.completedUnitCells(wrongOrderRow, solution4, 4, 2, 2).isEmpty())
    }

    @Test
    fun `4x4 同时完成行与列时返回两者并集`() {
        val values = grid(
            0 to 1, 1 to 2, 2 to 3, 3 to 4, // 行 0
            4 to 3, 8 to 2, 12 to 4, // 列 0 其余 3 格
        )
        assertEquals(
            setOf(0, 1, 2, 3, 4, 8, 12),
            BoardGeometry.completedUnitCells(values, solution4, 4, 2, 2),
        )
    }

    @Test
    fun `6x6 矩形宫(3x2)完成判定准确`() {
        val solution6 = listOf(
            1, 2, 3, 4, 5, 6,
            4, 5, 6, 1, 2, 3,
            2, 3, 1, 5, 6, 4,
            5, 6, 4, 2, 3, 1,
            3, 1, 2, 6, 4, 5,
            6, 4, 5, 3, 1, 2,
        )
        // 仅填满左上 3x2 宫：索引 0, 1, 2, 6, 7, 8
        val values = MutableList(36) { 0 }
        val topLeftBox = setOf(0, 1, 2, 6, 7, 8)
        topLeftBox.forEach { idx -> values[idx] = solution6[idx] }

        assertEquals(
            topLeftBox,
            BoardGeometry.completedUnitCells(values, solution6, size = 6, boxWidth = 3, boxHeight = 2),
        )
    }

    @Test
    fun `非法尺寸或长度不匹配返回空集`() {
        assertTrue(BoardGeometry.completedUnitCells(emptyList(), emptyList(), 0, 2, 2).isEmpty())
        assertTrue(BoardGeometry.completedUnitCells(listOf(1, 2), solution4, 4, 2, 2).isEmpty())
        assertTrue(BoardGeometry.completedUnitCells(solution4, listOf(1, 2), 4, 2, 2).isEmpty())
    }

    // -------------- nextCompletionFlashState --------------

    @Test
    fun `仅新完成的 unit 触发闪烁，已完成 unit 不重复触发`() {
        val row0 = setOf(0, 1, 2, 3)
        val col0 = setOf(0, 4, 8, 12)

        // 首次完成行 0 -> 触发行 0 闪烁
        val first = nextCompletionFlashState(
            previousCompletedUnits = emptySet(),
            currentCompletedUnits = setOf(row0),
            currentFlashingCells = emptySet(),
        )
        assertTrue(first.shouldStartFlash)
        assertEquals(row0, first.activeFlashingCells)

        // 行 0 已完成且无新 unit -> 不再触发
        val unchanged = nextCompletionFlashState(
            previousCompletedUnits = setOf(row0),
            currentCompletedUnits = setOf(row0),
            currentFlashingCells = emptySet(),
        )
        assertFalse(unchanged.shouldStartFlash)
        assertTrue(unchanged.activeFlashingCells.isEmpty())

        // 后续完成列 0（与行 0 相交于格 0）-> 仅完整闪烁新完成的列 0
        val second = nextCompletionFlashState(
            previousCompletedUnits = setOf(row0),
            currentCompletedUnits = setOf(row0, col0),
            currentFlashingCells = emptySet(),
        )
        assertTrue(second.shouldStartFlash)
        assertEquals(col0, second.activeFlashingCells)

        // 若行 0 尚在闪烁中时快速完成列 0 -> 仅闪烁新完成的列 0，不重新延长行 0 其余格子的闪烁
        val rapidOverlap = nextCompletionFlashState(
            previousCompletedUnits = setOf(row0),
            currentCompletedUnits = setOf(row0, col0),
            currentFlashingCells = row0,
        )
        assertTrue(rapidOverlap.shouldStartFlash)
        assertEquals(col0, rapidOverlap.activeFlashingCells)
    }

    @Test
    fun `撤销或擦除导致 unit 不再完成时立即清除对应闪烁格`() {
        val row0 = setOf(0, 1, 2, 3)
        val col0 = setOf(0, 4, 8, 12)

        // 行 0 与列 0 同时闪烁中，擦除行 0 中某格后仅剩列 0 完成
        val partialUndo = nextCompletionFlashState(
            previousCompletedUnits = setOf(row0, col0),
            currentCompletedUnits = setOf(col0),
            currentFlashingCells = row0 + col0,
        )
        assertFalse(partialUndo.shouldStartFlash)
        assertEquals(col0, partialUndo.activeFlashingCells)

        // 列 0 也被擦除 -> 闪烁格全部清空
        val fullUndo = nextCompletionFlashState(
            previousCompletedUnits = setOf(col0),
            currentCompletedUnits = emptySet(),
            currentFlashingCells = col0,
        )
        assertFalse(fullUndo.shouldStartFlash)
        assertTrue(fullUndo.activeFlashingCells.isEmpty())
    }
}
