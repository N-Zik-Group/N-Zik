package app.n_zik.android.core.rescue.snapshot

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.ByteArrayInputStream
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import app.n_zik.android.core.rescue.snapshot.RescueArchiveTestFixtures.roundTrip

internal object RescueFileFormatCases {
    fun `valid SQLite header is accepted`() {
        val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        assertTrue(RescueFiles.isValidSqliteHeader(header))
    }

    fun `header with extra bytes after magic is accepted`() {
        val header = "SQLite format 3\u0000EXTRA_DATA_HERE".toByteArray(Charsets.US_ASCII)
        assertTrue(RescueFiles.isValidSqliteHeader(header))
    }

    fun `non-SQLite header is rejected`() {
        val header = "This is not SQL".toByteArray(Charsets.US_ASCII)
        assertFalse(RescueFiles.isValidSqliteHeader(header))
    }

    fun `empty header is rejected`() {
        assertFalse(RescueFiles.isValidSqliteHeader(ByteArray(0)))
    }

    fun `short header is rejected`() {
        val header = "SQLite".toByteArray(Charsets.US_ASCII)
        assertFalse(RescueFiles.isValidSqliteHeader(header))
    }

    fun `random binary data is rejected`() {
        val header = ByteArray(16) { (it * 37).toByte() }
        assertFalse(RescueFiles.isValidSqliteHeader(header))
    }

    fun `plain entries round trip`() {
        val result = roundTrip(
            listOf(
                Triple("String", "language", "en"),
                Triple("Int", "count", 42),
                Triple("Boolean", "flag", true)
            )
        )
        assertEquals(
            listOf(
                Triple("String", "language", "en"),
                Triple("Int", "count", "42"),
                Triple("Boolean", "flag", "true")
            ),
            result
        )
    }

    fun `values with comma quote and line break round trip`() {
        // Multi-line values are exactly what a line-by-line parser breaks on.
        val original = "a \"complex\", value\nwith newline"
        val result = roundTrip(listOf(Triple("String", "key", original)))
        assertEquals(listOf(Triple("String", "key", original)), result)
    }

    fun `empty value is preserved`() {
        val result = roundTrip(listOf(Triple("String", "key", "")))
        assertEquals(listOf(Triple("String", "key", "")), result)
    }

    fun `header only file yields no rows`() {
        val rows = RescueFiles.readSettingsCsv(ByteArrayInputStream("Type,Key,Value\r\n".toByteArray()))
        assertTrue(rows.isEmpty())
    }

    fun `rows without a key are dropped`() {
        val csv = "Type,Key,Value\r\nString,,orphan\r\nString,kept,v\r\n"
        val rows = RescueFiles.readSettingsCsv(ByteArrayInputStream(csv.toByteArray()))
        assertEquals(listOf(Triple("String", "kept", "v")), rows)
    }
}
