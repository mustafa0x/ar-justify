package com.nuqayah.arjustify

import android.os.Build
import android.text.TextPaint

data class Verse(val sadr: String, val ajz: String)

data class PoemOptions(
    val style: Style = Style.SIMPLE,
    val gutterEm: Double = 2.5,
    val stretchEm: Double = 0.25,
    val enableKashidas: Boolean = true
)

enum class PoemMode { PAIRED, STACKED }
enum class RtlEdge { START, END }

data class HalfLayout(val alignment: RtlEdge, val paragraphs: List<ParagraphPlan>)
data class VerseLayout(val sadr: HalfLayout, val ajz: HalfLayout)
data class PoemLayout(
    val mode: PoemMode, val columnWidthPx: Double?, val gutterWidthPx: Double?, val verses: List<VerseLayout>
)

internal fun pairedColumnWidth(naturalWidths: List<Double?>, width: Double, gutter: Double, stretch: Double): Double? {
    if (naturalWidths.isEmpty()) return null
    val available = (width - gutter) / 2
    val widest = naturalWidths.maxOf { it ?: return null }
    return if (widest <= available) minOf(widest + maxOf(0.0, stretch), available) else null
}

fun layoutArabicPoem(
    verses: List<Verse>, widthPx: Double, paint: TextPaint, options: PoemOptions = PoemOptions()
): PoemLayout {
    val gutter = options.gutterEm * paint.textSize
    val measurer = lineMeasurer(paint, BaseDirection.RTL)
    val naturalCache = mutableMapOf<String, Double?>()
    val naturalWidths = verses.flatMap { listOf(it.sadr, it.ajz) }.map {
        if (hardBreaks.containsMatchIn(it)) null
        else naturalCache.getOrPut(it) { measurer.lineAdvance(it) }
    }
    val column = pairedColumnWidth(naturalWidths, widthPx, gutter, options.stretchEm * paint.textSize)
    if (column != null) {
        val cache = mutableMapOf<String, Double?>()
        fun half(text: String, natural: Double?): HalfLayout {
            val range = SourceRange(0, text.length)
            val points = if (options.enableKashidas) candidates(text, options.style) else emptyList()
            val line = fitSlice(text, range, column, points, measurer, cache, natural = natural)
            val fallback = line == null || (line.insertions.isNotEmpty() &&
                (Build.VERSION.SDK_INT < 29 ||
                    !preservesOrder(bidi(text, BaseDirection.RTL), line.displayText(text), line, text.length, BaseDirection.RTL)))
            return HalfLayout(RtlEdge.START, listOf(ParagraphPlan(range, if (fallback) emptyList() else listOfNotNull(line), fallback)))
        }
        return PoemLayout(PoemMode.PAIRED, column, gutter,
            verses.mapIndexed { i, (sadr, ajz) ->
                VerseLayout(half(sadr, naturalWidths[i * 2]), half(ajz, naturalWidths[i * 2 + 1]))
            })
    }

    fun stacked(text: String, alignment: RtlEdge) = HalfLayout(
        alignment, layoutParagraphs(text, widthPx, paint, options = null)
    )
    return PoemLayout(PoemMode.STACKED, null, null, verses.map { (sadr, ajz) ->
        VerseLayout(stacked(sadr, RtlEdge.START), stacked(ajz, RtlEdge.END))
    })
}
