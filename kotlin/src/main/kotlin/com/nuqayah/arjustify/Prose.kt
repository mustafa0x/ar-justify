package com.nuqayah.arjustify

import android.graphics.Canvas
import android.graphics.Paint
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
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
    text: CharSequence, paint: TextPaint, width: Int, direction: BaseDirection, start: Int = 0
): StaticLayout =
    StaticLayout.Builder.obtain(text, start, text.length, paint, width)
        .setTextDirection(if (direction == BaseDirection.RTL) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
        .setBreakStrategy(Layout.BREAK_STRATEGY_SIMPLE)
        .setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_NONE)
        .build()

private class GapSpan(private val width: Int) : ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int = width
    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int,
                      x: Float, top: Int, y: Int, bottom: Int, paint: Paint) = Unit
}

private fun unwrapped(display: DisplayText, paint: TextPaint, direction: BaseDirection): StaticLayout? {
    val text = if (display.gaps.isEmpty()) display.text else SpannableString(display.text).apply {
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
    val width = ceil(Layout.getDesiredWidth(text, paint).toDouble() + 20.0 * text.count { it == '\t' })
        .toInt().coerceIn(0, Int.MAX_VALUE - 1) + 1
    fun fullLine(provisionalWidth: Int): StaticLayout? =
        layout(text, paint, provisionalWidth, direction).takeIf { it.lineCount == 1 && it.getLineEnd(0) == text.length }

    // The estimate uses first-strong direction, not necessarily the drawing direction.
    return fullLine(width) ?: fullLine((width.toLong() * 2).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
}

fun makeLineLayout(
    plan: LinePlan, source: String, paint: TextPaint, direction: BaseDirection = BaseDirection.RTL
): StaticLayout? {
    val display = plan.contextualText?.let { DisplayText(it, emptyList()) } ?: plan.displayText(source)
    return unwrapped(display, paint, direction)
}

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

private fun contextualText(paragraph: String, bidi: Bidi, range: SourceRange, end: Int): String? {
    val (start, visibleEnd) = range
    if (start == visibleEnd || end > bidi.getParagraph(start).limit) return null
    val line = bidi.setLine(start, end)
    val base = line.paraLevel.toInt()
    return buildString {
        var level = base
        var offset = 0
        while (offset < visibleEnd - start) {
            val run = line.getLogicalRun(offset)
            // StaticLayout resolves an isolated slice again. Encode the original
            // levels as overrides, raised by two so even the base run is explicit.
            val target = run.embeddingLevel.toInt() + 2
            while (level > target) {
                append('\u202C')
                level--
            }
            while (level < target) {
                level++
                append(if (level % 2 == 0) '\u202D' else '\u202E')
            }
            val limit = minOf(run.limit, visibleEnd - start)
            while (offset < limit) {
                val char = paragraph[start + offset++]
                if (!UCharacter.hasBinaryProperty(char.code, UProperty.BIDI_CONTROL)) append(char)
            }
        }
        repeat(level - base) { append('\u202C') }
    }
}

private data class FrozenLine(val range: SourceRange, val end: Int, val measured: Double?)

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
        val original = bidi(paragraph, direction)
        val frozen = mutableListOf<FrozenLine>()
        var snapped = false
        val graphemes = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(paragraph) }
        var start = 0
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
            val suggested = natural.getLineEnd(natural.getLineForOffset(start))
            var end = suggested
            if (!graphemes.isBoundary(end)) {
                snapped = true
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
            frozen += FrozenLine(SourceRange(start, visibleEnd), end, measured)
            start = end
            if (end != suggested && end < paragraph.length) {
                natural = layout(paragraph, paint, breakWidth, direction, start = end)
            }
        } while (start < paragraph.length)

        fun fallback(): ParagraphPlan {
            if (!snapped) return ParagraphPlan(paragraphRange, emptyList(), useNativeLayout = true)
            val contextual = frozen.map { (range, end, measured) ->
                val slice = contextualText(paragraph, original, range, end)
                val advance = if (slice == null) measured else measurer.lineAdvance(slice)
                LinePlan(SourceRange(origin + range.start, origin + range.end), emptyList(),
                    maxOf(0.0, width - (advance ?: width)), emptyList()).apply { contextualText = slice }
            }
            return ParagraphPlan(paragraphRange, contextual, useNativeLayout = false)
        }

        val remaining = (if (options?.enableKashidas == true) candidates(paragraph, options.style) else emptyList()).listIterator()
        val lines = mutableListOf<LinePlan>()
        for ((range, end, measured) in frozen) {
            val expand = options != null && (end < paragraph.length || options.justifyLastLine)
            val points = if (expand) remaining.takeForLine(range) else emptyList()
            val fitted = fitSlice(paragraph, range, width, points, measurer, cache, natural = measured)
                ?: return@map fallback()
            val plan = if (expand) fitted.withExpandedGaps(paragraph, width) {
                makeLineLayout(it, paragraph, paint, direction)?.getLineWidth(0)?.toDouble()
            } ?: fitted else fitted
            if (range.end > range.start && !preservesOrder(original, plan.displayText(paragraph), plan, end, direction)) {
                return@map fallback()
            }
            lines += plan.copy(
                sourceRange = SourceRange(origin + range.start, origin + range.end),
                insertions = plan.insertions.map { it.copy(offset = origin + it.offset) },
                gaps = plan.gaps.map { (r, extra) -> WordGap(SourceRange(origin + r.start, origin + r.end), extra) }
            )
        }
        ParagraphPlan(paragraphRange, lines, useNativeLayout = false)
    }
}
