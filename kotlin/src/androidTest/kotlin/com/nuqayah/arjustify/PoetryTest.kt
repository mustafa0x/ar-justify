package com.nuqayah.arjustify

import android.graphics.Paint
import android.text.TextPaint
import androidx.test.filters.SdkSuppress
import org.junit.Assert.*
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class PoetryTest {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 32f }
    private fun natural(text: String) = makeLineLayout(fitLine(text, 0.0, paint), text, paint)!!.getLineWidth(0).toDouble()

    @Test fun pairedColumnsReduceStretchAtTheThresholdAndDoNotExpandGaps() {
        val verses = listOf(Verse("بسم لا", "لا  لا"), Verse("بسم", "لا"))
        val widest = natural("بسم لا")
        val gutter = 80.0
        val threshold = 2 * widest + gutter
        val full = layoutArabicPoem(verses, threshold + 20, paint)
        val reduced = layoutArabicPoem(verses, threshold + 2.5, paint)
        val exact = layoutArabicPoem(verses, threshold, paint)
        assertEquals(PoemMode.PAIRED, full.mode)
        assertEquals(PoemMode.PAIRED, reduced.mode)
        assertEquals(PoemMode.PAIRED, exact.mode)
        assertEquals(widest + 8, full.columnWidthPx!!, 0.001)
        assertEquals(widest + 1.25, reduced.columnWidthPx!!, 0.001)
        assertEquals(gutter, full.gutterWidthPx!!, 0.001)
        assertEquals(verses.size, full.verses.size)
        for ((verse, layout) in verses.zip(full.verses)) {
            for ((text, half) in listOf(verse.sadr to layout.sadr, verse.ajz to layout.ajz)) {
                val paragraph = half.paragraphs.single()
                assertFalse(paragraph.useNativeLayout)
                val line = paragraph.lines.single()
                assertEquals(SourceRange(0, text.length), line.sourceRange)
                assertTrue(line.gaps.isEmpty())
                assertTrue(makeLineLayout(line, text, paint)!!.getLineWidth(0) <= full.columnWidthPx)
            }
        }
        assertTrue(full.verses[0].sadr.paragraphs[0].lines[0].insertions.isNotEmpty())
        assertEquals(PoemMode.STACKED, layoutArabicPoem(verses, threshold - 0.01, paint).mode)
    }

    @Test fun disablingKashidasKeepsPairedColumns() {
        val verses = listOf(Verse("بسم", "لا"))
        val enabled = layoutArabicPoem(verses, 300.0, paint)
        val disabled = layoutArabicPoem(verses, 300.0, paint, PoemOptions(enableKashidas = false))
        assertEquals(PoemMode.PAIRED, disabled.mode)
        assertEquals(enabled.columnWidthPx, disabled.columnWidthPx)
        assertTrue(enabled.verses.single().sadr.paragraphs.single().lines.single().insertions.isNotEmpty())
        assertEquals("بسم", disabled.verses.single().sadr.paragraphs.single().lines.single().displayText("بسم").text)
    }

    @Test fun stackedHalvesWrapNaturallyAtOppositeRtlEdges() {
        val verse = Verse("بسم الله الرحمن", "لا لا لا لا")
        val target = maxOf(natural("الرحمن"), natural("لا لا")) + 3
        val result = layoutArabicPoem(listOf(verse), target, paint)
        assertEquals(PoemMode.STACKED, result.mode)
        assertNull(result.columnWidthPx)
        assertNull(result.gutterWidthPx)
        val halves = result.verses.single()
        assertEquals(RtlEdge.START, halves.sadr.alignment)
        assertEquals(RtlEdge.END, halves.ajz.alignment)
        for ((text, half) in listOf(verse.sadr to halves.sadr, verse.ajz to halves.ajz)) {
            val lines = half.paragraphs.single().lines
            assertTrue(lines.size > 1)
            assertEquals(text, lines.joinToString(" ") { it.displayText(text).text })
            assertTrue(lines.all { it.gaps.isEmpty() && it.insertions.isEmpty() })
        }
    }

    @Test fun emptyPoemHasNoColumnsOrVerses() {
        val result = layoutArabicPoem(emptyList(), 500.0, paint)
        assertEquals(PoemMode.STACKED, result.mode)
        assertNull(result.columnWidthPx)
        assertNull(result.gutterWidthPx)
        assertTrue(result.verses.isEmpty())
    }

    @Test fun nelVerticalTabAndFormFeedAreHardBreaks() {
        val halves = listOf('\u0085', '\u000B', '\u000C').map { "لا$it${it}لا" }
        val results = halves.map { layoutArabicPoem(listOf(Verse(it, "لا")), 250.0, paint) }
        assertEquals(List(halves.size) { PoemMode.STACKED }, results.map { it.mode })
        for ((sadr, result) in halves.zip(results)) {
            val paragraphs = result.verses.single().sadr.paragraphs
            assertEquals(listOf(SourceRange(0, 2), SourceRange(3, 3), SourceRange(4, 6)), paragraphs.map { it.sourceRange })
            assertEquals(listOf("لا", "", "لا"), paragraphs.flatMap { it.lines }.map { it.displayText(sadr).text })
        }
    }

    @Test fun hardBreakInEitherHalfStacksTheWholePoem() {
        val verses = listOf(Verse("لا", "لا"), Verse("لا", "لا\r\nلا"))
        val result = layoutArabicPoem(verses, 500.0, paint)
        assertEquals(PoemMode.STACKED, result.mode)
        assertEquals(listOf(SourceRange(0, 2), SourceRange(4, 6)),
            result.verses[1].ajz.paragraphs.map { it.sourceRange })
    }
}
