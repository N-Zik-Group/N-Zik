package app.n_zik.android.playback.services.cache

import android.content.Context

import app.n_zik.android.core.profiles.mediaCacheDir
import app.n_zik.android.core.profiles.profileSharedItems
import app.n_zik.android.core.profiles.resolveProfileDataDirNames
import app.n_zik.android.core.profiles.getActiveProfile

internal fun resolvePlaybackMediaCacheLocation(context: Context): MediaCacheLocation {
    val profileId = getActiveProfile(context)
    val names = resolveProfileDataDirNames(profileId, context.profileSharedItems(profileId))
    return MediaCacheLocation(mediaCacheDir(context, profileId), names.mediaCacheDir, names.mediaCacheIndexDb)
}
