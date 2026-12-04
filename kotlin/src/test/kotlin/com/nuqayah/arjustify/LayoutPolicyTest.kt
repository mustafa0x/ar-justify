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
        val spaced = plan.withExpandedGaps(text)!!
        assertEquals(listOf(WordGap(SourceRange(5, 7), 3.0), WordGap(SourceRange(18, 19), 3.0)), spaced.gaps)
        assertEquals(
            DisplayText("  بــب  لا\u00A0لا\uFEFFلا\tلا لا  ",
                listOf(WordGap(SourceRange(6, 8), 3.0), WordGap(SourceRange(19, 20), 3.0))),
            spaced.displayText(text)
        )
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
}
