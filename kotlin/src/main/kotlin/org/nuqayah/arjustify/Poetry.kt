package org.nuqayah.arjustify

import android.text.TextPaint

data class Verse(val sadr: String, val ajz: String)

data class PoemOptions(val style: Style = Style.SIMPLE, val gutterEm: Double = 2.5, val stretchEm: Double = 0.25)

enum class PoemMode { PAIRED, STACKED }
enum class RtlEdge { START, END }

data class HalfLayout(val alignment: RtlEdge, val paragraphs: List<ParagraphPlan>)
data class VerseLayout(val sadr: HalfLayout, val ajz: HalfLayout)
data class PoemLayout(
    val mode: PoemMode, val columnWidthPx: Double?, val gutterWidthPx: Double?, val verses: List<VerseLayout>
)

fun layoutArabicPoem(
    verses: List<Verse>, widthPx: Double, paint: TextPaint, options: PoemOptions = PoemOptions()
): PoemLayout {
    val gutter = options.gutterEm * paint.textSize
    val availableColumn = (widthPx - gutter) / 2
    val measurer = lineMeasurer(paint, BaseDirection.RTL)
    val naturalWidths = verses.flatMap { listOf(it.sadr, it.ajz) }.mapNotNull {
        if (hardBreaks.containsMatchIn(it)) null else measurer.lineAdvance(it)
    }
    val widest = naturalWidths.maxOrNull()
    if (naturalWidths.size == verses.size * 2 && widest != null && widest <= availableColumn) {
        val column = minOf(widest + maxOf(0.0, options.stretchEm) * paint.textSize, availableColumn)
        val cache = mutableMapOf<String, Double?>()
        fun half(text: String): HalfLayout {
            val range = SourceRange(0, text.length)
            val line = fitSlice(text, range, column, candidates(text, options.style), measurer, cache)
            val fallback = line.insertions.isNotEmpty() &&
                !preservesOrder(bidi(text, BaseDirection.RTL), line.displayText(text), line, text.length, BaseDirection.RTL)
            return HalfLayout(RtlEdge.START, listOf(ParagraphPlan(range, if (fallback) emptyList() else listOf(line), fallback)))
        }
        return PoemLayout(PoemMode.PAIRED, column, gutter,
            verses.map { (sadr, ajz) -> VerseLayout(half(sadr), half(ajz)) })
    }

    fun stacked(text: String, alignment: RtlEdge) = HalfLayout(
        alignment, layoutParagraphs(text, widthPx, paint, ProseOptions(), justify = false)
    )
    return PoemLayout(PoemMode.STACKED, null, null, verses.map { (sadr, ajz) ->
        VerseLayout(stacked(sadr, RtlEdge.START), stacked(ajz, RtlEdge.END))
    })
}
