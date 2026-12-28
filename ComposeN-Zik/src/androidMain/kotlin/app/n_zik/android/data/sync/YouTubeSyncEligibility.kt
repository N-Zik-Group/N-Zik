package app.n_zik.android.data.sync

import app.n_zik.android.BuildConfig
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.settings.autosyncAlbumsKey
import app.n_zik.android.data.settings.autosyncArtistsKey
import app.n_zik.android.data.settings.autosyncPlaylistsKey
import app.n_zik.android.data.settings.enableYouTubeSyncKey
import app.n_zik.android.data.settings.encryptedPreferences
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncImportEpisodesKey
import app.n_zik.android.data.settings.syncImportLibrarySongsKey
import app.n_zik.android.data.settings.syncImportUploadedAlbumsKey
import app.n_zik.android.data.settings.syncImportUploadedSongsKey
import app.n_zik.android.data.settings.useLoginForBrowseKey
import app.n_zik.android.integration.youtubelogin.isYouTubeLoggedIn
import app.n_zik.android.integration.youtubelogin.isYouTubeLoginEnabled

internal fun isYouTubeSyncBuild(buildType: String = BuildConfig.BUILD_TYPE): Boolean =
    buildType == "debug" || buildType == "dev64" || buildType == "dev32"

fun isYouTubeSyncEnabled(): Boolean {
    if (!isYouTubeSyncBuild()) return false
    val isYouTubeSyncEnabled = appContext().encryptedPreferences.getBoolean(enableYouTubeSyncKey, false)
    val useLoginForBrowse = appContext().preferences.getBoolean(useLoginForBrowseKey, true)
    return isYouTubeSyncEnabled && isYouTubeLoggedIn() && isYouTubeLoginEnabled() && useLoginForBrowse
}

/** Each collection reads its own opt-in and records the cooldown under the same key. */
internal enum class YouTubeImportTarget(val feature: String, val preferenceKey: String) {
    Albums("albums", autosyncAlbumsKey),
    Artists("artists", autosyncArtistsKey),
    Episodes("episodes", syncImportEpisodesKey),
    LibrarySongs("librarySongs", syncImportLibrarySongsKey),
    Playlists("playlists", autosyncPlaylistsKey),
    UploadedAlbums("uploadedAlbums", syncImportUploadedAlbumsKey),
    UploadedSongs("uploadedSongs", syncImportUploadedSongsKey);

    fun canStart(force: Boolean): Boolean {
        if (!isYouTubeSyncEnabled() || !canImportFromYTM()) return false
        if (force) return true
        return isSyncCooldownElapsedFor(feature) &&
            appContext().preferences.getBoolean(preferenceKey, false) &&
            !isBackgroundGuardActive()
    }

    fun markCompleted() = setLastSyncTimeFor(feature)
}
