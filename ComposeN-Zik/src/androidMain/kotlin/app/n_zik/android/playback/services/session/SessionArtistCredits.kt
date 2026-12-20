package app.n_zik.android.playback.services.session

import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract

@UnstableApi
internal fun MediaItem.sessionArtistTrackId(): String =
    AutoMediaIdContract.parseSelection(mediaId)?.songId
        ?: localConfiguration?.customCacheKey
        ?: mediaId.substringAfterLast('/')
