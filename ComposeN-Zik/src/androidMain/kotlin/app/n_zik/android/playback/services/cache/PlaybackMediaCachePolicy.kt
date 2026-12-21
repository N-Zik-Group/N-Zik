package app.n_zik.android.playback.services.cache

import android.content.Context

import app.n_zik.android.data.profiles.storage.mediaCacheDir
import app.n_zik.android.data.profiles.preferences.profileSharedItems
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames
import app.n_zik.android.data.profiles.preferences.getActiveProfile

internal fun resolvePlaybackMediaCacheLocation(context: Context): MediaCacheLocation {
    val profileId = getActiveProfile(context)
    val names = resolveProfileDataDirNames(profileId, context.profileSharedItems(profileId))
    return MediaCacheLocation(mediaCacheDir(context, profileId), names.mediaCacheDir, names.mediaCacheIndexDb)
}
