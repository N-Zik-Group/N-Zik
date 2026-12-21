@file:JvmName("ThumbnailKt")
@file:JvmMultifileClass

package app.n_zik.android.feature.player.screen.artwork

import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

@UnstableApi
internal fun Player.neighboringThumbnailUrls(): List<String> =
    listOf(nextMediaItemIndex, previousMediaItemIndex)
        .filter { it in 0 until mediaItemCount && it != currentMediaItemIndex }
        .mapNotNull { getMediaItemAt(it).mediaMetadata.artworkUri?.toString() }
        .distinct()
