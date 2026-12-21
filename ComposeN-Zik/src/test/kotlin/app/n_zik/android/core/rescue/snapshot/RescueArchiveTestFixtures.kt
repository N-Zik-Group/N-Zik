package app.n_zik.android.core.rescue.snapshot

import app.n_zik.android.core.rescue.files.RescueFiles

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.json.JSONObject
import app.n_zik.android.feature.settings.components.accounts.parseGitHubBackupIdentity

internal object RescueArchiveTestFixtures {
    val githubIdentityFixture = """{"id":123,"login":"fixture-user"}"""

    fun applySettingsWithGitHubFixture(
        rows: List<Triple<String, String, String>>,
        plain: SharedPreferences.Editor,
        encrypted: SharedPreferences.Editor,
    ): RescueFiles.SettingsImportStats {
        mockkStatic(::parseGitHubBackupIdentity)
        return try {
            every { parseGitHubBackupIdentity(githubIdentityFixture) } returns mockk<JSONObject>()
            RescueFiles.applySettingRows(rows, plain, encrypted)
        } finally {
            unmockkStatic(::parseGitHubBackupIdentity)
        }
    }

    fun roundTrip(entries: List<Triple<String, String, Any>>): List<Triple<String, String, String>> {
        val out = ByteArrayOutputStream()
        RescueFiles.writeSettingsCsv(out, entries)
        return RescueFiles.readSettingsCsv(ByteArrayInputStream(out.toByteArray()))
    }

    fun File.dirWithFile(name: String): File = apply {
        mkdirs()
        File(this, name).writeText("x")
    }

    /** Writes a database main file, plus the side files that are given, into [dir]. */
    fun writeDb(dir: File, main: String, wal: String? = null, shm: String? = null): File {
        dir.mkdirs()
        val db = File(dir, "data.db").apply { writeText(main) }
        wal?.let { File(dir, "data.db-wal").writeText(it) }
        shm?.let { File(dir, "data.db-shm").writeText(it) }
        return db
    }

    fun editor() = mockk<SharedPreferences.Editor>(relaxed = true)
}
