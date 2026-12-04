package org.nuqayah.arjustify

import android.icu.text.BreakIterator
import java.util.Locale
import kotlin.math.abs

enum class Style { SIMPLE, NASKH, NASTALIQ }

internal data class Point(val offset: Int, val priority: Int)

internal class Rule(
    val minLength: Int, val maxLength: Int, val floor: Int, val edges: Int,
    val tokens: Array<IntArray>, val weights: IntArray
)

private val androidRuntime = System.getProperty("java.vm.name") == "Dalvik"
private val hostClusters by lazy { Regex("\\X") }

private fun clusters(text: String): Sequence<IntRange> = sequence {
    if (androidRuntime) {
        val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
        iterator.setText(text)
        var start = iterator.first()
        while (true) {
            val end = iterator.next()
            if (end == BreakIterator.DONE) break
            yield(start until end)
            start = end
        }
    } else {
        for (match in hostClusters.findAll(text)) yield(match.range)
    }
}

private data class Grapheme(val base: Int, val end: Int, val group: Int, val markSeat: Boolean, val type: Int) {
    var form = 0
    val joins get() = type in 1..4
}

// Return the table index, or -1 for an unlisted (non-joining) scalar.
private fun joiningIndex(code: Int): Int {
    var low = 0
    var high = joiningRanges.size / 4
    while (low < high) {
        val mid = (low + high) / 2
        val i = mid * 4
        when {
            code < joiningRanges[i] -> high = mid
            code > joiningRanges[i + 1] -> low = mid + 1
            else -> return i
        }
    }
    return -1
}

private fun joiningType(index: Int) = if (index < 0) 0 else joiningRanges[index + 2]

internal fun kashidaPoints(text: String, style: Style): List<Point> {
    val graphemes = clusters(text).map { range ->
        val base = text.codePointAt(range.first)
        val info = joiningIndex(base)
        var type = joiningType(info)
        var tailTypes = 0
        var i = range.first + Character.charCount(base)
        while (i <= range.last) {
            val scalar = text.codePointAt(i)
            tailTypes = tailTypes or (1 shl joiningType(joiningIndex(scalar)))
            i += Character.charCount(scalar)
        }
        if (tailTypes and 1 != 0) {
            if (type == 3 || type == 4) type = 1
            else if (type == 2 || type == 5) type = 0
        } else if (type == 3 && tailTypes and (1 shl 4) != 0) {
            type = 4
        }
        Grapheme(base, range.last + 1, if (info < 0) 0 else joiningRanges[info + 3],
            base == 0x640 && tailTypes and (1 shl 5) != 0, type)
    }.toList()

    for ((i, g) in graphemes.withIndex()) {
        if (!g.joins) continue
        val prev = graphemes.getOrNull(i - 1)
        val next = graphemes.getOrNull(i + 1)
        val right = g.type != 2 && prev != null && prev.joins && prev.type != 1
        val left = g.type != 1 && next != null && next.joins && next.type != 2
        g.form = if (right) { if (left) 2 else 3 } else { if (left) 1 else 0 }
    }
    val points = mutableListOf<Point>()
    val run = mutableListOf<Int>()
    fun flush() {
        if (run.size >= 2) points += resolveRun(graphemes, run, builtins[style.ordinal])
        run.clear()
    }
    for ((i, g) in graphemes.withIndex()) {
        if (g.type == 5 || g.markSeat) continue
        if (!g.joins) {
            flush()
        } else {
            if (run.isNotEmpty() && (graphemes[run.last()].type == 1 || g.type == 2)) flush()
            run += i
        }
    }
    flush()
    return points
}

private fun resolveRun(graphemes: List<Grapheme>, run: List<Int>, rules: Array<Rule>): List<Point> {
    val priorities = IntArray(run.size - 1) { -1 }
    for (rule in rules) {
        if (run.size !in rule.minLength..rule.maxLength) continue
        val lastStart = run.size - rule.tokens.size
        for (start in 0..lastStart) {
            if (rule.edges and 1 != 0 && start != 0) continue
            if (rule.edges and 2 != 0 && (start != lastStart || graphemes[run.last()].type == 4)) continue
            if (!rule.tokens.indices.all { i ->
                val g = graphemes[run[start + i]]
                val token = rule.tokens[i]
                token.isEmpty() || -g.base in token || g.group * 4 + g.form in token
            }) continue
            for (i in rule.weights.indices step 3) {
                val point = start + rule.weights[i] - 1
                if (point in priorities.indices) {
                    priorities[point] = maxOf(rule.weights[i + 2], rule.weights[i + 1] - abs(run.size - rule.floor))
                }
            }
        }
    }
    return priorities.asSequence().mapIndexedNotNull { point, priority ->
        if (priority < 0) null else {
            var i = run[point]
            while (graphemes.getOrNull(i + 1)?.markSeat == true) i++
            Point(graphemes[i].end, priority)
        }
    }.toList()
}
