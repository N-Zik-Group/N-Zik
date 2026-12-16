package app.n_zik.android.core.backup

import app.n_zik.android.extensions.discord.discordAdvancedActivityTypeKey
import app.n_zik.android.extensions.discord.discordAdvancedButton1EnabledKey
import app.n_zik.android.extensions.discord.discordAdvancedButton2EnabledKey
import app.n_zik.android.extensions.discord.discordAdvancedIdleCloseEnabledKey
import app.n_zik.android.extensions.discord.discordAdvancedPauseClearEnabledKey
import app.n_zik.android.extensions.discord.discordAdvancedPausePresenceEnabledKey
import app.n_zik.android.extensions.discord.discordAdvancedRefreshIntervalMsKey
import app.n_zik.android.extensions.discord.discordAdvancedSettingKeys
import app.n_zik.android.extensions.discord.discordAdvancedShowArtworkKey
import app.n_zik.android.extensions.discord.discordAdvancedShowDetailsKey
import app.n_zik.android.extensions.discord.discordAdvancedShowSmallImageKey
import app.n_zik.android.extensions.discord.discordAdvancedShowStateKey
import app.n_zik.android.extensions.discord.discordAdvancedShowTimestampsKey
import app.n_zik.android.extensions.discord.isDiscordAdvancedModeKey
import app.n_zik.android.extensions.lastfm.isLastfmNowPlayingEnabledKey
import app.n_zik.android.extensions.lastfm.isLastfmScrobbleEnabledKey
import app.n_zik.android.extensions.lastfm.isLastfmScrobblingEnabledKey
import app.n_zik.android.extensions.lastfm.lastfmAvatarUrlKey
import app.n_zik.android.extensions.lastfm.lastfmMaxScrobbleDelaySecondsKey
import app.n_zik.android.extensions.lastfm.lastfmMinTrackDurationSecondsKey
import app.n_zik.android.extensions.lastfm.lastfmScrobbleThresholdPercentKey
import app.n_zik.android.extensions.lastfm.lastfmSessionKey
import app.n_zik.android.extensions.lastfm.lastfmUsernameKey
import app.n_zik.android.utils.discordAvatarKey
import app.n_zik.android.utils.discordPersonalAccessTokenKey
import app.n_zik.android.utils.discordUsernameKey
import app.n_zik.android.utils.enableYouTubeLoginKey
import app.n_zik.android.utils.enableYouTubeSyncKey
import app.n_zik.android.utils.isDiscordBrowsingEnabledKey
import app.n_zik.android.utils.isDiscordPresenceEnabledKey
import app.n_zik.android.utils.proxyPasswordEncryptedKey
import app.n_zik.android.utils.proxyPasswordKey
import app.n_zik.android.utils.useYtLoginOnlyForBrowseKey
import app.n_zik.android.utils.ytAccountChannelHandleKey
import app.n_zik.android.utils.ytAccountEmailKey
import app.n_zik.android.utils.ytAccountNameKey
import app.n_zik.android.utils.ytAccountThumbnailKey
import app.n_zik.android.utils.ytAuthUserKey
import app.n_zik.android.utils.ytCookieKey
import app.n_zik.android.utils.ytDataSyncIdKey
import app.n_zik.android.utils.ytVisitorDataKey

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
