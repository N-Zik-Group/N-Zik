@file:UnstableApi

package app.n_zik.android.data.downloads.utils.manager

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.offline.DownloadService.sendAddDownload
import androidx.media3.exoplayer.offline.DownloadService.sendRemoveDownload

@OptIn(UnstableApi::class)
inline fun <reified T : DownloadService> Context.download(request: DownloadRequest) = runCatching {
    sendAddDownload(
        /* context         = */ this,
        /* clazz           = */ T::class.java,
        /* downloadRequest = */ request,
        /* foreground      = */ true
    )
}.recoverCatching {
    sendAddDownload(
        /* context         = */ this,
        /* clazz           = */ T::class.java,
        /* downloadRequest = */ request,
        /* foreground      = */ false
    )
}

@OptIn(UnstableApi::class)
inline fun <reified T : DownloadService> Context.removeDownload(mediaId: String) = runCatching {
    sendRemoveDownload(
        /* context         = */ this,
        /* clazz           = */ T::class.java,
        /* id              = */ mediaId,
        /* foreground      = */ false
    )
}
