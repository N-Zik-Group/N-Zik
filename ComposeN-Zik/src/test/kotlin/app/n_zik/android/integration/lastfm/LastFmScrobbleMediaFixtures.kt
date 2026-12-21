package app.n_zik.android.integration.lastfm

import androidx.media3.common.MediaItem
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import kotlinx.coroutines.ExperimentalCoroutinesApi

@OptIn(ExperimentalCoroutinesApi::class)
internal object LastFmScrobbleMediaFixtures {

    fun onlineItem(id: String = "remoteVideoId1") = MediaItem.Builder().setMediaId(id).build()

    fun localItem(id: String = "${LOCAL_KEY_PREFIX}123") = MediaItem.Builder().setMediaId(id).build()
}
