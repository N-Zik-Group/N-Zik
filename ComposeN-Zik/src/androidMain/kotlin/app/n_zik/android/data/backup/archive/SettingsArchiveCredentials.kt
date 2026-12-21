package app.n_zik.android.data.backup.archive

import app.n_zik.android.integration.discord.settings.discordAdvancedActivityTypeKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton1EnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedButton2EnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedIdleCloseEnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedPauseClearEnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedPausePresenceEnabledKey
import app.n_zik.android.integration.discord.settings.discordAdvancedRefreshIntervalMsKey
import app.n_zik.android.integration.discord.settings.discordAdvancedSettingKeys
import app.n_zik.android.integration.discord.settings.discordAdvancedShowArtworkKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowDetailsKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowSmallImageKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowStateKey
import app.n_zik.android.integration.discord.settings.discordAdvancedShowTimestampsKey
import app.n_zik.android.integration.discord.settings.isDiscordAdvancedModeKey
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
import app.n_zik.android.data.settings.proxyPasswordKey
import app.n_zik.android.data.settings.useYtLoginOnlyForBrowseKey
import app.n_zik.android.data.settings.ytAccountChannelHandleKey
import app.n_zik.android.data.settings.ytAccountEmailKey
import app.n_zik.android.data.settings.ytAccountNameKey
import app.n_zik.android.data.settings.ytAccountThumbnailKey
import app.n_zik.android.data.settings.ytAuthUserKey
import app.n_zik.android.data.settings.ytCookieKey
import app.n_zik.android.data.settings.ytDataSyncIdKey
import app.n_zik.android.data.settings.ytVisitorDataKey

/** Defines which settings archive entries require encrypted preferences. */
internal object SettingsArchiveCredentials {
    val YTB_KEYS = listOf(
        ytCookieKey, ytVisitorDataKey, ytDataSyncIdKey, ytAuthUserKey,
        ytAccountNameKey, ytAccountEmailKey, ytAccountChannelHandleKey,
        ytAccountThumbnailKey, enableYouTubeLoginKey, enableYouTubeSyncKey,
        useYtLoginOnlyForBrowseKey
    )
    // Include advanced-mode customization stored alongside the Discord token.
    val DISCORD_KEYS = listOf(
        discordPersonalAccessTokenKey, discordAvatarKey, discordUsernameKey,
        isDiscordPresenceEnabledKey, isDiscordBrowsingEnabledKey
    ) + discordAdvancedSettingKeys
    val LASTFM_KEYS = listOf(
        lastfmSessionKey, lastfmUsernameKey, lastfmAvatarUrlKey,
        isLastfmScrobblingEnabledKey, isLastfmNowPlayingEnabledKey,
        isLastfmScrobbleEnabledKey, lastfmMinTrackDurationSecondsKey,
        lastfmScrobbleThresholdPercentKey, lastfmMaxScrobbleDelaySecondsKey
    )
    val PROXY_KEYS = listOf(proxyPasswordEncryptedKey)
    val ALL_ENCRYPTED_KEYS = YTB_KEYS + DISCORD_KEYS + LASTFM_KEYS + PROXY_KEYS + listOf("githubBackupIdentity")

    private val reservedKeys = ALL_ENCRYPTED_KEYS.toSet() + proxyPasswordKey

    fun isCredential(key: String) = key in reservedKeys

    fun scalarType(key: String): String = when (key) {
        enableYouTubeLoginKey, enableYouTubeSyncKey, useYtLoginOnlyForBrowseKey,
        isLastfmScrobblingEnabledKey, isLastfmNowPlayingEnabledKey, isLastfmScrobbleEnabledKey,
        isDiscordPresenceEnabledKey, isDiscordBrowsingEnabledKey,
        isDiscordAdvancedModeKey, discordAdvancedPausePresenceEnabledKey,
        discordAdvancedButton1EnabledKey, discordAdvancedButton2EnabledKey,
        discordAdvancedShowStateKey, discordAdvancedShowDetailsKey,
        discordAdvancedShowArtworkKey, discordAdvancedShowSmallImageKey,
        discordAdvancedShowTimestampsKey, discordAdvancedPauseClearEnabledKey,
        discordAdvancedIdleCloseEnabledKey -> "boolean"
        lastfmMinTrackDurationSecondsKey, lastfmScrobbleThresholdPercentKey, lastfmMaxScrobbleDelaySecondsKey,
        discordAdvancedActivityTypeKey, discordAdvancedRefreshIntervalMsKey -> "int"
        else -> "string"
    }

    fun buildProxyEntries(encryptedPrefs: Map<String, Any?>): List<Triple<String, String, Any>> =
        PROXY_KEYS.mapNotNull { key ->
            val value = encryptedPrefs[key] ?: return@mapNotNull null
            val type = value::class.simpleName ?: "null"
            if (type == "null") return@mapNotNull null
            Triple(type, key, value)
        }

    /** Assembles selected groups in archive order for manual and automatic exports. */
    fun buildCredentialExport(
        encryptedPrefs: Map<String, Any?>,
        includeYtb: Boolean,
        includeDiscord: Boolean,
        includeLastfm: Boolean,
        includeProxy: Boolean = false,
        includeGitHub: Boolean = false,
        legacyProxyPassword: String? = null,
    ): List<Triple<String, String, Any>> {
        if (!includeYtb && !includeDiscord && !includeLastfm && !includeProxy && !includeGitHub) return emptyList()
        val keys = mutableListOf<String>()
        if (includeYtb) keys.addAll(YTB_KEYS)
        if (includeDiscord) keys.addAll(DISCORD_KEYS)
        if (includeLastfm) keys.addAll(LASTFM_KEYS)
        if (includeProxy) keys.addAll(PROXY_KEYS)
        if (includeGitHub) keys.add("githubBackupIdentity")
        return keys.mapNotNull { key ->
            // Retain a password from an inactive, unmigrated profile under the encrypted import key.
            val value = if (key == proxyPasswordEncryptedKey && key !in encryptedPrefs) {
                legacyProxyPassword?.takeIf { it.isNotEmpty() }
            } else encryptedPrefs[key]
            if (value == null) return@mapNotNull null
            val type = value::class.simpleName ?: "null"
            if (type == "null") return@mapNotNull null
            Triple(type, key, value)
        }
    }
}
