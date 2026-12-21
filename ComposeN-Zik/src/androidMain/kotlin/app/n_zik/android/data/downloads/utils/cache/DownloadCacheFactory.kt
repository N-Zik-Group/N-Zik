package app.n_zik.android.data.downloads.utils.cache

import java.io.File
import kotlin.io.path.createTempDirectory
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.storage.downloadsDir
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.profileDataPrefs
import app.n_zik.android.data.profiles.preferences.profileSharedItems
import app.n_zik.android.data.profiles.storage.resolveProfileDataDirNames
import app.n_zik.android.data.profiles.storage.settingsProfileFor
import app.n_zik.android.data.settings.exoPlayerDiskDownloadCacheMaxSizeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.options.ExoPlayerDiskDownloadCacheMaxSize

@UnstableApi
/** A null [dir] uses a process-local cache named [tempDirName] and removed on close. */
internal data class DownloadCacheLocation(
    val dir: File?,
    val tempDirName: String,
    val indexDbName: String,
)

/** Resolves the active profile's download cache and index using its sharing settings. */
@UnstableApi
internal fun resolveDownloadCacheLocation(context: Context): DownloadCacheLocation {
    val profileId = getActiveProfile( context )
    val names = resolveProfileDataDirNames( profileId, context.profileSharedItems( profileId ) )
    return DownloadCacheLocation( downloadsDir( context, profileId ), names.downloadsDir, names.downloadsIndexDb )
}

@UnstableApi
internal fun createDownloadCache(
    context: Context,
    downloadCacheSpace: DownloadCacheSpace,
    getDatabaseProvider: (Context, String) -> DatabaseProvider,
): Cache {
    val active = getActiveProfile(context)
    LegacyMediaAccess.reader(context, active, ProfileDataItem.DOWNLOADS)?.let { return it }
    val location = resolveDownloadCacheLocation(context)
    val owner = settingsProfileFor(context, active, ProfileDataItem.DOWNLOADS)
    val settings = profileDataPrefs(context, owner)
    val cacheSize = settings.getEnum(exoPlayerDiskDownloadCacheMaxSizeKey, ExoPlayerDiskDownloadCacheMaxSize.`2GB`)
    val quota = when (cacheSize) {
        ExoPlayerDiskDownloadCacheMaxSize.Unlimited -> Long.MAX_VALUE
        ExoPlayerDiskDownloadCacheMaxSize.Disabled -> 0L
        else -> cacheSize.bytes
    }
    val cacheDir = location.dir ?: createTempDirectory(location.tempDirName).toFile()

    cacheDir.mkdirs()

    val evictor = if (location.dir == null) LeastRecentlyUsedCacheEvictor(cacheSize.bytes) else NoOpCacheEvictor()
    val cache = SimpleCache(
        cacheDir, downloadCacheSpace.evictor(evictor), getDatabaseProvider(context, location.indexDbName),
    )
    return if (location.dir == null || quota == Long.MAX_VALUE) cache
    else DownloadQuotaCache(cache, quota, cacheDir.canonicalFile)
}
