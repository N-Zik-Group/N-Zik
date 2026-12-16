package app.n_zik.android.download.services

import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService

import app.n_zik.android.download.utils.MyDownloadHelper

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
