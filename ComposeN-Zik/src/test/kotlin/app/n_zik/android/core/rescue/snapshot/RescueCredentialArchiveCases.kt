package app.n_zik.android.core.rescue.snapshot

import app.n_zik.android.core.rescue.files.RescueFiles

import io.mockk.every
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue

import app.n_zik.android.data.backup.archive.SettingsArchiveCredentials
import app.n_zik.android.core.rescue.snapshot.RescueArchiveTestFixtures.applySettingsWithGitHubFixture
import app.n_zik.android.core.rescue.snapshot.RescueArchiveTestFixtures.editor
import app.n_zik.android.core.rescue.snapshot.RescueArchiveTestFixtures.githubIdentityFixture
import app.n_zik.android.core.rescue.snapshot.RescueArchiveTestFixtures.roundTrip
import app.n_zik.android.integration.discord.settings.discordAdvancedSettingKeys
import app.n_zik.android.integration.lastfm.isLastfmNowPlayingEnabledKey
import app.n_zik.android.integration.lastfm.isLastfmScrobbleEnabledKey
import app.n_zik.android.integration.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.integration.lastfm.lastfmAvatarUrlKey
import app.n_zik.android.integration.lastfm.lastfmMaxScrobbleDelaySecondsKey
import app.n_zik.android.integration.lastfm.lastfmMinTrackDurationSecondsKey
import app.n_zik.android.integration.lastfm.lastfmScrobbleThresholdPercentKey
import app.n_zik.android.integration.lastfm.lastfmSessionKey
import app.n_zik.android.integration.lastfm.lastfmUsernameKey
import app.n_zik.android.data.settings.discordAvatarKey
import app.n_zik.android.data.settings.discordPersonalAccessTokenKey
import app.n_zik.android.data.settings.discordUsernameKey
import app.n_zik.android.data.settings.enableYouTubeLoginKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.isDiscordBrowsingEnabledKey
import app.n_zik.android.data.settings.isDiscordPresenceEnabledKey
import app.n_zik.android.data.settings.proxyPasswordEncryptedKey

internal object RescueCredentialArchiveCases {
    val samples = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.associateWith { key ->
        when (SettingsArchiveCredentials.scalarType(key)) {
            "boolean" -> false
            "int" -> 30
            else -> if (key == "githubBackupIdentity") githubIdentityFixture else "sample-value"
        }
    }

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

    // Encrypted key routing

    private val allKeysMap: Map<String, Any?> = SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.associateWith { "x" }

    private fun credentialKeys(ytb: Boolean, discord: Boolean, lastfm: Boolean, includeProxy: Boolean = false): Set<String> =
        SettingsArchiveCredentials.buildCredentialExport(allKeysMap, ytb, discord, lastfm, includeProxy)
            .map { it.second }
            .toSet()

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

    fun `each credential group is independent of the others`() {
        val discordOnly = SettingsArchiveCredentials.buildCredentialExport(sparseCredentialPrefs, false, true, false)

        assertEquals(1, discordOnly.size)
        assertEquals(discordPersonalAccessTokenKey, discordOnly.single().second)
    }

    fun `entries carry the value type name and the raw value`() {
        val with = SettingsArchiveCredentials.buildCredentialExport(sparseCredentialPrefs, false, false, true)
        val session = with.first { it.second == lastfmSessionKey }

        assertEquals("String", session.first)
        assertEquals("session123", session.third)
    }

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

    fun `import restores every plain key and every encrypted key to its own store`() {
        val rows: List<Triple<String, String, Any>> = listOf(
            Triple<String, String, Any>("String", "languageApp", "en"),
            Triple<String, String, Any>("Int", "downloadQuality", 2),
            Triple<String, String, Any>("Long", "lastSyncMillis", 1_729_000_000_000L),
            Triple<String, String, Any>("Float", "playbackSpeed", 1.5),
            Triple<String, String, Any>("Boolean", "persistentQueue", true)
        ) + samples.map { (key, value) -> Triple(SettingsArchiveCredentials.scalarType(key), key, value) }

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
        verify(exactly = samples.values.count { it is String }) { encrypted.putString(any(), any()) }
        verify { encrypted.putBoolean(enableYouTubeLoginKey, false) }
        verify { encrypted.putBoolean(enableYouTubeSyncKey, false) }
        verify { encrypted.putString("githubBackupIdentity", githubIdentityFixture) }
    }

    fun `YouTube keys match the regular settings export`() {
        assertEquals(SettingsArchiveCredentials.YTB_KEYS.toSet(), credentialKeys(ytb = true, discord = false, lastfm = false))
    }

    fun `Discord keys match the regular settings export`() {
        assertEquals(SettingsArchiveCredentials.DISCORD_KEYS.toSet(), credentialKeys(ytb = false, discord = true, lastfm = false))
    }

    fun `Discord keys cover every advanced presence setting`() {
        assertTrue(
            discordAdvancedSettingKeys.all { it in SettingsArchiveCredentials.DISCORD_KEYS },
            "every advanced Discord setting must be exported and import-routed with the credentials"
        )
    }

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

    fun `Last fm keys match the regular settings export`() {
        assertEquals(SettingsArchiveCredentials.LASTFM_KEYS.toSet(), credentialKeys(ytb = false, discord = false, lastfm = true))
    }

    fun `Last fm session key is treated as encrypted`() {
        assertTrue(lastfmSessionKey in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
    }

    fun `normal preference keys are not encrypted`() {
        assertFalse("languageApp" in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
        assertFalse("persistentQueue" in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
        assertFalse("skipSilence" in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
    }

    fun `YTB DISCORD and LASTFM key lists are disjoint`() {
        val ytb = SettingsArchiveCredentials.YTB_KEYS.toSet()
        val discord = SettingsArchiveCredentials.DISCORD_KEYS.toSet()
        val lastfm = SettingsArchiveCredentials.LASTFM_KEYS.toSet()

        assertTrue((ytb intersect discord).isEmpty(), "YTB and Discord keys overlap")
        assertTrue((ytb intersect lastfm).isEmpty(), "YTB and Last.fm keys overlap")
        assertTrue((discord intersect lastfm).isEmpty(), "Discord and Last.fm keys overlap")
    }

    fun `ALL_ENCRYPTED_KEYS is the union of the credential groups and the app-owned encrypted settings`() {
        val expected = (
            SettingsArchiveCredentials.YTB_KEYS + SettingsArchiveCredentials.DISCORD_KEYS + SettingsArchiveCredentials.LASTFM_KEYS + SettingsArchiveCredentials.PROXY_KEYS + "githubBackupIdentity"
            ).toSet()
        assertEquals(expected, SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS.toSet())
    }

    fun `the proxy password key is treated as encrypted`() {
        assertTrue(proxyPasswordEncryptedKey in SettingsArchiveCredentials.ALL_ENCRYPTED_KEYS)
    }

    fun `buildProxyEntries exports the password when set and is empty otherwise`() {
        val withPassword = SettingsArchiveCredentials.buildProxyEntries(mapOf(proxyPasswordEncryptedKey to "s3cret"))
        assertEquals(listOf(Triple("String", proxyPasswordEncryptedKey, "s3cret")), withPassword)

        val empty = SettingsArchiveCredentials.buildProxyEntries(mapOf(proxyPasswordEncryptedKey to null))
        assertTrue(empty.isEmpty())
    }
}
