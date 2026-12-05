package com.nuqayah.arjustify

import android.graphics.Paint
import android.text.TextPaint
import androidx.test.filters.SdkSuppress
import org.junit.Assert.*
import org.junit.Test

@SdkSuppress(maxSdkVersion = 28)
class LegacyBidiTest {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 32f }

    @Test fun proseKeepsParagraphRangesForNativeLayout() {
        val paragraphs = justifyArabic("بسم\r\n\r\nلا", 300.0, paint, ProseOptions(justifyLastLine = true))
        assertEquals(listOf(SourceRange(0, 3), SourceRange(5, 5), SourceRange(7, 9)), paragraphs.map { it.sourceRange })
        assertTrue(paragraphs.all { it.useNativeLayout && it.lines.isEmpty() })
    }

    @Test fun pairedPoetryFallsBackOnlyForTheStretchedHalf() {
        val result = layoutArabicPoem(listOf(Verse("بسم", "لا")), 300.0, paint, PoemOptions(stretchEm = 1.0))
        assertEquals(PoemMode.PAIRED, result.mode)
        val verse = result.verses.single()
        val sadr = verse.sadr.paragraphs.single()
        assertTrue(sadr.useNativeLayout)
        assertTrue(sadr.lines.isEmpty())
        val ajz = verse.ajz.paragraphs.single()
        assertFalse(ajz.useNativeLayout)
        assertEquals("لا", ajz.lines.single().displayText("لا").text)
    }
}
