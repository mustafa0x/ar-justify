package com.nuqayah.arjustify

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.test.filters.SdkSuppress
import org.junit.Assert.*
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class ProseTest {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 32f }
    private val naskhPaint by lazy {
        TextPaint(paint).apply { typeface = Typeface.createFromFile("/system/fonts/NotoNaskhArabicUI-Regular.ttf") }
    }
    private fun width(text: String) = lineMeasurer(paint, BaseDirection.RTL).lineAdvance(text)!!
    private fun drawAdvance(plan: LinePlan, text: String) = makeLineLayout(plan, text, paint)!!.getLineWidth(0).toDouble()

    @Test fun hardBreaksKeepBlankRowsAndSourceOffsets() {
        val text = "لا\r\n\r\nلا\rلا\nلا\u2028لا\u2029"
        val paragraphs = justifyArabic(text, 100.0, paint)
        assertEquals(listOf(SourceRange(0, 2), SourceRange(4, 4), SourceRange(6, 8), SourceRange(9, 11),
            SourceRange(12, 14), SourceRange(15, 17), SourceRange(18, 18)), paragraphs.map { it.sourceRange })
        assertEquals(listOf("لا", "", "لا", "لا", "لا", "لا", ""),
            paragraphs.flatMap { it.lines }.map { it.displayText(text).text })
    }

    @Test fun gapOnlyLinesReachMarginAndDefaultLastLineStaysNatural() {
        val text = "لا  لا لا لا لا لا"
        val target = width("لا  لا") + 4.75
        val lines = justifyArabic(text, target, paint).single().lines
        assertEquals(listOf(SourceRange(0, 6), SourceRange(7, 12), SourceRange(13, 18)), lines.map { it.sourceRange })
        assertTrue(lines.all { it.insertions.isEmpty() })
        assertEquals(listOf(SourceRange(2, 4)), lines[0].gaps.map { it.range })
        assertTrue(target - drawAdvance(lines[0], text) in 0.0..1.0)
        assertTrue(target - drawAdvance(lines[1], text) in 0.0..1.0)
        assertTrue(lines[2].gaps.isEmpty())
        val expanded = justifyArabic(text, target, paint, ProseOptions(justifyLastLine = true)).single().lines
        assertEquals(lines.map { it.sourceRange }, expanded.map { it.sourceRange })
        assertEquals(listOf(SourceRange(15, 16)), expanded[2].gaps.map { it.range })
        assertTrue(target - drawAdvance(expanded[2], text) in 0.0..1.0)
    }

    @Test fun equalGapSpacingSearchReachesMarginAroundTab() {
        val roboto = TextPaint(paint).apply { typeface = Typeface.createFromFile("/system/fonts/Roboto-Regular.ttf") }
        val text = "a a\ta a"
        val target = 111.0
        val options = ProseOptions(justifyLastLine = true, direction = BaseDirection.LTR)
        val paragraph = justifyArabic(text, target, roboto, options).single()
        assertFalse(paragraph.useNativeLayout)
        val line = paragraph.lines.single()
        assertEquals(text, line.displayText(text).text)
        assertEquals(listOf(SourceRange(1, 2), SourceRange(5, 6)), line.gaps.map { it.range })
        assertEquals(1, line.gaps.map { it.extraAdvance }.distinct().size)
        val actual = makeLineLayout(line, text, roboto, options.direction)!!.getLineWidth(0).toDouble()
        assertTrue("draws at $actual px", target - actual in 0.0..1.0)
    }

    @Test fun whitespaceAndGapCoordinatesWithInsertions() {
        val options = ProseOptions(justifyLastLine = true)
        val text = "  لا  لا\u00a0لا\ufeffلا  "
        val line = justifyArabic(text, width(text) + 12, paint, options).single().lines.single()
        assertEquals(text, line.displayText(text).text)
        assertEquals(listOf(SourceRange(4, 6)), line.gaps.map { it.range })

        val joined = "بسم لا  لا"
        val target = width(joined) + 27
        val decorated = justifyArabic(joined, target, paint, options).single().lines.single()
        val count = decorated.insertions.first().count
        assertEquals(listOf(SourceRange(3 + count, 4 + count), SourceRange(6 + count, 8 + count)),
            decorated.displayText(joined).gaps.map { it.range })
        assertTrue(target - drawAdvance(decorated, joined) in 0.0..1.0)
    }

    @Test fun disablingKashidasKeepsWordGapExpansion() {
        val text = "بسم  لا"
        val target = width(text) + 25.0
        val options = ProseOptions(justifyLastLine = true)
        val enabled = justifyArabic(text, target, paint, options).single().lines.single()
        val disabled = justifyArabic(text, target, paint, options.copy(enableKashidas = false)).single().lines.single()
        assertTrue(enabled.insertions.isNotEmpty())
        assertEquals(enabled.sourceRange, disabled.sourceRange)
        assertEquals(text, disabled.displayText(text).text)
        assertEquals(listOf(SourceRange(3, 5)), disabled.gaps.map { it.range })
        assertTrue(target - drawAdvance(disabled, text) in 0.0..1.0)
    }

    @Test fun overwideIsolatedArabicSliceRebreaksAtLastFittingGrapheme() {
        val naskh = naskhPaint
        val text = "بببببببببب"
        val target = 60.0
        val paragraph = justifyArabic(text, target, naskh, ProseOptions(justifyLastLine = true)).single()
        assertFalse(paragraph.useNativeLayout)
        assertEquals(text, paragraph.lines.joinToString("") { it.displayText(text).text })
        for (line in paragraph.lines) {
            val actual = makeLineLayout(line, text, naskh)!!.getLineWidth(0).toDouble()
            assertTrue("${line.sourceRange} draws at $actual px", actual <= target)
            assertTrue(line.insertions.isEmpty())
        }
        val firstEnd = paragraph.lines.first().sourceRange.end
        val longer = lineMeasurer(naskh, BaseDirection.RTL).lineAdvance(text.substring(0, firstEnd + 1))!!
        assertTrue(longer > target)
    }

    @Test fun rebreakUsesMovedCursorForNextRow() {
        val text = "بببببب"
        val target = 60.0
        val paragraph = justifyArabic(text, target, naskhPaint).single()
        assertFalse(paragraph.useNativeLayout)
        assertEquals(listOf(SourceRange(0, 4), SourceRange(4, 6)), paragraph.lines.map { it.sourceRange })
        for (plan in paragraph.lines) {
            assertTrue(makeLineLayout(plan, text, naskhPaint)!!.getLineWidth(0) <= target)
        }
    }

    @Test fun longParagraphWithRepeatedMovedBreaksMatchesExactSlices() {
        val text = "ب".repeat(200)
        val target = 60.0
        val paragraph = justifyArabic(text, target, naskhPaint).single()
        assertFalse(paragraph.useNativeLayout)
        assertEquals(text, paragraph.lines.joinToString("") { it.displayText(text).text })
        assertTrue(paragraph.lines.size >= 40)
        for (plan in paragraph.lines) {
            assertTrue(plan.insertions.isEmpty())
            assertTrue(makeLineLayout(plan, text, naskhPaint)!!.getLineWidth(0) <= target)
        }
    }

    @Test fun softWrapKeepsMarkedSpaceTogether() {
        val text = "ب \u0651ب"
        val paragraph = justifyArabic(text, 40.0, naskhPaint).single()
        assertFalse(paragraph.useNativeLayout)
        assertTrue(paragraph.lines.size > 1)
        val boundaries = setOf(0, 1, 3, 4)
        for (line in paragraph.lines) {
            assertTrue(line.sourceRange.start in boundaries)
            assertTrue(line.sourceRange.end in boundaries)
        }
        assertEquals(text, paragraph.lines.joinToString("") { it.displayText(text).text })
    }

    @Test fun nativeFallbackPreservesSourceAndWidthEvenIfAMarkedSpaceSplits() {
        val acrossIcuBoundary = "👋\u2067\u001C\u06631 \u0652"
        val cases = listOf(
            Triple("ب \u0652بa", 25, BaseDirection.LTR),
            Triple("ب \u0652ب\u20671\u2069", 43, BaseDirection.LTR),
            Triple("\u202D \u0652بج\u202C", 30, BaseDirection.RTL),
            Triple(acrossIcuBoundary, 33, BaseDirection.LTR)
        )
        for ((text, target, direction) in cases) {
            val paragraph = justifyArabic(text, target.toDouble(), naskhPaint, ProseOptions(direction = direction)).single()
            assertEquals(SourceRange(0, text.length), paragraph.sourceRange)
            // The ICU-boundary case can also produce drawable fixed ranges on newer Android.
            if (text != acrossIcuBoundary) assertTrue(paragraph.useNativeLayout)
            fun assertWidth(visible: CharSequence, advance: Float) {
                val limit = if (text == acrossIcuBoundary && (visible.toString() == "👋" || visible.toString() == "👋\u2067")) {
                    // A single naturally overwide emoji cannot be broken to fit.
                    maxOf(target.toFloat(), naskhPaint.measureText("👋"))
                } else target.toFloat()
                assertTrue("visible text '$visible' measures $advance px for $limit px", advance <= limit)
            }
            val drawnSource = if (paragraph.useNativeLayout) {
                assertTrue(paragraph.lines.isEmpty())
                val (start, end) = paragraph.sourceRange
                val layout = StaticLayout.Builder.obtain(text, start, end, naskhPaint, target)
                    .setTextDirection(if (direction == BaseDirection.LTR) TextDirectionHeuristics.LTR else TextDirectionHeuristics.RTL)
                    .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
                    .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
                    .build()
                (0 until layout.lineCount).joinToString("") { line ->
                    val lineStart = layout.getLineStart(line)
                    // The wrapped layout doesn't draw trailing break spaces, but they remain in the source.
                    assertWidth(layout.text.subSequence(lineStart, layout.getLineVisibleEnd(line)), layout.getLineMax(line))
                    layout.text.subSequence(lineStart, layout.getLineEnd(line))
                }
            } else {
                paragraph.lines.joinToString("") { plan ->
                    val layout = makeLineLayout(plan, text, naskhPaint, direction)!!
                    assertWidth(layout.text, layout.getLineWidth(0))
                    layout.text
                }
            }
            assertEquals(text, drawnSource)
        }
    }

    @Test fun splitTokenIsNeverElongatedAndSubClusterWidthStillAdvances() {
        val word = "بببببببببب"
        val lines = justifyArabic(word, width(word) * 0.55, paint, ProseOptions(justifyLastLine = true)).single().lines
        assertTrue(lines.size > 1)
        assertTrue(lines.all { it.insertions.isEmpty() })
        assertEquals(word, lines.joinToString("") { it.displayText(word).text })

        val clusters = "😺بّ"
        val tiny = justifyArabic(clusters, 0.1, paint).single().lines
        assertEquals(listOf(SourceRange(0, 2), SourceRange(2, 4)), tiny.map { it.sourceRange })
    }

    @Test fun mixedTextUsesParagraphFallbackOnlyWhenVisualOrderChanges() {
        val mixed = "قبل abc 12! بعد"
        val safe = justifyArabic(mixed, maxOf(width("قبل abc"), width("12! بعد")) + 2, paint).single()
        assertFalse(safe.useNativeLayout)
        assertEquals(listOf("قبل abc", "12! بعد"), safe.lines.map { it.displayText(mixed).text })

        val unsafe = justifyArabic("قبل abc - 123 بعد", width("ab") + 1, paint).single()
        assertTrue(unsafe.useNativeLayout)
        assertTrue(unsafe.lines.isEmpty())
    }

    @Test fun nativeLineCrossingIcuParagraphBoundaryFallsBack() {
        val text = "لا\u001Cلا"
        val paragraph = justifyArabic(text, 500.0, paint).single()
        assertEquals(SourceRange(0, text.length), paragraph.sourceRange)
        assertTrue(paragraph.useNativeLayout)
        assertTrue(paragraph.lines.isEmpty())
    }

    @Test fun ltrMixedLineWithTabRemainsDrawable() {
        val text = "abc\tقبل 12!"
        val options = ProseOptions(direction = BaseDirection.LTR)
        val paragraph = justifyArabic(text, 300.0, paint, options).single()
        assertFalse(paragraph.useNativeLayout)
        val layout = makeLineLayout(paragraph.lines.single(), text, paint, options.direction)!!
        assertEquals(text.length, layout.getLineEnd(0))
        assertEquals(1, layout.getParagraphDirection(0))
        assertTrue(layout.getPrimaryHorizontal(1) < layout.getPrimaryHorizontal(text.lastIndex))
    }

    @Test fun tabStopOverflowRollsBackOnlyTheAffectedLine() {
        val tabPaint = TextPaint(paint).apply { textSize = 24f }
        val measure = lineMeasurer(tabPaint, BaseDirection.RTL)
        val word = "بسم"
        val suffix = "\tلا"
        val first = word + suffix
        val target = measure.lineAdvance("بسـم" + suffix)!! - 0.25
        val wordBudget = measure.lineAdvance(word)!! + target - measure.lineAdvance(first)!!
        val proposed = fitLine(word, wordBudget, tabPaint).displayText(word).text
        assertNotEquals(word, proposed)
        assertEquals(0.25, measure.lineAdvance(proposed + suffix)!! - target, 0.001)

        val text = "$first $word"
        val paragraph = justifyArabic(text, target, tabPaint, ProseOptions(justifyLastLine = true)).single()
        assertFalse(paragraph.useNativeLayout)
        assertEquals(listOf(SourceRange(0, 6), SourceRange(7, 10)), paragraph.lines.map { it.sourceRange })
        assertEquals(first, paragraph.lines.first().displayText(text).text)
        val neighbor = paragraph.lines.last()
        assertTrue(neighbor.insertions.isNotEmpty())
        assertTrue(makeLineLayout(neighbor, text, tabPaint)!!.getLineWidth(0) <= target)
    }

    @Test fun kashidaLineStaysWithinBudgetAndDraws() {
        val text = "بسم"
        val target = width(text) + 25
        val plan = fitLine(text, target, paint)
        assertTrue(plan.insertions.isNotEmpty())
        val layout = makeLineLayout(plan, text, paint)!!
        assertTrue(layout.getLineWidth(0) > width(text))
        assertTrue(layout.getLineWidth(0) <= target)
        val bitmap = Bitmap.createBitmap(layout.width, layout.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        layout.draw(Canvas(bitmap))
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        assertTrue(pixels.count { it != Color.WHITE } > 10)
        bitmap.recycle()
    }

    @Test fun pureArabicMeasurementMatchesStaticLayoutExactly() {
        val samples = listOf(
            "بسم",
            "بسـم",
            "بِسْمِ اللَّهِ الرَّحْمَنِ الرَّحِيمِ",
            "ب‍ب ب‌ب",
            "عَجِبتُ لِمَن لَهُ قَدٌّ وَحَدٌّ"
        )
        val spacedPaint = TextPaint(naskhPaint).apply { letterSpacing = 0.05f }
        for (p in listOf(naskhPaint, spacedPaint)) {
            for (dir in listOf(BaseDirection.RTL, BaseDirection.LTR)) {
                val measurer = lineMeasurer(p, dir)
                for (sample in samples) {
                    val plan = LinePlan(SourceRange(0, sample.length), emptyList(), 0.0, emptyList())
                    val expected = makeLineLayout(plan, sample, p, dir)!!.getLineWidth(0).toDouble()
                    assertEquals("$sample ($dir)", expected, measurer.lineAdvance(sample)!!, 0.0)
                }
            }
        }
    }

    @Test fun ltrBehWithJoinerMeasurementMatchesStaticLayout() {
        val text = "ب\u200D"
        val plan = LinePlan(SourceRange(0, text.length), emptyList(), 0.0, emptyList())
        val expected = makeLineLayout(plan, text, naskhPaint, BaseDirection.LTR)!!.getLineWidth(0).toDouble()
        val actual = lineMeasurer(naskhPaint, BaseDirection.LTR).lineAdvance(text)!!
        assertEquals(expected, actual, 0.0)
    }

    @Test fun negativeWordSpacingMeasurementAgreesWithMakeLineLayout() {
        if (Build.VERSION.SDK_INT < 29) return
        val roboto = TextPaint(paint).apply {
            typeface = Typeface.createFromFile("/system/fonts/Roboto-Regular.ttf")
            wordSpacing = -measureText("a ") * 1.5f
        }
        val text = "a a a"
        val measured = lineMeasurer(roboto, BaseDirection.LTR).lineAdvance(text)
        val plan = LinePlan(SourceRange(0, text.length), emptyList(), 0.0, emptyList())
        val drawn = makeLineLayout(plan, text, roboto, BaseDirection.LTR)?.getLineWidth(0)?.toDouble()
        assertEquals(drawn, measured)
        val paragraph = justifyArabic(text, 100.0, roboto, ProseOptions(direction = BaseDirection.LTR)).single()
        if (!paragraph.useNativeLayout) {
            for (line in paragraph.lines) {
                assertNotNull(makeLineLayout(line, text, roboto, BaseDirection.LTR))
            }
        }
    }

    @Test fun movedBreakRebreaksUsingFullRemainderContext() {
        val text = "ب".repeat(6) + " " + "aa.".repeat(20) + "aa@aa"
        val target = 60.0
        val paragraph = justifyArabic(text, target, naskhPaint, ProseOptions(direction = BaseDirection.LTR)).single()
        assertFalse(paragraph.useNativeLayout)
        val firstEnd = paragraph.lines[0].sourceRange.end
        assertEquals(4, firstEnd)
        val fullRemainder = StaticLayout.Builder.obtain(text, firstEnd, text.length, naskhPaint, target.toInt())
            .setTextDirection(TextDirectionHeuristics.LTR)
            .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
            .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
            .build()
        // Line 1 (after the moved break at 4) starts at 4 ("بب"), line 2 starts at 7 ("aa.aa....")
        val secondLineStart = fullRemainder.getLineEnd(0)
        val expectedThirdEnd = fullRemainder.getLineEnd(1)
        assertEquals(secondLineStart, paragraph.lines[2].sourceRange.start)
        assertEquals(expectedThirdEnd, paragraph.lines[2].sourceRange.end)
    }

    @Test fun rtlMakeLineLayoutDrawsWithinTargetCanvasWidth() {
        val text = "بسم"
        val plan = justifyArabic(text, 100.0, naskhPaint).single().lines.single()
        val layout = makeLineLayout(plan, text, naskhPaint)!!
        assertTrue("RTL right edge ${layout.getLineRight(0)} exceeds 100px canvas", layout.getLineRight(0) <= 100f)
        val bitmap = Bitmap.createBitmap(100, layout.height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        layout.draw(Canvas(bitmap))
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()
        assertTrue("RTL line drew off-canvas", pixels.count { it != Color.WHITE } > 10)
    }

    @Test fun negativeLetterSpacingFallsBackInProseAndStacksPoetry() {
        val tight = TextPaint(paint).apply {
            letterSpacing = -(Layout.getDesiredWidth("a a a", paint) - 0.5f) / (4f * textSize)
        }
        val paragraph = justifyArabic("a a a", 200.0, tight).single()
        assertTrue(paragraph.useNativeLayout)
        assertTrue(paragraph.lines.isEmpty())
        val poem = layoutArabicPoem(listOf(Verse("a a a", "a")), 200.0, tight)
        assertEquals(PoemMode.STACKED, poem.mode)
    }
}
