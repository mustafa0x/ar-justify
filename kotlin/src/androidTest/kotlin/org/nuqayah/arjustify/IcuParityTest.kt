package org.nuqayah.arjustify

import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class IcuParityTest {
    @Test fun sharedCandidatesOnAndroidIcu() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val fixture = assets.open("native-parity.json").bufferedReader().use { JSONObject(it.readText()) }
        val candidates = fixture.getJSONArray("candidates")
        for (i in 0 until candidates.length()) {
            val row = candidates.getJSONObject(i)
            val text = row.getString("text")
            val style = Style.valueOf(row.getString("style").uppercase())
            val points = row.getJSONArray("points")
            val expected = (0 until points.length()).map {
                val point = points.getJSONObject(it)
                Point(point.getInt("offset"), point.getInt("priority"))
            }
            assertEquals("$style: $text", expected, kashidaPoints(text, style))
        }
    }
}
