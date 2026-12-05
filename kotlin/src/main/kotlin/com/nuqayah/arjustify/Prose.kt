package com.nuqayah.arjustify

import android.graphics.Canvas
import android.graphics.Paint
import android.icu.text.Bidi
import android.icu.text.BreakIterator
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.ReplacementSpan
import java.util.Locale
import kotlin.math.abs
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

private fun positiveFinite(value: Float): Double =
    value.toDouble().let { if (it.isFinite() && it > 0.0) it else 0.0 }

private fun unwrapped(display: DisplayText, paint: TextPaint, direction: BaseDirection): StaticLayout? {
    var gapWidth = 0
    val text: CharSequence = if (display.gaps.isEmpty()) display.text else SpannableString(display.text).apply {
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
        gapWidth = assigned
    }
    val textSize = positiveFinite(paint.textSize)
    val scaleX = maxOf(1.0, positiveFinite(abs(paint.textScaleX)))
    val letterExtra = positiveFinite(paint.letterSpacing) * textSize
    val wordExtra = if (Build.VERSION.SDK_INT >= 29) positiveFinite(paint.wordSpacing) else 0.0
    val perChar = textSize * scaleX * 2.0 + letterExtra + wordExtra
    val tabs = text.count { it == '\t' }
    val estimate = ceil(perChar * text.length + 20.0 * tabs + maxOf(0, gapWidth))
        .coerceIn(0.0, (Int.MAX_VALUE - 1).toDouble()).toInt() + 1

    fun probe(provisionalWidth: Int): StaticLayout = layout(text, paint, provisionalWidth, direction)
    fun fits(candidate: StaticLayout): Boolean = candidate.lineCount == 1 && candidate.getLineEnd(0) == text.length

    val first = probe(estimate)
    if (fits(first)) return first
    val firstEnd = first.getLineEnd(0)
    if (firstEnd > 0 && text[firstEnd - 1] == '\n') return null
    val wider = (estimate.toLong() * 4).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    if (wider > estimate) {
        val second = probe(wider)
        if (fits(second)) return second
    }
    return if (wider < Int.MAX_VALUE) probe(Int.MAX_VALUE).takeIf(::fits) else null
}

fun makeLineLayout(
    plan: LinePlan, source: String, paint: TextPaint, direction: BaseDirection = BaseDirection.RTL
): StaticLayout? = unwrapped(plan.displayText(source), paint, direction)

internal fun lineMeasurer(paint: TextPaint, direction: BaseDirection): LineMeasurer {
    fun advance(text: String) = unwrapped(DisplayText(text, emptyList()), paint, direction)?.getLineWidth(0)?.toDouble()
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
                makeLineLayout(it, paragraph, paint, direction)?.getLineWidth(0)?.toDouble()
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
