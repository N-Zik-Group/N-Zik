package app.n_zik.android.playback.services.cache

import java.io.Closeable
import java.io.File
import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import kotlinx.coroutines.launch
import app.n_zik.android.data.profiles.storage.ProfileDataItem
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.legacy.LegacyMediaAccess
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.exoPlayerDiskCacheMaxSizeKey
import app.n_zik.android.data.settings.getEnum
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.settings.options.ExoPlayerDiskCacheMaxSize
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.download.DownloadCachePromotion
import app.n_zik.android.playback.services.metadata.StoredPlaybackMetadata
import app.n_zik.android.playback.services.streaming.PLAYBACK_METADATA_LIMIT
import app.n_zik.android.playback.services.streaming.PlaybackData
import app.n_zik.android.playback.services.streaming.PlaybackDataStore
import app.n_zik.android.playback.services.streaming.playbackDataCache
import app.n_zik.android.playback.services.streaming.streamMetadataLock
import app.n_zik.android.core.coroutines.NzikDispatchers

/** Selects a temporary directory when [dir] is null and a per-profile index when the cache is separate. */
internal data class MediaCacheLocation(
    val dir: File?,
    val tempDirName: String,
    val indexDbName: String,
)

/** Resolves the active profile cache. Separate storage uses a suffixed folder and index. Shared storage uses the base profile [app.n_zik.android.data.profiles.storage.mediaCacheDir] and index. When disabled, the caller uses a process-local [MediaCacheLocation.tempDirName] that deletes itself after close. */
internal fun mediaCacheLocation(context: Context): MediaCacheLocation {
    return resolvePlaybackMediaCacheLocation(context)
}

@UnstableApi
internal class PlaybackServiceCache(
    private val service: PlayerServiceModern,
) {
    val streamingCacheChanges = StreamingCacheChanges()
    @Volatile var boundStreamingCache: ActiveStreamingCleanup.BoundCache? = null
        private set
    private var downloadPromotionCache: Closeable? = null
    internal var maxPlaybackCaptureBytes = 0L
        private set

    internal var storedPlaybackMetadata: StoredPlaybackMetadata? = null
        private set

    lateinit var cache: Cache
    lateinit var downloadCache: Cache

    fun initialize() {
        val cacheSize =
            service.preferences.getEnum(exoPlayerDiskCacheMaxSizeKey, ExoPlayerDiskCacheMaxSize.`2GB`)

        maxPlaybackCaptureBytes = playbackCaptureLimitBytes(service, cacheSize)
        val cacheEvictor = streamingCacheEvictor(service, cacheSize)

        val ownerId = getActiveProfile(service.applicationContext)
        val owner = profileStorageIdentity(service.applicationContext, ownerId)
        val location = mediaCacheLocation(service.applicationContext)

        cache = LegacyMediaAccess.reader(service.applicationContext, ownerId, ProfileDataItem.MEDIA_CACHE)
            ?: openPlaybackStreamingCache(service, location, cacheEvictor, streamingCacheChanges) { newCache, privateRoot ->
                if (owner != null) {
                    boundStreamingCache = ActiveStreamingCleanup.BoundCache(
                        owner, privateRoot, newCache, streamingCacheChanges::originOf,
                    )
                }
            }
        streamingCacheChanges.observe(cache, service.coroutineScope)
        downloadPromotionCache = owner?.let { DownloadCachePromotion.bind(it, cache) }
        downloadCache = MyDownloadHelper.getDownloadCache(service.applicationContext)
        storedPlaybackMetadata = owner?.let {
            StoredPlaybackMetadata(service.applicationContext, service.coroutineScope, it, cache, downloadCache)
        }

        if (owner != null) service.coroutineScope.launch(NzikDispatchers.DATA) {
            val context = service.applicationContext
            synchronized(streamMetadataLock) {
                if (!isCurrentProcessStorageProfile(context, owner)) return@synchronized
                val clients = PlaybackDataStore.loadStreamClients(context, owner)
                // Never evict a live resolution to make space for historical metadata.
                val room = PLAYBACK_METADATA_LIMIT - playbackDataCache.size
                for ((videoId, client) in clients.toList().takeLast(room)) {
                    playbackDataCache.putIfAbsent(videoId, PlaybackData(
                        streamUrl = "",
                        format = null,
                        loudnessDb = null,
                        videoDetails = null,
                        playbackTracking = null,
                        streamExpiresInSeconds = null,
                        streamClient = client,
                    ))
                }
            }
        }
    }

    fun closePromotion() {
        downloadPromotionCache?.close()
        downloadPromotionCache = null
    }

    fun detachStreamingCache(): ActiveStreamingCleanup.BoundCache? {
        val bound = boundStreamingCache
        boundStreamingCache = null
        return bound
    }

    fun shutdown(
        bound: ActiveStreamingCleanup.BoundCache?,
        cleanup: ((ActiveStreamingCleanup.BoundCache?) -> Unit)?,
        complete: () -> Unit,
    ) {
        shutdownPlaybackStreamingCache(
            bound = bound,
            cleanup = cleanup,
            cache = { if (::cache.isInitialized) cache else null },
            changes = streamingCacheChanges,
            onReleased = complete,
        )
    }
}
