package com.nuqayah.arjustify

class LineMeasurer(
    val lineAdvance: (String) -> Double?,
    val wordAdvance: (String) -> Double?
)

data class SourceRange(val start: Int, val end: Int)
data class Insertion(val offset: Int, val count: Int)
data class WordGap(val range: SourceRange, val extraAdvance: Double)
data class DisplayText(val text: String, val gaps: List<WordGap>)

data class LinePlan(
    val sourceRange: SourceRange,
    val insertions: List<Insertion>,
    val residualWidth: Double,
    val gaps: List<WordGap>
) {
    fun displayText(source: String): DisplayText {
        val text = buildString {
            var start = sourceRange.start
            for ((offset, count) in insertions) {
                append(source, start, offset)
                append("ـ".repeat(count))
                start = offset
            }
            append(source, start, sourceRange.end)
        }
        fun translated(offset: Int) = offset - sourceRange.start +
            insertions.asSequence().takeWhile { it.offset <= offset }.sumOf { it.count }
        return DisplayText(text, gaps.map { (range, extra) ->
            WordGap(SourceRange(translated(range.start), translated(range.end)), extra)
        })
    }
}

internal data class Candidate(val point: Point, val token: SourceRange)

// ECMAScript whitespace, not the platform's whitespace class.
internal const val nonWhitespace = """[^\u0009-\u000D\u0020\u00A0\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u3000\uFEFF]"""
private val tokens = Regex("$nonWhitespace+")

internal fun candidates(text: String, style: Style): List<Candidate> {
    val ranges = tokens.findAll(text).map { SourceRange(it.range.first, it.range.last + 1) }.toList()
    var i = 0
    return kashidaPoints(text, style).mapNotNull { point ->
        while (i < ranges.size && ranges[i].end <= point.offset) i++
        ranges.getOrNull(i)?.takeIf { it.start < point.offset }?.let { Candidate(point, it) }
    }
}

internal fun ListIterator<Candidate>.takeForLine(range: SourceRange): List<Candidate> = buildList {
    while (hasNext()) {
        val candidate = next()
        if (candidate.point.offset >= range.end) {
            previous()
            break
        }
        if (candidate.token.start >= range.start && candidate.token.end <= range.end) add(candidate)
    }
}

private val wordGaps = Regex("""(?<=$nonWhitespace) +(?=$nonWhitespace)""")

internal fun LinePlan.withExpandedGaps(source: String, target: Double, measure: (LinePlan) -> Double?): LinePlan? {
    if (residualWidth <= 0) return null
    val (start, end) = sourceRange
    val gaps = wordGaps.findAll(source.substring(start, end))
        .map { SourceRange(start + it.range.first, start + it.range.last + 1) }.toList()
    if (gaps.isEmpty()) return null

    var low = 0.0
    var high = residualWidth
    val cap = 2 * residualWidth
    var extra = residualWidth / gaps.size
    repeat(18) { trial ->
        val spaced = copy(gaps = gaps.map { WordGap(it, extra) })
        val measured = measure(spaced)
        if (measured != null && target - measured in 0.0..1.0) {
            return spaced.copy(residualWidth = target - measured)
        }
        val tooNarrow = measured != null && measured < target
        if (tooNarrow) low = extra else high = extra
        if (low >= high) {
            // A tab can absorb even the full nominal shortfall.
            if (!tooNarrow || high >= cap) return null
            high = cap
            extra = high
        } else {
            extra = if (trial == 0 && tooNarrow) high else (low + high) / 2
        }
    }
    return null
}

internal fun allocate(
    points: List<Point>, natural: Double, target: Double, advance: (Point, Int) -> Double?
): List<Insertion> {
    val limit = target - 0.5
    if (points.isEmpty() || natural >= limit) return emptyList()
    var active = points
        .sortedWith(compareByDescending<Point> { it.priority }.thenByDescending { it.offset })
        .map { it to null as Double? }
    var width = natural
    val counts = mutableMapOf<Int, Int>()
    for (round in 1..6) {
        val next = mutableListOf<Pair<Point, Double?>>()
        for ((point, previous) in active) {
            val before = previous ?: advance(point, round - 1) ?: continue
            val after = advance(point, round) ?: continue
            val added = after - before
            if (added > 0 && width + added <= limit) {
                width += added
                counts[point.offset] = round
                next += point to after
                if (width >= limit) break
            }
        }
        if (next.isEmpty() || width >= limit) break
        active = next
    }
    return counts.entries.sortedBy { it.key }.map { Insertion(it.key, it.value) }
}

internal fun fitSlice(
    text: String, range: SourceRange, width: Double, candidates: List<Candidate>,
    measurer: LineMeasurer, cache: MutableMap<String, Double?>,
    natural: Double? = measurer.lineAdvance(text.substring(range.start, range.end))
): LinePlan? {
    if (natural == null || !natural.isFinite()) return null
    val unchanged = LinePlan(range, emptyList(), maxOf(0.0, width - natural), emptyList())
    if (candidates.isEmpty() || natural >= width - 0.5) return unchanged

    val words = mutableMapOf<Int, Pair<String, String>>()
    val points = candidates.map { (point, token) ->
        words[point.offset] = text.substring(token.start, point.offset) to text.substring(point.offset, token.end)
        point
    }
    val insertions = allocate(points, natural, width) { point, count ->
        val (before, after) = words.getValue(point.offset)
        val variant = before + "ـ".repeat(count) + after
        if (!cache.containsKey(variant)) cache[variant] = measurer.wordAdvance(variant)
        cache[variant]
    }
    if (insertions.isEmpty()) return unchanged

    val proposed = unchanged.copy(insertions = insertions)
    val verified = measurer.lineAdvance(proposed.displayText(text).text)
    if (verified == null || !(verified > natural && verified <= width)) return unchanged
    return proposed.copy(residualWidth = width - verified)
}

fun fitLine(text: String, widthPx: Double, measurer: LineMeasurer, style: Style = Style.SIMPLE): LinePlan {
    val range = SourceRange(0, text.length)
    return fitSlice(text, range, widthPx, candidates(text, style), measurer, mutableMapOf())
        ?: LinePlan(range, emptyList(), 0.0, emptyList())
}
