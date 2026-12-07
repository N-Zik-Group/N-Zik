package app.n_zik.android.core.rescue


import java.io.File

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import app.n_zik.android.core.backup.SettingsArchiveCredentials
import app.n_zik.android.extensions.discord.discordAdvancedShowStateKey
import app.n_zik.android.extensions.discord.discordAdvancedStateTemplateKey
import app.n_zik.android.utils.activeProfileKey
import app.n_zik.android.utils.proxyPasswordEncryptedKey
import app.n_zik.android.utils.ytAuthUserKey
import app.n_zik.android.utils.ytCookieKey
import app.n_zik.android.core.rescue.RescueArchiveTestFixtures.applySettingsWithGitHubFixture
import app.n_zik.android.core.rescue.RescueArchiveTestFixtures.dirWithFile
import app.n_zik.android.core.rescue.RescueArchiveTestFixtures.editor
import app.n_zik.android.core.rescue.RescueArchiveTestFixtures.githubIdentityFixture
import app.n_zik.android.core.rescue.RescueArchiveTestFixtures.roundTrip
import app.n_zik.android.core.rescue.RescueArchiveTestFixtures.writeDb

/**
 * Unit tests for the parts of [RescueFiles] that do not need the Android framework.
 *
 * Anything needing a real [android.content.Context], [android.net.Uri] or
 * [android.database.sqlite.SQLiteDatabase] is out of scope for pure JUnit5 tests. This file covers:
 * SQLite header validation, the settings CSV round trip, encrypted key routing, and the
 * file-based cores of the destructive actions (clear cache, delete downloads) on temp dirs.
 */
class RescueFilesTest {


    @Test
    fun `importing a legacy YouTube cookie clears the previous auth user`() {
        val plain = mockk<SharedPreferences.Editor>(relaxed = true)
        val encrypted = mockk<SharedPreferences.Editor>(relaxed = true)
        RescueFiles.applySettingRows(listOf(Triple("String", ytCookieKey, "SAPISID=fixture")), plain, encrypted)

        verify { encrypted.remove(ytAuthUserKey) }
        verify(exactly = 0) { plain.remove(ytAuthUserKey) }
    }

    /**
     * File names are profile-aware (Profiles feature), so the file-based
     * operations require [RescueFiles.initialize] first. It is one-shot per JVM
     * (no reset hook): the first test class to call it pins the profile for the
     * whole run, so the default profile is pinned here with a mock context whose
     * profile preference is empty. The exact keys (not `any()`) are stubbed so a
     * renamed preference key or file name fails loudly instead of silently
     * falling back. No other test class initializes [RescueFiles] yet — if one
     * ever does with a non-default profile, the file-based expectations in this
     * suite must be revisited.
     */
    @BeforeEach
    fun initializeProfile() {
        val prefs = mockk<SharedPreferences>()
        every { prefs.getString(activeProfileKey, "default") } returns null
        val context = mockk<Context>()
        every { context.getSharedPreferences("profile_preferences", Context.MODE_PRIVATE) } returns prefs
        RescueFiles.initialize(context)
    }

    // SQLite header validation

    @Test
    fun `valid SQLite header is accepted`() = RescueFileFormatCases.`valid SQLite header is accepted`()

    @Test
    fun `header with extra bytes after magic is accepted`() = RescueFileFormatCases.`header with extra bytes after magic is accepted`()

    @Test
    fun `non-SQLite header is rejected`() = RescueFileFormatCases.`non-SQLite header is rejected`()

    @Test
    fun `empty header is rejected`() = RescueFileFormatCases.`empty header is rejected`()

    @Test
    fun `short header is rejected`() = RescueFileFormatCases.`short header is rejected`()

    @Test
    fun `random binary data is rejected`() = RescueFileFormatCases.`random binary data is rejected`()

    // Settings CSV round trip (writer + reader used by export/import)

    @Test
    fun `plain entries round trip`() = RescueFileFormatCases.`plain entries round trip`()

    @Test
    fun `values with comma quote and line break round trip`() = RescueFileFormatCases.`values with comma quote and line break round trip`()

    @Test
    fun `empty value is preserved`() = RescueFileFormatCases.`empty value is preserved`()

    @Test
    fun `header only file yields no rows`() = RescueFileFormatCases.`header only file yields no rows`()

    @Test
    fun `rows without a key are dropped`() = RescueFileFormatCases.`rows without a key are dropped`()

    // Credential export assembly (shared by the manual export, auto backup, rescue)

    @Test
    fun `lastfm credentials are exported only when includeLastfm is true`() = RescueCredentialArchiveCases.`lastfm credentials are exported only when includeLastfm is true`()

    @Test
    fun `each credential group is independent of the others`() = RescueCredentialArchiveCases.`each credential group is independent of the others`()

    @Test
    fun `entries carry the value type name and the raw value`() = RescueCredentialArchiveCases.`entries carry the value type name and the raw value`()

    @Test
    fun `missing credentials are skipped without failing the export`() = RescueCredentialArchiveCases.`missing credentials are skipped without failing the export`()

    @Test
    fun `each selection exports exactly its own group and the proxy only when its box is checked`() = RescueCredentialArchiveCases.`each selection exports exactly its own group and the proxy only when its box is checked`()

    @Test
    fun `every on off combination of the credential selection exports exactly those groups`() = RescueCredentialArchiveCases.`every on off combination of the credential selection exports exactly those groups`()

    @Test
    fun `import restores every plain key and every encrypted key to its own store`() = RescueCredentialArchiveCases.`import restores every plain key and every encrypted key to its own store`()

    @Test
    fun `YouTube keys match the regular settings export`() = RescueCredentialArchiveCases.`YouTube keys match the regular settings export`()

    @Test
    fun `Discord keys match the regular settings export`() = RescueCredentialArchiveCases.`Discord keys match the regular settings export`()

    @Test
    fun `Discord keys cover every advanced presence setting`() = RescueCredentialArchiveCases.`Discord keys cover every advanced presence setting`()

    @Test
    fun `Discord keys still carry the legacy section keys`() = RescueCredentialArchiveCases.`Discord keys still carry the legacy section keys`()

    @Test
    fun `Last fm keys match the regular settings export`() = RescueCredentialArchiveCases.`Last fm keys match the regular settings export`()

    @Test
    fun `Last fm session key is treated as encrypted`() = RescueCredentialArchiveCases.`Last fm session key is treated as encrypted`()

    @Test
    fun `normal preference keys are not encrypted`() = RescueCredentialArchiveCases.`normal preference keys are not encrypted`()

    @Test
    fun `YTB DISCORD and LASTFM key lists are disjoint`() = RescueCredentialArchiveCases.`YTB DISCORD and LASTFM key lists are disjoint`()

    @Test
    fun `ALL_ENCRYPTED_KEYS is the union of the credential groups and the app-owned encrypted settings`() = RescueCredentialArchiveCases.`ALL_ENCRYPTED_KEYS is the union of the credential groups and the app-owned encrypted settings`()

    @Test
    fun `the proxy password key is treated as encrypted`() = RescueCredentialArchiveCases.`the proxy password key is treated as encrypted`()

    @Test
    fun `buildProxyEntries exports the password when set and is empty otherwise`() = RescueCredentialArchiveCases.`buildProxyEntries exports the password when set and is empty otherwise`()

    // Clear cache / delete downloads (file-based cores)

    @Test
    fun `clear cache removes caches but never downloaded media`(@TempDir tmp: File) {
        val cacheDir = File(tmp, "cache").apply { mkdirs() }
        val filesDir = File(tmp, "files").apply { mkdirs() }
        val externalCacheDir = File(tmp, "external").apply { mkdirs() }

        // Caches that must go, in both possible base dirs
        File(cacheDir, "exoplayer").dirWithFile("a.bin")
        File(cacheDir, "coil").dirWithFile("img.bin")
        File(filesDir, "exoplayer").dirWithFile("a.bin")
        File(filesDir, "coil").dirWithFile("img.bin")
        File(externalCacheDir, "http_cache").dirWithFile("resp.bin")
        File(cacheDir, "temp_123.tmp").writeText("x")

        // Downloaded media that must survive, wherever it lives
        File(cacheDir, "exo_downloads").dirWithFile("song.bin")
        File(filesDir, "exo_downloads").dirWithFile("song.bin")
        File(externalCacheDir, "exo_downloads").dirWithFile("song.bin")

        // Unrelated persistent file
        File(filesDir, "persistentQueue.data").writeText("keep")

        RescueMediaCleanup.clearCacheDirs(cacheDir, filesDir)

        assertFalse(File(cacheDir, "exoplayer").exists())
        assertFalse(File(cacheDir, "coil").exists())
        assertFalse(File(filesDir, "exoplayer").exists())
        assertFalse(File(filesDir, "coil").exists())
        assertTrue(File(externalCacheDir, "http_cache/resp.bin").exists())
        assertTrue(File(cacheDir, "temp_123.tmp").exists())

        assertTrue(File(cacheDir, "exo_downloads/song.bin").exists())
        assertTrue(File(filesDir, "exo_downloads/song.bin").exists())
        assertTrue(File(externalCacheDir, "exo_downloads/song.bin").exists())
        assertTrue(File(filesDir, "persistentQueue.data").exists())
    }

    @Test
    fun `clear cache tolerates missing directories`(@TempDir tmp: File) {
        val deleted = RescueMediaCleanup.clearCacheDirs(File(tmp, "nope1"), File(tmp, "nope2"))
        assertEquals(0, deleted)
    }

    @Test
    fun `clear cache removes the separate profile caches as well`(@TempDir tmp: File) {
        val cacheDir = File(tmp, "cache").apply { mkdirs() }
        val filesDir = File(tmp, "files").apply { mkdirs() }

        // The SEPARATE caches of the user profiles (their location setting picks the base dir)
        File(cacheDir, "exoplayer_work").dirWithFile("stream.bin")
        File(cacheDir, "coil_work").dirWithFile("img.bin")
        File(filesDir, "exoplayer_home").dirWithFile("stream.bin")
        // The base caches (the shared profile caches map onto these)
        File(cacheDir, "exoplayer").dirWithFile("stream.bin")
        File(cacheDir, "coil").dirWithFile("img.bin")
        // Must survive: the base AND the profile's downloads, wherever they live
        File(cacheDir, "exo_downloads").dirWithFile("song.bin")
        File(cacheDir, "exo_downloads_work").dirWithFile("song.bin")

        RescueMediaCleanup.clearCacheDirs(
            cacheDir,
            filesDir,
            listOf(File(cacheDir, "exoplayer_work"), File(cacheDir, "coil_work"), File(filesDir, "exoplayer_home")),
        )

        assertFalse(File(cacheDir, "exoplayer_work").exists())
        assertFalse(File(cacheDir, "coil_work").exists())
        assertFalse(File(filesDir, "exoplayer_home").exists())
        // The base caches are cleared too
        assertFalse(File(cacheDir, "exoplayer").exists())
        assertFalse(File(cacheDir, "coil").exists())
        // Downloads are never cleared by a cache clear — neither the base's nor a profile's
        assertTrue(File(cacheDir, "exo_downloads/song.bin").exists())
        assertTrue(File(cacheDir, "exo_downloads_work/song.bin").exists())
    }

    // Database files: reset / restore / import

    @Test
    fun `moving a database takes its wal and shm along and leaves no stale side file behind`(@TempDir tmp: File) {
        val live = writeDb(File(tmp, "databases"), main = "live-main", wal = "live-wal", shm = "live-shm")
        val backup = writeDb(File(tmp, "backups"), main = "old-main", wal = "old-wal")
        File(tmp, "backups/data.db-journal").writeText("stale journal of the old backup")

        RescueFiles.moveDatabaseFiles(live, backup)

        assertEquals("live-main", backup.readText())
        assertEquals("live-wal", File(tmp, "backups/data.db-wal").readText())
        assertEquals("live-shm", File(tmp, "backups/data.db-shm").readText())
        assertFalse(File(tmp, "backups/data.db-journal").exists(), "old backup's journal must not survive")
        assertFalse(live.exists())
        assertFalse(File(tmp, "databases/data.db-wal").exists())
        assertFalse(File(tmp, "databases/data.db-shm").exists())
    }

    @Test
    fun `swapping databases exchanges them completely and swapping again restores the original`(@TempDir tmp: File) {
        val live = writeDb(File(tmp, "databases"), main = "A-main", wal = "A-wal")
        val backup = writeDb(File(tmp, "backups"), main = "B-main", shm = "B-shm")

        RescueFiles.swapDatabaseFiles(live, backup)

        assertEquals("B-main", live.readText())
        assertEquals("B-shm", File(tmp, "databases/data.db-shm").readText())
        assertFalse(File(tmp, "databases/data.db-wal").exists())
        assertEquals("A-main", backup.readText())
        assertEquals("A-wal", File(tmp, "backups/data.db-wal").readText())
        assertFalse(File(tmp, "backups/data.db-shm").exists())
        assertFalse(File(tmp, "backups/data.db.swap").exists(), "parking file must be gone")

        RescueFiles.swapDatabaseFiles(live, backup)

        assertEquals("A-main", live.readText())
        assertEquals("A-wal", File(tmp, "databases/data.db-wal").readText())
        assertEquals("B-main", backup.readText())
        assertEquals("B-shm", File(tmp, "backups/data.db-shm").readText())
    }

    @Test
    fun `swapping when there is no live database just brings the backup back`(@TempDir tmp: File) {
        val live = File(tmp, "databases/data.db").apply { parentFile.mkdirs() }
        val backup = writeDb(File(tmp, "backups"), main = "B-main")

        RescueFiles.swapDatabaseFiles(live, backup)

        assertEquals("B-main", live.readText())
        assertFalse(backup.exists())
    }

    // Settings backups / reset / restore

    @Test
    fun `settings backup then swap brings the old settings back and keeps the current ones as backup`(@TempDir tmp: File) {
        val prefsDir = File(tmp, "shared_prefs").apply { mkdirs() }
        val backupDir = File(tmp, "backups")
        File(prefsDir, "preferences.xml").writeText("before")
        File(prefsDir, "secure_preferences.xml").writeText("secure-before")

        RescueFiles.backupSettingsFiles(prefsDir, backupDir)
        // The app then runs with other settings and no secure file
        File(prefsDir, "preferences.xml").writeText("after")
        File(prefsDir, "secure_preferences.xml").delete()

        RescueFiles.swapSettingsFiles(prefsDir, backupDir)

        assertEquals("before", File(prefsDir, "preferences.xml").readText())
        assertEquals("secure-before", File(prefsDir, "secure_preferences.xml").readText())
        assertEquals("after", File(backupDir, "preferences.xml").readText())
        assertFalse(File(backupDir, "secure_preferences.xml").exists(), "there was no live secure file to keep")
        assertFalse(File(backupDir, "preferences.xml.swap").exists(), "parking file must be gone")
    }

    @Test
    fun `settings restore swaps the GitHub identity and logout markers with its credentials`(@TempDir tmp: File) {
        val prefsDir = File(tmp, "shared_prefs").apply { mkdirs() }
        val backupDir = File(tmp, "backups")
        val identity = File(prefsDir, "github_account_profile_default.xml")
        val identityBackup = File(prefsDir, "github_account_profile_default.xml.bak")
        val credentials = File(prefsDir, "secure_preferences.xml")
        identity.writeText("account A, token invalidated")
        identityBackup.writeText("account A, signed out")
        credentials.writeText("credentials A")
        RescueFiles.backupSettingsFiles(prefsDir, backupDir)
        identity.writeText("account B")
        identityBackup.delete()
        credentials.writeText("credentials B")

        RescueFiles.swapSettingsFiles(prefsDir, backupDir)

        assertEquals("account A, token invalidated", identity.readText())
        assertEquals("account A, signed out", identityBackup.readText())
        assertEquals("credentials A", credentials.readText())
        RescueFiles.swapSettingsFiles(prefsDir, backupDir)
        assertEquals("account B", identity.readText())
        assertFalse(identityBackup.exists())
        assertEquals("credentials B", credentials.readText())
    }

    @Test
    fun `older settings backup clears and preserves the newer GitHub identity for rollback`(@TempDir tmp: File) {
        val prefsDir = File(tmp, "shared_prefs").apply { mkdirs() }
        val backupDir = File(tmp, "backups").apply { mkdirs() }
        File(backupDir, "secure_preferences.xml").writeText("credentials A")
        val identity = File(prefsDir, "github_account_profile_default.xml").apply { writeText("account B") }

        RescueFiles.swapSettingsFiles(prefsDir, backupDir)

        assertFalse(identity.exists())
        assertEquals("account B", File(backupDir, identity.name).readText())
        assertEquals("credentials A", File(prefsDir, "secure_preferences.xml").readText())
    }

    @Test
    fun `backing up settings leaves no stale copy of a file that no longer exists`(@TempDir tmp: File) {
        val prefsDir = File(tmp, "shared_prefs").apply { mkdirs() }
        val backupDir = File(tmp, "backups").apply { mkdirs() }
        File(backupDir, "secure_preferences.xml").writeText("stale")
        File(prefsDir, "preferences.xml").writeText("current")

        RescueFiles.backupSettingsFiles(prefsDir, backupDir)

        assertEquals("current", File(backupDir, "preferences.xml").readText())
        assertFalse(File(backupDir, "secure_preferences.xml").exists())
    }

    @Test
    fun `deleting backups removes the whole directory and tolerates a missing one`(@TempDir tmp: File) {
        val backupDir = File(tmp, "rescue_backups").apply { mkdirs() }
        File(backupDir, "data.db").writeText("x")
        File(backupDir, "nested").apply { mkdirs() }

        RescueFiles.deleteBackupDir(backupDir)
        assertFalse(backupDir.exists())

        RescueFiles.deleteBackupDir(backupDir) // already gone: no exception
    }

    // Settings import routing (credentials vs regular settings)

    @Test
    fun `credential keys go to the encrypted editor and the rest to the plain one`() {
        val plain = editor()
        val encrypted = editor()
        val rows = listOf(
            Triple("String", "ytCookie", "SECRET"),
            Triple("Boolean", "persistentQueue", "true"),
            Triple("Int", "count", "7"),
            Triple("Long", "big", "9000000000"),
            Triple("Float", "ratio", "1.5")
        )

        val stats = RescueFiles.applySettingRows(rows, plain, encrypted)

        verify { encrypted.putString("ytCookie", "SECRET") }
        verify(exactly = 0) { plain.putString("ytCookie", any()) }
        verify { plain.putBoolean("persistentQueue", true) }
        verify { plain.putInt("count", 7) }
        verify { plain.putLong("big", 9_000_000_000L) }
        verify { plain.putFloat("ratio", 1.5f) }
        assertEquals(RescueFiles.SettingsImportStats(imported = 5, encryptedSkipped = 0), stats)
    }

    @Test
    fun `full encrypted round trip exports every encrypted key and restores it to the encrypted store`() {
        val samples: Map<String, Any> = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.associateWith { key ->
            if (key == "githubBackupIdentity") githubIdentityFixture else "sample-value"
        }

        // The export assembly every export path (settings dialog, rescue, auto-backup) builds:
        // the credential groups plus the app-owned proxy key and the optional GitHub identity.
        val exported = SettingsArchiveCredentials.buildCredentialExport(samples, true, true, true, true, includeGitHub = true)

        assertEquals(SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.size, exported.size, "every encrypted key must be exported")
        assertEquals(SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.toSet(), exported.map { it.second }.toSet())

        // CSV round trip (values with commas or quotes must survive).
        val rows = roundTrip(exported)
        assertEquals(exported.size, rows.size)

        // Import side (rescue + regular import both route on ALL_ENCRYPTED_KEYS): every key
        // must land in the encrypted editor, none in the plain one.
        val plain = editor()
        val encrypted = editor()
        val stats = applySettingsWithGitHubFixture(rows, plain, encrypted)

        assertEquals(
            RescueFiles.SettingsImportStats(imported = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.size, encryptedSkipped = 0),
            stats
        )
        verify(exactly = 0) { plain.putString(any(), any()) }
        verify { encrypted.putString(discordAdvancedStateTemplateKey, "sample-value") }
        verify { encrypted.putString(proxyPasswordEncryptedKey, "sample-value") }
        verify { encrypted.putString("githubBackupIdentity", githubIdentityFixture) }
    }

    @Test
    fun `advanced discord and proxy keys are routed to the encrypted editor`() {
        val plain = editor()
        val encrypted = editor()
        val rows = listOf(
            Triple("String", discordAdvancedStateTemplateKey, "{song.name}"),
            Triple("Boolean", discordAdvancedShowStateKey, "true"),
            Triple("String", proxyPasswordEncryptedKey, "s3cret"),
            Triple("String", "language", "en")
        )

        val stats = RescueFiles.applySettingRows(rows, plain, encrypted)

        verify { encrypted.putString(discordAdvancedStateTemplateKey, "{song.name}") }
        verify { encrypted.putBoolean(discordAdvancedShowStateKey, true) }
        verify { encrypted.putString(proxyPasswordEncryptedKey, "s3cret") }
        verify(exactly = 0) { plain.putString(discordAdvancedStateTemplateKey, any()) }
        verify(exactly = 0) { plain.putString(proxyPasswordEncryptedKey, any()) }
        verify { plain.putString("language", "en") }
        assertEquals(RescueFiles.SettingsImportStats(imported = 4, encryptedSkipped = 0), stats)
    }

    @Test
    fun `credential keys are skipped and never written in clear when the encrypted store is unavailable`() {
        val plain = editor()
        val rows = listOf(
            Triple("String", "ytCookie", "SECRET"),
            Triple("String", "language", "en")
        )

        val stats = RescueFiles.applySettingRows(rows, plain, null)

        verify(exactly = 0) { plain.putString("ytCookie", any()) }
        verify { plain.putString("language", "en") }
        assertEquals(RescueFiles.SettingsImportStats(imported = 1, encryptedSkipped = 1), stats)
    }

    @Test
    fun `unknown types and unparsable numbers are not counted and do not abort the import`() {
        val plain = editor()
        val rows = listOf(
            Triple("HashSet", "tags", "a"),
            Triple("Int", "bad", "abc"),
            Triple("String", "ok", "v")
        )

        val stats = RescueFiles.applySettingRows(rows, plain, null)

        assertEquals(1, stats.imported)
        verify { plain.putString("ok", "v") }
        verify(exactly = 0) { plain.putInt(any(), any()) }
    }
}
