package com.nuqayah.arjustify

import android.graphics.Canvas
import android.graphics.Paint
import android.icu.text.Bidi
import android.icu.text.BreakIterator
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.ReplacementSpan
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

enum class BaseDirection { RTL, LTR }

data class ProseOptions(
    val style: Style = Style.SIMPLE,
    val justifyLastLine: Boolean = false,
    val direction: BaseDirection = BaseDirection.RTL,
    val enableKashidas: Boolean = true
)

data class ParagraphPlan(val sourceRange: SourceRange, val lines: List<LinePlan>, val useNativeLayout: Boolean)

internal val hardBreaks = Regex("""\r\n|[\r\n\u000B\u000C\u0085\u2028\u2029]""")
private fun layout(
    text: CharSequence, paint: TextPaint, width: Int, direction: BaseDirection,
    start: Int = 0, end: Int = text.length
): StaticLayout =
    StaticLayout.Builder.obtain(text, start, end, paint, width)
        .setTextDirection(if (direction == BaseDirection.RTL) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
        .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .build()

private class GapSpan(private val width: Int) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int = width
    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int,
                      x: Float, top: Int, y: Int, bottom: Int, paint: Paint) = Unit
}

private const val UNWRAPPED_WIDTH = 1 shl 20

private fun spanGaps(display: DisplayText, paint: TextPaint): CharSequence {
    if (display.gaps.isEmpty()) return display.text
    return SpannableString(display.text).apply {
        // ReplacementSpan measures in whole pixels, including the original space.
        val space = paint.measureText(" ")
        var ideal = 0.0
        var assigned = 0
        for ((range, extra) in display.gaps) {
            ideal += space + extra
            val next = floor(ideal).toInt()
            setSpan(GapSpan(next - assigned), range.start, range.start + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            assigned = next
        }
    }
}

private fun unwrapped(display: DisplayText, paint: TextPaint, direction: BaseDirection): StaticLayout? {
    val text = spanGaps(display, paint)
    val width = ceil(Layout.getDesiredWidth(text, paint).toDouble() + 20.0 * text.count { it == '\t' })
        .toInt().coerceIn(0, Int.MAX_VALUE - 1) + 1
    fun fullLine(provisionalWidth: Int): StaticLayout? =
        layout(text, paint, provisionalWidth, direction).takeIf { it.lineCount == 1 && it.getLineEnd(0) == text.length }

    // The estimate uses first-strong direction, not necessarily the drawing direction.
    return fullLine(width) ?: fullLine((width.toLong() * 2).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
}

private fun isPureArabicRtl(text: String): Boolean {
    if (text.isEmpty()) return false
    var afterSpace = true
    for (i in 0 until text.length) {
        val c = text[i]
        val letter = c in '\u0621'..'\u064A' || c in '\u066E'..'\u066F' || c in '\u0671'..'\u06D3' || c == '\u06D5'
        if (letter) {
            afterSpace = false
        } else if (c == ' ') {
            if (afterSpace || i == text.length - 1) return false
            afterSpace = true
        } else if (afterSpace || (c !in '\u064B'..'\u065F' && c != '\u0670' && c != '\u200C' && c != '\u200D')) {
            return false
        }
    }
    return !afterSpace
}

private fun measureUnwrapped(text: CharSequence, paint: TextPaint, direction: BaseDirection): Double? {
    if (text is String && isPureArabicRtl(text)) {
        return paint.getRunAdvance(text, 0, text.length, 0, text.length, true, text.length).toDouble()
    }
    fun fullLine(provisionalWidth: Int): StaticLayout? =
        layout(text, paint, provisionalWidth, direction).takeIf { it.lineCount == 1 && it.getLineEnd(0) == text.length }

    return (fullLine(UNWRAPPED_WIDTH) ?: fullLine(Int.MAX_VALUE))?.getLineWidth(0)?.toDouble()
}

fun makeLineLayout(
    plan: LinePlan, source: String, paint: TextPaint, direction: BaseDirection = BaseDirection.RTL
): StaticLayout? = unwrapped(plan.displayText(source), paint, direction)

internal fun lineMeasurer(paint: TextPaint, direction: BaseDirection): LineMeasurer {
    fun advance(text: String) = measureUnwrapped(text, paint, direction)
    val tatweelAvailable = paint.hasGlyph("ـ")
    return LineMeasurer(::advance) { text -> if (tatweelAvailable) advance(text) else null }
}

fun fitLine(text: String, widthPx: Double, paint: TextPaint, style: Style = Style.SIMPLE): LinePlan =
    fitLine(text, widthPx, lineMeasurer(paint, BaseDirection.RTL), style)

internal fun bidi(text: String, direction: BaseDirection) = Bidi().apply {
    setPara(text, if (direction == BaseDirection.RTL) 1 else 0, null)
}

internal fun preservesOrder(
    original: Bidi, display: DisplayText, plan: LinePlan, end: Int, direction: BaseDirection
): Boolean {
    val (start, visibleEnd) = plan.sourceRange
    if (end > original.getParagraph(start).limit) return false
    val originalLine = original.setLine(start, end)
    val reference = originalLine.visualMap.filter { it in 0 until visibleEnd - start }
        .map { it * 2 + (originalLine.getLevelAt(it).toInt() and 1) }
    val offsets = IntArray(display.text.length) { -1 }
    var generated = 0
    var insertion = 0
    for (i in start until visibleEnd) {
        plan.insertions.getOrNull(insertion)?.takeIf { it.offset == i }?.let {
            generated += it.count
            insertion++
        }
        offsets[i - start + generated] = i - start
    }
    // Android's measured paragraph sees a replacement object, not a space, at each span.
    val bidiText = if (display.gaps.isEmpty()) display.text else display.text.toCharArray().apply {
        for (gap in display.gaps) this[gap.range.start] = '\uFFFC'
    }.concatToString()
    val isolated = bidi(bidiText, direction)
    return reference == isolated.visualMap.asIterable().mapNotNull { index ->
        offsets.getOrNull(index)?.takeIf { it >= 0 }?.let { it * 2 + (isolated.getLevelAt(index).toInt() and 1) }
    }
}

fun justifyArabic(text: String, widthPx: Double, paint: TextPaint, options: ProseOptions = ProseOptions()): List<ParagraphPlan> =
    layoutParagraphs(text, widthPx, paint, options)

internal fun layoutParagraphs(
    text: String, width: Double, paint: TextPaint, options: ProseOptions?
): List<ParagraphPlan> {
    val ranges = buildList {
        var start = 0
        for (separator in hardBreaks.findAll(text)) {
            add(SourceRange(start, separator.range.first))
            start = separator.range.last + 1
        }
        add(SourceRange(start, text.length))
    }
    val direction = options?.direction ?: BaseDirection.RTL
    val measurer = lineMeasurer(paint, direction)
    val cache = mutableMapOf<String, Double?>()
    val breakWidth = floor(width).toInt().coerceAtLeast(0)
    return ranges.map { paragraphRange ->
        val origin = paragraphRange.start
        val paragraph = text.substring(origin, paragraphRange.end)
        var natural = layout(paragraph, paint, breakWidth, direction)
        var naturalEnd = paragraph.length
        var needsWindow = false
        var lastLineSpan = 32
        val original = bidi(paragraph, direction)
        val remaining = (if (options?.enableKashidas == true) candidates(paragraph, options.style) else emptyList()).listIterator()
        val lines = mutableListOf<LinePlan>()
        val graphemes = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(paragraph) }
        var start = 0
        fun rebuildWindow(from: Int) {
            var windowSize = maxOf(32, lastLineSpan * 4)
            while (true) {
                var candidateEnd = if (windowSize >= paragraph.length - from) paragraph.length else from + windowSize
                if (candidateEnd < paragraph.length && !graphemes.isBoundary(candidateEnd)) {
                    val nextBoundary = graphemes.following(candidateEnd)
                    candidateEnd = if (nextBoundary == BreakIterator.DONE) paragraph.length else nextBoundary
                }
                val candidate = layout(paragraph, paint, breakWidth, direction, start = from, end = candidateEnd)
                if (candidateEnd == paragraph.length || candidate.lineCount >= 3) {
                    natural = candidate
                    naturalEnd = candidateEnd
                    return
                }
                windowSize = minOf(paragraph.length - from, windowSize * 2)
            }
        }
        fun displayEnd(end: Int): Int {
            var visible = end
            if (end < paragraph.length) {
                while (visible > start) {
                    val previous = graphemes.preceding(visible)
                    if (previous != visible - 1 || paragraph[previous] !in " \t") break
                    visible = previous
                }
            }
            return visible
        }

        do {
            if (needsWindow || (naturalEnd < paragraph.length && natural.getLineForOffset(start) >= natural.lineCount - 2)) {
                rebuildWindow(start)
                needsWindow = false
            }
            val suggested = natural.getLineEnd(natural.getLineForOffset(start))
            var end = suggested
            if (!graphemes.isBoundary(end)) {
                val previous = graphemes.preceding(end)
                end = if (previous > start) previous else graphemes.following(start)
            }
            var visibleEnd = displayEnd(end)
            var measured = measurer.lineAdvance(paragraph.substring(start, visibleEnd))
            // Minikin breaks with paragraph context, but the drawing layout shapes the slice alone.
            while (measured != null && measured > width) {
                val previous = graphemes.preceding(visibleEnd)
                if (previous <= start) break
                end = previous
                visibleEnd = displayEnd(end)
                measured = measurer.lineAdvance(paragraph.substring(start, visibleEnd))
            }
            val range = SourceRange(start, visibleEnd)
            val expand = options != null && (end < paragraph.length || options.justifyLastLine)
            val points = if (expand) remaining.takeForLine(range) else emptyList()
            val fitted = fitSlice(paragraph, range, width, points, measurer, cache, natural = measured)
                ?: return@map ParagraphPlan(paragraphRange, emptyList(), useNativeLayout = true)
            val plan = if (expand) fitted.withExpandedGaps(paragraph, width) {
                measureUnwrapped(spanGaps(it.displayText(paragraph), paint), paint, direction)
            } ?: fitted else fitted
            if (visibleEnd > start && !preservesOrder(original, plan.displayText(paragraph), plan, end, direction)) {
                return@map ParagraphPlan(paragraphRange, emptyList(), useNativeLayout = true)
            }
            lines += plan.copy(
                sourceRange = SourceRange(origin + start, origin + visibleEnd),
                insertions = plan.insertions.map { it.copy(offset = origin + it.offset) },
                gaps = plan.gaps.map { (r, extra) -> WordGap(SourceRange(origin + r.start, origin + r.end), extra) }
            )
            lastLineSpan = maxOf(1, end - start)
            start = end
            if (end != suggested && end < paragraph.length) {
                needsWindow = true
            }
        } while (start < paragraph.length)
        ParagraphPlan(paragraphRange, lines, useNativeLayout = false)
    }
}
