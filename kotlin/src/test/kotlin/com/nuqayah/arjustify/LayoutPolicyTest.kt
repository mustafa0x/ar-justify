package com.nuqayah.arjustify

import org.junit.Assert.*
import org.junit.Test

class LayoutPolicyTest {
    @Test fun frozenRangesKeepWholeTokensAndRejectBothPiecesOfASplitToken() {
        val points = candidates("بب سسبك بب", Style.SIMPLE).listIterator()
        assertEquals(listOf(1), points.takeForLine(SourceRange(0, 5)).map { it.point.offset })
        assertEquals(listOf(9), points.takeForLine(SourceRange(5, 10)).map { it.point.offset })
    }

    @Test fun expandsOnlyInteriorSpaceRunsAndTranslatesThemAfterInsertion() {
        val text = "x  بب  لا\u00A0لا\uFEFFلا\tلا لا  x"
        val plan = LinePlan(SourceRange(1, 23), listOf(Insertion(4, 2)), 6.0, emptyList())
        val spaced = plan.withExpandedGaps(text, 30.0) { 24.0 + it.gaps.sumOf(WordGap::extraAdvance) }!!
        assertEquals(listOf(WordGap(SourceRange(5, 7), 3.0), WordGap(SourceRange(18, 19), 3.0)), spaced.gaps)
        assertEquals(
            DisplayText("  بــب  لا\u00A0لا\uFEFFلا\tلا لا  ",
                listOf(WordGap(SourceRange(6, 8), 3.0), WordGap(SourceRange(19, 20), 3.0))),
            spaced.displayText(text)
        )
    }

    @Test fun gapSearchFindsUsableSpacingBetweenTabJumps() {
        val text = "a a\ta a"
        val plan = LinePlan(SourceRange(0, text.length), emptyList(), 24.0, emptyList())
        val spaced = plan.withExpandedGaps(text, 100.0) {
            val extra = it.gaps.first().extraAdvance
            76.0 + extra + if (extra >= 16) 5.0 else 0.0
        }!!
        assertEquals(2, spaced.gaps.size)
        assertEquals(1, spaced.gaps.map { it.extraAdvance }.distinct().size)
        assertTrue(spaced.gaps.first().extraAdvance in 18.0..19.0)
        assertTrue(spaced.residualWidth in 0.0..1.0)
    }

    @Test fun gapSearchCanGrowPastResidualWhenATabAbsorbsWidth() {
        val text = "a b\tc"
        val plan = LinePlan(SourceRange(0, text.length), emptyList(), 12.0, emptyList())
        val spaced = plan.withExpandedGaps(text, 100.0) {
            88.0 + maxOf(0.0, it.gaps.single().extraAdvance - 3)
        }
        assertNotNull(spaced)
        assertEquals(SourceRange(1, 2), spaced!!.gaps.single().range)
        assertTrue(spaced.gaps.single().extraAdvance > plan.residualWidth)
        assertTrue(spaced.residualWidth in 0.0..1.0)
    }

    @Test fun gapSearchRejectsAnUnreachableMarginInBoundedAttempts() {
        val text = "a a\ta a"
        val plan = LinePlan(SourceRange(0, text.length), emptyList(), 24.0, emptyList())
        var measurements = 0
        val result = plan.withExpandedGaps(text, 100.0) {
            measurements++
            val extra = it.gaps.first().extraAdvance
            76.0 + extra + if (extra >= 16) 20.0 else 0.0
        }
        assertNull(result)
        assertTrue(measurements in 2..18)
    }

    @Test fun pairedColumnUsesFractionalThresholdAndRejectsMissingOrEmptyHalves() {
        val halves = listOf(20.25, 15.0)
        assertEquals(24.25, pairedColumnWidth(halves, 70.0, 10.5, 4.0))
        assertEquals(20.375, pairedColumnWidth(halves, 51.25, 10.5, 4.0))
        assertEquals(20.25, pairedColumnWidth(halves, 51.0, 10.5, 4.0))
        assertNull(pairedColumnWidth(halves, 50.99, 10.5, 4.0))
        assertNull(pairedColumnWidth(listOf(12.0, null), 70.0, 10.5, 4.0))
        assertNull(pairedColumnWidth(emptyList(), 70.0, 10.5, 4.0))
    }

    @Test fun allocateStopsEarlyOnceBudgetIsExhaustedOrNothingGrows() {
        val points = listOf(Point(1, 9), Point(3, 4))
        var calls = 0
        assertTrue(allocate(points, 20.0, 20.4) { _, _ -> calls++; 10.0 }.isEmpty())
        assertEquals(0, calls)

        val measured = mutableListOf<Pair<Int, Int>>()
        val stopped = allocate(points, 10.0, 11.5) { point, count ->
            measured += point.offset to count
            5.0 + count * 2.0
        }
        assertTrue(stopped.isEmpty())
        assertEquals(4, measured.size)
    }

    @Test fun allocateAndFitLineAllowSubUlpGrowthAtExactBudgetBoundary() {
        val tiny = Math.nextUp(1.0)
        val measurer = LineMeasurer(
            lineAdvance = { mapOf("بسم" to 10.0, "بسـم" to 10.25)[it] },
            wordAdvance = { mapOf("بسم" to 1.0, "بسـم" to tiny)[it] }
        )
        val plan = fitLine("بسم", 10.5, measurer, Style.SIMPLE)
        assertEquals(listOf(Insertion(2, 1)), plan.insertions)
        assertEquals(0.25, plan.residualWidth, 0.0)

        val points = listOf(Point(1, 9), Point(3, 4))
        val midRound = allocate(points, 10.0, 12.5) { point, count ->
            if (point.offset == 1) when (count) { 0 -> 5.0; 1 -> 7.0; else -> null }
            else when (count) { 0 -> 1.0; 1 -> tiny; else -> null }
        }
        assertEquals(listOf(Insertion(1, 1), Insertion(3, 1)), midRound)

        val duplicateOffset = listOf(Point(1, 9), Point(1, 4))
        val guarded = allocate(duplicateOffset, 10.0, 30.0) { point, count ->
            if (point.priority == 9) if (count <= 1) 10.0 + count * 2.0 else null
            else if (count <= 2) 10.0 + count * 2.0 else null
        }
        assertEquals(listOf(Insertion(1, 2)), guarded)
    }
}
