package app.n_zik.android.core.rescue


import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

import android.content.Context
import android.content.SharedPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.json.JSONObject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

import app.n_zik.android.core.backup.SettingsArchiveCredentials
import app.n_zik.android.components.settings.accounts.parseGitHubBackupIdentity
import app.n_zik.android.extensions.discord.discordAdvancedShowStateKey
import app.n_zik.android.extensions.discord.discordAdvancedStateTemplateKey
import app.n_zik.android.extensions.discord.discordAdvancedSettingKeys
import app.n_zik.android.extensions.lastfm.isLastfmNowPlayingEnabledKey
import app.n_zik.android.extensions.lastfm.isLastfmScrobbleEnabledKey
import app.n_zik.android.extensions.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.extensions.lastfm.lastfmAvatarUrlKey
import app.n_zik.android.extensions.lastfm.lastfmMaxScrobbleDelaySecondsKey
import app.n_zik.android.extensions.lastfm.lastfmMinTrackDurationSecondsKey
import app.n_zik.android.extensions.lastfm.lastfmScrobbleThresholdPercentKey
import app.n_zik.android.extensions.lastfm.lastfmSessionKey
import app.n_zik.android.extensions.lastfm.lastfmUsernameKey
import app.n_zik.android.utils.activeProfileKey
import app.n_zik.android.utils.discordAvatarKey
import app.n_zik.android.utils.discordPersonalAccessTokenKey
import app.n_zik.android.utils.discordUsernameKey
import app.n_zik.android.utils.isDiscordBrowsingEnabledKey
import app.n_zik.android.utils.isDiscordPresenceEnabledKey
import app.n_zik.android.utils.proxyPasswordEncryptedKey
import app.n_zik.android.utils.ytAuthUserKey
import app.n_zik.android.utils.ytCookieKey

/**
 * Unit tests for the parts of [RescueFiles] that do not need the Android framework.
 *
 * Anything needing a real [android.content.Context], [android.net.Uri] or
 * [android.database.sqlite.SQLiteDatabase] is out of scope for pure JUnit5 tests. This file covers:
 * SQLite header validation, the settings CSV round trip, encrypted key routing, and the
 * file-based cores of the destructive actions (clear cache, delete downloads) on temp dirs.
 */
class RescueFilesTest {

    private val githubIdentityFixture = """{"id":123,"login":"fixture-user"}"""

    private fun applySettingsWithGitHubFixture(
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
    fun `valid SQLite header is accepted`() {
        val header = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)
        assertTrue(RescueFiles.isValidSqliteHeader(header))
    }

    @Test
    fun `header with extra bytes after magic is accepted`() {
        val header = "SQLite format 3\u0000EXTRA_DATA_HERE".toByteArray(Charsets.US_ASCII)
        assertTrue(RescueFiles.isValidSqliteHeader(header))
    }

    @Test
    fun `non-SQLite header is rejected`() {
        val header = "This is not SQL".toByteArray(Charsets.US_ASCII)
        assertFalse(RescueFiles.isValidSqliteHeader(header))
    }

    @Test
    fun `empty header is rejected`() {
        assertFalse(RescueFiles.isValidSqliteHeader(ByteArray(0)))
    }

    @Test
    fun `short header is rejected`() {
        val header = "SQLite".toByteArray(Charsets.US_ASCII)
        assertFalse(RescueFiles.isValidSqliteHeader(header))
    }

    @Test
    fun `random binary data is rejected`() {
        val header = ByteArray(16) { (it * 37).toByte() }
        assertFalse(RescueFiles.isValidSqliteHeader(header))
    }

    // Settings CSV round trip (writer + reader used by export/import)

    private fun roundTrip(entries: List<Triple<String, String, Any>>): List<Triple<String, String, String>> {
        val out = ByteArrayOutputStream()
        RescueFiles.writeSettingsCsv(out, entries)
        return RescueFiles.readSettingsCsv(ByteArrayInputStream(out.toByteArray()))
    }

    @Test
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

    @Test
    fun `values with comma quote and line break round trip`() {
        // Multi-line values are exactly what a line-by-line parser breaks on.
        val original = "a \"complex\", value\nwith newline"
        val result = roundTrip(listOf(Triple("String", "key", original)))
        assertEquals(listOf(Triple("String", "key", original)), result)
    }

    @Test
    fun `empty value is preserved`() {
        val result = roundTrip(listOf(Triple("String", "key", "")))
        assertEquals(listOf(Triple("String", "key", "")), result)
    }

    @Test
    fun `header only file yields no rows`() {
        val rows = RescueFiles.readSettingsCsv(ByteArrayInputStream("Type,Key,Value\r\n".toByteArray()))
        assertTrue(rows.isEmpty())
    }

    @Test
    fun `rows without a key are dropped`() {
        val csv = "Type,Key,Value\r\nString,,orphan\r\nString,kept,v\r\n"
        val rows = RescueFiles.readSettingsCsv(ByteArrayInputStream(csv.toByteArray()))
        assertEquals(listOf(Triple("String", "kept", "v")), rows)
    }

    // Credential export assembly (shared by the manual export, auto backup, rescue)

    private val sparseCredentialPrefs: Map<String, Any> = mapOf(
        lastfmSessionKey to "session123",
        lastfmUsernameKey to "NEVARLeVrai",
        lastfmAvatarUrlKey to "https://s.example/avatar.jpg",
        isLastfmScrobblingEnabledKey to true,
        isLastfmNowPlayingEnabledKey to true,
        isLastfmScrobbleEnabledKey to true,
        lastfmMinTrackDurationSecondsKey to 30,
        lastfmScrobbleThresholdPercentKey to 50,
        lastfmMaxScrobbleDelaySecondsKey to 50,
        discordPersonalAccessTokenKey to "discord-token"
    )

    @Test
    fun `lastfm credentials are exported only when includeLastfm is true`() {
        val without = SettingsArchiveCredentials.buildCredentialExport(sparseCredentialPrefs, false, false, false)
        val with = SettingsArchiveCredentials.buildCredentialExport(sparseCredentialPrefs, false, false, true)

        assertTrue(without.isEmpty())
        assertEquals(
            setOf(
                lastfmSessionKey, lastfmUsernameKey, lastfmAvatarUrlKey, isLastfmScrobblingEnabledKey,
                isLastfmNowPlayingEnabledKey, isLastfmScrobbleEnabledKey, lastfmMinTrackDurationSecondsKey,
                lastfmScrobbleThresholdPercentKey, lastfmMaxScrobbleDelaySecondsKey
            ),
            with.map { it.second }.toSet()
        )
    }

    @Test
    fun `each credential group is independent of the others`() {
        val discordOnly = SettingsArchiveCredentials.buildCredentialExport(sparseCredentialPrefs, false, true, false)

        assertEquals(1, discordOnly.size)
        assertEquals(discordPersonalAccessTokenKey, discordOnly.single().second)
    }

    @Test
    fun `entries carry the value type name and the raw value`() {
        val with = SettingsArchiveCredentials.buildCredentialExport(sparseCredentialPrefs, false, false, true)
        val session = with.first { it.second == lastfmSessionKey }

        assertEquals("String", session.first)
        assertEquals("session123", session.third)
    }

    @Test
    fun `missing credentials are skipped without failing the export`() {
        val with = SettingsArchiveCredentials.buildCredentialExport(
            mapOf(lastfmSessionKey to "session123"),
            false,
            false,
            true
        )

        assertEquals(1, with.size)
        assertEquals(lastfmSessionKey, with.single().second)
    }

    @Test
    fun `each selection exports exactly its own group and the proxy only when its box is checked`() {
        val allKeys: Map<String, Any> = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.associateWith { "v" }

        val ytb = SettingsArchiveCredentials.buildCredentialExport(allKeys, true, false, false).map { it.second }.toSet()
        assertEquals(SettingsArchiveCredentials.YTB_KEYS.toSet(), ytb)

        val discord = SettingsArchiveCredentials.buildCredentialExport(allKeys, false, true, false).map { it.second }.toSet()
        assertEquals(SettingsArchiveCredentials.DISCORD_KEYS.toSet(), discord)

        val lastfm = SettingsArchiveCredentials.buildCredentialExport(allKeys, false, false, true).map { it.second }.toSet()
        assertEquals(SettingsArchiveCredentials.LASTFM_KEYS.toSet(), lastfm)

        val ytbWithProxy = SettingsArchiveCredentials.buildCredentialExport(allKeys, true, false, false, true).map { it.second }.toSet()
        assertEquals(SettingsArchiveCredentials.YTB_KEYS.toSet() + SettingsArchiveCredentials.PROXY_KEYS.toSet(), ytbWithProxy)

        val proxyOnly = SettingsArchiveCredentials.buildCredentialExport(allKeys, false, false, false, true).map { it.second }.toSet()
        assertEquals(SettingsArchiveCredentials.PROXY_KEYS.toSet(), proxyOnly)

        val githubOnly = SettingsArchiveCredentials.buildCredentialExport(allKeys, false, false, false, includeGitHub = true)
        assertEquals(listOf("githubBackupIdentity"), githubOnly.map { it.second })

        val all = SettingsArchiveCredentials.buildCredentialExport(
            allKeys, true, true, true, true, includeGitHub = true,
        ).map { it.second }
        val expected = SettingsArchiveCredentials.YTB_KEYS +
            SettingsArchiveCredentials.DISCORD_KEYS +
            SettingsArchiveCredentials.LASTFM_KEYS +
            SettingsArchiveCredentials.PROXY_KEYS +
            "githubBackupIdentity"
        assertEquals(expected, all)
    }

    @Test
    fun `every on off combination of the credential selection exports exactly those groups`() {
        val allKeys: Map<String, Any> = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.associateWith { "v" }

        for (ytb in listOf(false, true)) {
            for (discord in listOf(false, true)) {
                for (lastfm in listOf(false, true)) {
                    for (proxy in listOf(false, true)) {
                        val expected = (
                            (if (ytb) SettingsArchiveCredentials.YTB_KEYS else emptyList()) +
                            (if (discord) SettingsArchiveCredentials.DISCORD_KEYS else emptyList()) +
                            (if (lastfm) SettingsArchiveCredentials.LASTFM_KEYS else emptyList()) +
                            (if (proxy) SettingsArchiveCredentials.PROXY_KEYS else emptyList())
                            ).toSet()
                        val got = SettingsArchiveCredentials.buildCredentialExport(allKeys, ytb, discord, lastfm, proxy).map { it.second }.toSet()
                        assertEquals(expected, got, "selection ytb=$ytb discord=$discord lastfm=$lastfm proxy=$proxy")
                    }
                }
            }
        }
    }

    @Test
    fun `import restores every plain key and every encrypted key to its own store`() {
        val rows: List<Triple<String, String, Any>> = listOf(
            Triple<String, String, Any>("String", "languageApp", "en"),
            Triple<String, String, Any>("Int", "downloadQuality", 2),
            Triple<String, String, Any>("Long", "lastSyncMillis", 1_729_000_000_000L),
            Triple<String, String, Any>("Float", "playbackSpeed", 1.5),
            Triple<String, String, Any>("Boolean", "persistentQueue", true)
        ) + SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.map { key ->
            Triple<String, String, Any>("String", key, if (key == "githubBackupIdentity") githubIdentityFixture else "credential")
        }

        val csvRows = roundTrip(rows)
        assertEquals(rows.size, csvRows.size)

        val plain = editor()
        val encrypted = editor()
        val stats = applySettingsWithGitHubFixture(csvRows, plain, encrypted)

        assertEquals(
            RescueFiles.SettingsImportStats(imported = rows.size, encryptedSkipped = 0),
            stats
        )
        verify { plain.putString("languageApp", "en") }
        verify { plain.putInt("downloadQuality", 2) }
        verify { plain.putLong("lastSyncMillis", 1_729_000_000_000L) }
        verify { plain.putFloat("playbackSpeed", 1.5f) }
        verify { plain.putBoolean("persistentQueue", true) }
        verify(exactly = 1) { plain.putString(any(), any()) }
        verify(exactly = 1) { plain.putInt(any(), any()) }
        verify(exactly = 1) { plain.putLong(any(), any()) }
        verify(exactly = 1) { plain.putFloat(any(), any()) }
        verify(exactly = 1) { plain.putBoolean(any(), any()) }
        verify(exactly = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.size) { encrypted.putString(any(), any()) }
        verify { encrypted.putString("githubBackupIdentity", githubIdentityFixture) }
    }

    // Encrypted key routing

    private val allKeysMap: Map<String, Any?> = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.associateWith { "x" }

    private fun credentialKeys(ytb: Boolean, discord: Boolean, lastfm: Boolean, includeProxy: Boolean = false): Set<String> =
        SettingsArchiveCredentials.buildCredentialExport(allKeysMap, ytb, discord, lastfm, includeProxy)
            .map { it.second }
            .toSet()

    @Test
    fun `YouTube keys match the regular settings export`() {
        assertEquals(SettingsArchiveCredentials.YTB_KEYS.toSet(), credentialKeys(ytb = true, discord = false, lastfm = false))
    }

    @Test
    fun `Discord keys match the regular settings export`() {
        assertEquals(SettingsArchiveCredentials.DISCORD_KEYS.toSet(), credentialKeys(ytb = false, discord = true, lastfm = false))
    }

    @Test
    fun `Discord keys cover every advanced presence setting`() {
        assertTrue(
            discordAdvancedSettingKeys.all { it in SettingsArchiveCredentials.DISCORD_KEYS },
            "every advanced Discord setting must be exported and import-routed with the credentials"
        )
    }

    @Test
    fun `Discord keys still carry the legacy section keys`() {
        val legacyKeys = listOf(
            discordPersonalAccessTokenKey, discordAvatarKey, discordUsernameKey,
            isDiscordPresenceEnabledKey, isDiscordBrowsingEnabledKey
        )
        assertTrue(
            legacyKeys.all { it in SettingsArchiveCredentials.DISCORD_KEYS },
            "the legacy Discord section keys must remain exported"
        )
    }

    @Test
    fun `Last fm keys match the regular settings export`() {
        assertEquals(SettingsArchiveCredentials.LASTFM_KEYS.toSet(), credentialKeys(ytb = false, discord = false, lastfm = true))
    }

    @Test
    fun `Last fm session key is treated as encrypted`() {
        assertTrue(lastfmSessionKey in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
    }

    @Test
    fun `normal preference keys are not encrypted`() {
        assertFalse("languageApp" in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
        assertFalse("persistentQueue" in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
        assertFalse("skipSilence" in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
    }

    @Test
    fun `YTB DISCORD and LASTFM key lists are disjoint`() {
        val ytb = SettingsArchiveCredentials.YTB_KEYS.toSet()
        val discord = SettingsArchiveCredentials.DISCORD_KEYS.toSet()
        val lastfm = SettingsArchiveCredentials.LASTFM_KEYS.toSet()

        assertTrue((ytb intersect discord).isEmpty(), "YTB and Discord keys overlap")
        assertTrue((ytb intersect lastfm).isEmpty(), "YTB and Last.fm keys overlap")
        assertTrue((discord intersect lastfm).isEmpty(), "Discord and Last.fm keys overlap")
    }

    @Test
    fun `ALL_ENCRYPTED_KEYS is the union of the credential groups and the app-owned encrypted settings`() {
        val expected = (
            SettingsArchiveCredentials.YTB_KEYS + SettingsArchiveCredentials.DISCORD_KEYS + SettingsArchiveCredentials.LASTFM_KEYS + SettingsArchiveCredentials.PROXY_KEYS + "githubBackupIdentity"
            ).toSet()
        assertEquals(expected, SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.toSet())
    }

    @Test
    fun `the proxy password key is treated as encrypted`() {
        assertTrue(proxyPasswordEncryptedKey in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
    }

    @Test
    fun `buildProxyEntries exports the password when set and is empty otherwise`() {
        val withPassword = SettingsArchiveCredentials.buildProxyEntries(mapOf(proxyPasswordEncryptedKey to "s3cret"))
        assertEquals(listOf(Triple("String", proxyPasswordEncryptedKey, "s3cret")), withPassword)

        val empty = SettingsArchiveCredentials.buildProxyEntries(mapOf(proxyPasswordEncryptedKey to null))
        assertTrue(empty.isEmpty())
    }

    // Clear cache / delete downloads (file-based cores)

    private fun File.dirWithFile(name: String): File = apply {
        mkdirs()
        File(this, name).writeText("x")
    }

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

    /** Writes a database main file, plus the side files that are given, into [dir]. */
    private fun writeDb(dir: File, main: String, wal: String? = null, shm: String? = null): File {
        dir.mkdirs()
        val db = File(dir, "data.db").apply { writeText(main) }
        wal?.let { File(dir, "data.db-wal").writeText(it) }
        shm?.let { File(dir, "data.db-shm").writeText(it) }
        return db
    }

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

    private fun editor() = mockk<SharedPreferences.Editor>(relaxed = true)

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
