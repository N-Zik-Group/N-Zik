package app.n_zik.android.data.downloads.services

import android.content.Context
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.playback.services.cache.StreamingCacheReaders

@UnstableApi
internal fun captureDownloadOwner(context: Context): ProfileDownloadCommands? = try {
    ProfileDownloadCommands.capture(context)
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.tag("MyDownloadService").w("Cannot identify download owner (%s)", error.javaClass.simpleName)
    null
}

@UnstableApi
internal fun releaseRejectedCommand(intent: Intent?) {
    when (intent?.action) {
        DownloadService.ACTION_ADD_DOWNLOAD -> {
            @Suppress("DEPRECATION")
            val request = intent.getParcelableExtra<DownloadRequest>(DownloadService.KEY_DOWNLOAD_REQUEST) ?: return
            if (intent.hasExtra(DOWNLOAD_REPLACEMENT_QUALITY_EXTRA)) {
                if (!MyDownloadHelper.releaseRejectedQualityReplacement(request)) return
            } else {
                if (!MyDownloadHelper.releaseDownloadAdd(request)) return
            }
            MyDownloadHelper.completeBatchAttempt(request)
        }
        DownloadService.ACTION_REMOVE_DOWNLOAD -> {
            val mediaId = intent.getStringExtra(DownloadService.KEY_CONTENT_ID) ?: return
            val token = intent.getStringExtra(DOWNLOAD_REMOVE_TOKEN_EXTRA) ?: return
            MyDownloadHelper.releaseDownloadRemoval(mediaId, token)
        }
    }
}

@UnstableApi
internal fun Intent.intersectsCleanup(): Boolean {
    val cache = MyDownloadHelper.boundDownloadCache() ?: return false
    return when (action) {
        DownloadService.ACTION_ADD_DOWNLOAD -> {
            @Suppress("DEPRECATION")
            val request = getParcelableExtra<DownloadRequest>(DownloadService.KEY_DOWNLOAD_REQUEST)
            request != null && (
                StreamingCacheReaders.isReserved(cache, request.id) ||
                    StreamingCacheReaders.isReserved(cache, request.customCacheKey ?: request.id)
                )
        }
        DownloadService.ACTION_REMOVE_DOWNLOAD, DownloadService.ACTION_SET_STOP_REASON -> {
            val id = getStringExtra(DownloadService.KEY_CONTENT_ID)
            if (action == DownloadService.ACTION_REMOVE_DOWNLOAD && id != null) return MyDownloadHelper.removalIntersectsCleanup(id)
            val cacheKey = MyDownloadHelper.downloads.value[id]?.request?.cacheKey
            StreamingCacheReaders.isReserved(cache, id) ||
                cacheKey != null && StreamingCacheReaders.isReserved(cache, cacheKey)
        }
        DownloadService.ACTION_SET_REQUIREMENTS ->
            StreamingCacheReaders.isReserved(cache, null)
        else -> false
    }
}
