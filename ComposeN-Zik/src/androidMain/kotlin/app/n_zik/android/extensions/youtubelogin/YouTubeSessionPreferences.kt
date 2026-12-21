package app.n_zik.android.extensions.youtubelogin

import android.content.SharedPreferences

import androidx.core.content.edit

import app.n_zik.android.MainApplication
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.components.settings.accounts.allowsAccountSearch
import app.n_zik.android.core.network.client.Store
import app.n_zik.android.playback.services.streaming.clearStreamCaches
import app.n_zik.android.core.settings.autosyncAlbumsKey
import app.n_zik.android.core.settings.autosyncArtistsKey
import app.n_zik.android.core.settings.autosyncLikesKey
import app.n_zik.android.core.settings.autosyncPlaylistsKey
import app.n_zik.android.core.sync.cancelAllSyncs
import app.n_zik.android.core.settings.enableYouTubeLoginKey
import app.n_zik.android.core.settings.enableYouTubeSyncKey
import app.n_zik.android.core.settings.encryptedPreferencesUpdateTrigger
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.syncImportEpisodesKey
import app.n_zik.android.core.settings.syncImportHistoryKey
import app.n_zik.android.core.settings.syncImportLibrarySongsKey
import app.n_zik.android.core.settings.syncImportUploadedAlbumsKey
import app.n_zik.android.core.settings.syncImportUploadedSongsKey
import app.n_zik.android.core.settings.syncPushAlbumBookmarkKey
import app.n_zik.android.core.settings.syncPushArtistFollowKey
import app.n_zik.android.core.settings.syncPushEpisodeKey
import app.n_zik.android.core.settings.syncPushHistoryKey
import app.n_zik.android.core.settings.syncPushPlaylistKey
import app.n_zik.android.core.settings.syncPushSongLikeKey
import app.n_zik.android.core.settings.useLoginForBrowseKey
import app.n_zik.android.core.settings.ytAccountChannelHandleKey
import app.n_zik.android.core.settings.ytAccountEmailKey
import app.n_zik.android.core.settings.ytAccountNameKey
import app.n_zik.android.core.settings.ytAccountThumbnailKey
import app.n_zik.android.core.settings.ytAuthUserKey
import app.n_zik.android.core.settings.ytCookieExpiredKey
import app.n_zik.android.core.settings.ytCookieKey
import app.n_zik.android.core.settings.ytDataSyncIdKey
import app.n_zik.android.core.settings.ytVisitorDataKey
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YouTubeSession
import app.n_zik.innertube.isDelegatedYouTubeId
import app.n_zik.innertube.models.AccountInfo
import app.n_zik.innertube.normalizeYouTubeAuthUser
import app.n_zik.innertube.normalizeYouTubeDataSyncId

internal fun SharedPreferences.readYouTubeSession(): YouTubeSession {
    val cookie = getString(ytCookieKey, null)?.takeIf(String::isNotBlank)
    val route = cookie?.let { getString(ytDataSyncIdKey, null) }
    return YouTubeSession(
        cookie = cookie,
        visitorData = getString(ytVisitorDataKey, null)?.takeIf(String::isNotBlank),
        dataSyncId = normalizeYouTubeDataSyncId(route),
        delegated = isDelegatedYouTubeId(route) || route?.matches(Regex("[A-Za-z0-9_-]+[|]{2}")) == true,
        authUser = cookie?.let { normalizeYouTubeAuthUser(getString(ytAuthUserKey, null)) },
    )
}

internal fun SharedPreferences.Editor.putYouTubeSession(session: YouTubeSession) {
    putString(ytCookieKey, session.cookie)
    putString(ytVisitorDataKey, session.visitorData)
    // Keep YouTube's delegated page marker without persisting the parent account identifier.
    putString(ytDataSyncIdKey, session.dataSyncId?.let { if (session.delegated) "$it||" else it })
    putString(ytAuthUserKey, session.authUser)
}

internal fun SharedPreferences.restoreVerifiedYouTubeLogin() {
    edit { remove(ytCookieExpiredKey) }
    MainApplication.cookieStatus = MainApplication.CookieStatus.VALID
    Innertube.useLoginForBrowse = getBoolean(useLoginForBrowseKey, true)
    Innertube.useLoginForSearch = allowsAccountSearch()
}

internal fun SharedPreferences.expireYouTubeLogin(secure: SharedPreferences, rejected: YouTubeSession) {
    val saved = secure.readYouTubeSession()
    if (!secure.getBoolean(enableYouTubeLoginKey, false) || saved.cookie.isNullOrBlank() ||
        saved.copy(visitorData = rejected.visitorData, authUser = saved.authUser ?: "0") != rejected
    ) return
    MainApplication.cookieStatus = MainApplication.CookieStatus.EXPIRED
    edit { putBoolean(ytCookieExpiredKey, true) }
    Store.setSession(YouTubeSession(null, rejected.visitorData, null, null))
    Innertube.useLoginForBrowse = false
    Innertube.useLoginForSearch = false
}

internal fun saveVerifiedYouTubeSession(
    prefs: SharedPreferences,
    session: YouTubeSession,
    account: AccountInfo,
    webProfileName: String?,
    knownAccounts: List<YouTubeBrowserAccount>,
) {
    cancelAllSyncs()
    prefs.persistYouTubeLogin(appContext().preferences, session, account, webProfileName, knownAccounts)
    Store.setSession(session)
    clearStreamCaches()
    encryptedPreferencesUpdateTrigger++
}

internal fun SharedPreferences.resetYouTubeSyncChoices() {
    edit {
        putBoolean(autosyncArtistsKey, false)
        putBoolean(autosyncAlbumsKey, false)
        putBoolean(autosyncPlaylistsKey, false)
        putBoolean(autosyncLikesKey, false)
        putBoolean(syncImportHistoryKey, false)
        putBoolean(syncImportLibrarySongsKey, false)
        putBoolean(syncImportUploadedSongsKey, false)
        putBoolean(syncImportUploadedAlbumsKey, false)
        putBoolean(syncImportEpisodesKey, false)
        putBoolean(syncPushHistoryKey, false)
        putBoolean(syncPushSongLikeKey, false)
        putBoolean(syncPushAlbumBookmarkKey, false)
        putBoolean(syncPushArtistFollowKey, false)
        putBoolean(syncPushPlaylistKey, false)
        putBoolean(syncPushEpisodeKey, false)
    }
}

internal fun SharedPreferences.persistYouTubeLogin(
    settings: SharedPreferences,
    session: YouTubeSession,
    account: AccountInfo,
    webProfileName: String?,
    knownAccounts: List<YouTubeBrowserAccount>,
) {
    val previous = readYouTubeSession()
    val email = getString(ytAccountEmailKey, null)
    val handle = getString(ytAccountChannelHandleKey, null)
    val sameHandle = !handle.isNullOrBlank() && handle.equals(account.channelHandle, ignoreCase = true)
    val sameEmailOnly = handle.isNullOrBlank() && account.channelHandle.isNullOrBlank() &&
        !email.isNullOrBlank() && email.equals(account.email, ignoreCase = true)
    val changedAccount = previous.cookie == null ||
        readActiveYouTubeBrowserAccount(this) != webProfileName ||
        previous.dataSyncId != session.dataSyncId ||
        (previous.authUser ?: "0") != (session.authUser ?: "0") ||
        previous.delegated != session.delegated ||
        (!email.isNullOrBlank() && !account.email.isNullOrBlank() && !email.equals(account.email, ignoreCase = true)) ||
        (previous.dataSyncId == null && !sameHandle && !sameEmailOnly &&
            (previous.cookie != session.cookie || !handle.isNullOrBlank() && !account.channelHandle.isNullOrBlank()))
    if (changedAccount) settings.resetYouTubeSyncChoices()
    edit {
        putYouTubeSession(session)
        putYouTubeBrowserAccount(webProfileName, account, knownAccounts)
        putString(ytAccountNameKey, account.name)
        putString(ytAccountEmailKey, account.email)
        putString(ytAccountChannelHandleKey, account.channelHandle)
        putString(ytAccountThumbnailKey, account.thumbnailUrl)
        putBoolean(enableYouTubeLoginKey, true)
        if (changedAccount) putBoolean(enableYouTubeSyncKey, false)
    }
}

internal fun SharedPreferences.removeYouTubeLogin(settings: SharedPreferences) {
    settings.resetYouTubeSyncChoices()
    edit {
        putYouTubeSession(YouTubeSession(null, null, null, null))
        remove(ytAccountNameKey)
        remove(ytAccountEmailKey)
        remove(ytAccountChannelHandleKey)
        remove(ytAccountThumbnailKey)
        putBoolean(enableYouTubeSyncKey, false)
    }
}

internal fun clearSavedYouTubeSession(prefs: SharedPreferences, forgetProfile: String? = null) {
    cancelAllSyncs()
    prefs.removeYouTubeLogin(appContext().preferences)
    Store.setSession(YouTubeSession(null, null, null, null))
    Innertube.useLoginForBrowse = false
    Innertube.useLoginForSearch = false
    clearStreamCaches()
    encryptedPreferencesUpdateTrigger++
    if (forgetProfile != null && forgetProfile == prefs.removableYouTubeProfile(supportsYouTubeBrowserProfiles())) {
        clearYouTubeBrowserProfile(forgetProfile)
        removeYouTubeBrowserAccount(prefs, forgetProfile)
    }
}
