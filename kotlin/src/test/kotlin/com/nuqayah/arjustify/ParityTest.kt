package com.nuqayah.arjustify

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParityTest {
    private data class Candidates(val style: String, val text: String, val points: List<Point>)
    private data class Entry(val offset: Int, val priority: Int, val widths: List<Double>)
    private data class Allocation(
        val name: String, val natural: Double, val target: Double, val points: List<Entry>,
        val insertions: List<Insertion>
    )
    private data class Line(val text: String, val display: String, val residual: Double, val insertions: List<Insertion>)
    private data class Fitting(
        val style: String, val target: Double, val wordAdvances: Map<String, Double>,
        val lineAdvances: Map<String, Double>, val lines: List<Line>
    )
    private data class Fixtures(val candidates: List<Candidates>, val allocations: List<Allocation>, val fitting: Fitting)

    private val fixtures = javaClass.getResourceAsStream("/native-parity.json")!!.reader().use {
        Gson().fromJson(it, Fixtures::class.java)
    }

    @Test fun sharedCandidates() {
        for ((style, text, points) in fixtures.candidates) {
            assertEquals("$style: $text", points, kashidaPoints(text, Style.valueOf(style.uppercase())))
        }
    }

    @Test fun sharedAllocations() {
        for (row in fixtures.allocations) {
            val widths = row.points.associate { it.offset to it.widths }
            val points = row.points.map { Point(it.offset, it.priority) }
            val result = allocate(points, row.natural, row.target) { point, count -> widths.getValue(point.offset)[count] }
            assertEquals(row.name, row.insertions, result)
        }
    }

    @Test fun sharedFittingMeasuresActualGapsAndRollsBackOnlyTheOverflowingLine() {
        val row = fixtures.fitting
        val measured = mutableListOf<String>()
        val wordMeasurements = mutableMapOf<String, Int>()
        val measurer = LineMeasurer(
            { measured += it; row.lineAdvances[it] },
            { wordMeasurements[it] = (wordMeasurements[it] ?: 0) + 1; row.wordAdvances[it] }
        )
        for (line in row.lines) {
            val result = fitLine(line.text, row.target, measurer, Style.valueOf(row.style.uppercase()))
            assertEquals(line.display, result.displayText(line.text).text)
            assertEquals(line.insertions, result.insertions)
            assertEquals(line.residual, result.residualWidth, 0.0)
        }
        assertTrue("بـببـط  لا" in measured)
        assertEquals(1, wordMeasurements["بببط"])
    }
}
