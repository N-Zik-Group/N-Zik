package app.n_zik.android.feature.maintenance.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

import app.n_zik.android.R

class MaintenanceIncidentMappingTest {
    @Test
    fun debugLogsOffMapsToOff() {
        val row = debugLogsRow(false, false)

        assertEquals(R.string.maintenance_debug_off, row.baseResId)
        assertFalse(row.restartNeeded)
    }

    @Test
    fun debugLogsOnWithLogFileMapsToPlainOn() {
        val row = debugLogsRow(true, true)

        assertEquals(R.string.maintenance_debug_on, row.baseResId)
        assertFalse(row.restartNeeded)
    }

    @Test
    fun debugLogsOnWithoutLogFileFlagsRestartNeeded() {
        val row = debugLogsRow(true, false)

        assertEquals(R.string.maintenance_debug_on, row.baseResId)
        assertTrue(row.restartNeeded)
    }

    private fun crashBlock(timestamp: String, stackLine: String, causedBy: String? = null) = buildString {
        appendLine(timestamp)
        appendLine()
        appendLine("N-Zik Crash Report")
        appendLine()
        appendLine("Device: test device")
        appendLine()
        appendLine("Stacktrace:")
        appendLine("=".repeat(50))
        appendLine()
        appendLine(stackLine)
        appendLine("\tat com.example.App.main(App.kt:1)")
        if (causedBy != null) {
            appendLine()
            appendLine("Caused by: $causedBy")
            appendLine("\tat com.example.App.root(App.kt:2)")
        }
    }

    @Test
    fun singleCrashBlockParsesTimestampAndFirstStackLine() {
        val block = crashBlock("2026-09-26T14:30:45.123", "java.lang.RuntimeException: Boom")

        val parsed = parseLastCrashBlock(block)

        assertEquals("2026-09-26T14:30:45.123", parsed?.first)
        assertEquals("java.lang.RuntimeException: Boom", parsed?.second)
    }

    @Test
    fun lastCrashBlockWinsOverEarlierOnes() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            crashBlock("2026-09-26T14:30:45.123", "java.lang.IllegalStateException: Second")

        val parsed = parseLastCrashBlock(content)

        assertEquals("2026-09-26T14:30:45.123", parsed?.first)
        assertEquals("java.lang.IllegalStateException: Second", parsed?.second)
    }

    @Test
    fun crashBlockWithoutTimestampDoesNotParse() {
        assertNull(parseLastCrashBlock(crashBlock("not a timestamp", "java.lang.RuntimeException: Boom").lines().drop(1).joinToString("\n")))
    }

    @Test
    fun crashBlockWithoutStacktraceDoesNotParse() {
        val content = buildString {
            appendLine("2026-09-26T14:30:45.123")
            appendLine()
            appendLine("N-Zik Crash Report")
            appendLine()
            appendLine("Device: test device")
        }

        assertNull(parseLastCrashBlock(content))
    }

    @Test
    fun stacktraceWithoutAReadableLineDoesNotParse() {
        val content = buildString {
            appendLine("2026-09-26T14:30:45.123")
            appendLine()
            appendLine("Stacktrace:")
            appendLine("=".repeat(50))
            appendLine()
        }

        assertNull(parseLastCrashBlock(content))
    }

    @Test
    fun countCrashBlocksCountsEveryCompleteBlock() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            crashBlock("2026-09-26T14:30:45.123", "java.lang.IllegalStateException: Second")

        assertEquals(2, countCrashBlocks(content.lineSequence()))
    }

    @Test
    fun countCrashBlocksIgnoresABlockCutOffWithoutStacktrace() {
        // A timestamp flushed by a brutal kill but the Stacktrace: marker missing:
        // the truncated block is not a complete crash record
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            buildString {
                appendLine("2026-09-26T14:30:45.123")
                appendLine()
                appendLine("N-Zik Crash Report")
            }

        assertEquals(1, countCrashBlocks(content.lineSequence()))
    }

    @Test
    fun countAtBootAcceptsASinglePassAndIgnoresTheIncompleteTail() {
        val lines = sequence {
            yield("Stacktrace:")
            repeat(1_024) {
                yield("2026-12-27T18:12:34.120Z")
                yield("Stacktrace:")
                yield("java.lang.IllegalArgumentException")
            }
            yield("2026-12-27T18:12:35")
            yield("2026-12-27T18:12:36")
            yield("  Stacktrace:  ")
            yield("2026-12-27T18:12:37")
            yield("Stacktrace: missing marker")
        }
        assertEquals(1_026, countCrashBlocks(lines.constrainOnce()))
    }

    @Test
    fun countCrashBlocksIsZeroForEmptyContent() {
        assertEquals(0, countCrashBlocks("".lineSequence()))
    }

    // A trailing block cut off by a brutal process death must not hide the previous
    // complete block (the crash row must not report "None" while an older block is

    // still readable).

    @Test
    fun aPartialLastBlockFallsBackToThePreviousCompleteBlock() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            buildString {
                appendLine("2026-09-26T14:30:45.123")
                appendLine()
                appendLine("N-Zik Crash Report")
            }

        val parsed = parseLastCrashBlock(content)

        assertEquals("2026-09-01T10:00:00.000", parsed?.first)
        assertEquals("java.lang.RuntimeException: First", parsed?.second)
    }

    @Test
    fun aMarkerWithoutAStackLineFallsBackToThePreviousCompleteBlock() {
        val content = crashBlock("2026-09-01T10:00:00.000", "java.lang.RuntimeException: First") +
            buildString {
                appendLine("2026-09-26T14:30:45.123")
                appendLine("Stacktrace:")
                appendLine("=".repeat(50))
            }

        val parsed = parseLastCrashBlock(content)

        assertEquals("2026-09-01T10:00:00.000", parsed?.first)
        assertEquals("java.lang.RuntimeException: First", parsed?.second)
    }

    @Test
    fun aSinglePartialBlockParsesNothing() {
        val content = buildString {
            appendLine("2026-09-26T14:30:45.123")
            appendLine("Stacktrace:")
        }

        assertNull(parseLastCrashBlock(content))
    }
}
