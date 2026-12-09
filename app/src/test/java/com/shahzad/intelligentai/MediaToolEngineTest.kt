package com.shahzad.intelligentai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaToolEngineTest {
    @Test
    fun sourceAnalyzerRejectsNonHttpSchemes() {
        val error = runCatching { MediaToolEngine.analyzeVideoSource("file:///sdcard/video.mp4") }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun sourceAnalyzerDoesNotTreatWebPageAsDirectMedia() {
        val result = MediaToolEngine.analyzeVideoSource("https://example.com/watch/video")
        assertEquals("unknown", result.extension)
        assertTrue(!result.likelyStreamable)
    }

    @Test
    fun timestampParserSupportsSecondsAndClockFormats() {
        assertEquals(12_000L, MediaToolEngine.parseTimestampMs("12"))
        assertEquals(12_000L, MediaToolEngine.parseTimestampMs("12 Seconds"))
        assertEquals(62_000L, MediaToolEngine.parseTimestampMs("01:02"))
        assertEquals(3_723_500L, MediaToolEngine.parseTimestampMs("01:02:03.5"))
        assertEquals(0L, MediaToolEngine.parseTimestampMs(""))
    }

    @Test(expected = IllegalArgumentException::class)
    fun timestampParserRejectsInvalidClockValues() {
        MediaToolEngine.parseTimestampMs("01:75")
    }

    @Test(expected = IllegalArgumentException::class)
    fun timestampParserRejectsOutOfRangeSeek() {
        MediaToolEngine.parseTimestampMs("604801")
    }

    @Test
    fun srtSkipsBlankLinesAndKeepsSequentialIndexes() {
        val result = MediaToolEngine.buildSrt(listOf("First", " ", "Second"), startSeconds = 2, secondsPerLine = 3)
        assertTrue(result.startsWith("1\n00:00:02,000 --> 00:00:05,000\nFirst"))
        assertTrue(result.contains("\n\n2\n00:00:05,000 --> 00:00:08,000\nSecond"))
    }

    @Test
    fun srtRejectsAllBlankLines() {
        val error = runCatching { MediaToolEngine.buildSrt(listOf(" ", "\t")) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun srtRejectsNegativeStartTime() {
        val error = runCatching { MediaToolEngine.buildSrt(listOf("Hello"), startSeconds = -1) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }
}
