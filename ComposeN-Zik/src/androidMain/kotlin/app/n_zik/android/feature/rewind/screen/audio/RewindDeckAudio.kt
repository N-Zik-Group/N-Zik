package app.n_zik.android.feature.rewind.screen.audio

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.media3.common.Player
import kotlinx.coroutines.flow.distinctUntilChanged

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import app.n_zik.android.data.settings.rememberDataStoreIntPreference
import app.n_zik.android.feature.rewind.screen.RewindDeckPageCount
import app.n_zik.android.feature.rewind.screen.data.RewindData
import app.n_zik.android.feature.rewind.screen.data.RewindPeriod

@Stable
internal class RewindDeckAudio(
    val enabled: Boolean,
    val volume: Int,
    private val controller: RewindBackgroundMusicController?,
) {
    val available: Boolean get() = controller != null

    fun previewVolume(volume: Float) {
        controller?.setVolume(volume / 100f)
    }
}

@Composable
internal fun rememberRewindDeckAudio(
    data: RewindData?,
    period: RewindPeriod,
    pagerState: PagerState,
): RewindDeckAudio {
    val playerBinder = LocalPlayerServiceBinder.current
    val bgmEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_BGM_ENABLED, true)
    val bgmVolume by rememberDataStoreIntPreference(
        DataStoreUtils.KEY_REWIND_BGM_VOLUME,
        DataStoreUtils.DEFAULT_REWIND_BGM_VOLUME
    )
    val bgmController = remember(playerBinder) {
        playerBinder?.let { binder ->
            RewindBackgroundMusicController(
                context = appContext(),
                dataSourceFactory = backgroundMusicDataSourceFactory(binder),
                isDownloaded = MyDownloadHelper::isSongDownloaded
            )
        }
    }

    DisposableEffect(bgmController) {
        onDispose { bgmController?.release() }
    }

    // Start under the opening so the first card can fade in with audio.
    LaunchedEffect(bgmController, bgmEnabled, data, period) {
        if (!bgmEnabled) return@LaunchedEffect
        data ?: return@LaunchedEffect
        val topSongs = data.topSongs.map { it.song }
        if (topSongs.isEmpty()) return@LaunchedEffect
        bgmController?.start(
            topSongs = topSongs,
            contentTrack = { page ->
                when (val track = contentTrackForPage(data, page)) {
                    is BgmContentTrack.SongTrack -> track.songId
                    is BgmContentTrack.AlbumTrack -> albumTrackForBgm(track.albumId)
                    BgmContentTrack.None -> null
                }
            },
            period = period
        )
    }

    LaunchedEffect(bgmController, bgmEnabled) {
        bgmController?.setMuted(!bgmEnabled)
    }

    // Apply persisted volume changes to both players.
    LaunchedEffect(bgmController, bgmVolume) {
        bgmController?.setVolume(bgmVolume / 100f)
    }

    // The binder can replace its player during a crossfade.
    LaunchedEffect(bgmController, playerBinder) {
        val controller = bgmController ?: return@LaunchedEffect
        val binder = playerBinder ?: return@LaunchedEffect
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                controller.onMainPlayerPlayingChanged(isPlaying)
            }
        }
        var watched: Player? = null
        fun attach(player: Player) {
            if (watched === player) return
            watched?.removeListener(listener)
            player.addListener(listener)
            watched = player
            controller.onMainPlayerPlayingChanged(player.isPlaying)
        }
        try {
            attach(binder.player)
            binder.playerUpdateTrigger.collect { attach(binder.player) }
        } finally {
            watched?.removeListener(listener)
        }
    }

    // Preload the target during scrolling and swap only after the pager settles.
    LaunchedEffect(bgmController, pagerState) {
        val controller = bgmController ?: return@LaunchedEffect
        var preloadTarget: Int? = null
        snapshotFlow {
            Triple(
                pagerState.currentPage,
                pagerState.currentPageOffsetFraction,
                pagerState.isScrollInProgress
            )
        }.distinctUntilChanged().collect { (page, offset, scrolling) ->
            if (scrolling) {
                // The target can change once the swipe leaves the dead zone.
                val target = scrollTargetPage(page, offset)
                if (preloadTarget != target) {
                    preloadTarget = target
                    controller.onScrollStarted(target.coerceIn(0, RewindDeckPageCount - 1))
                }
            } else {
                preloadTarget = null
                controller.onPageSettled(page)
            }
        }
    }

    return remember(bgmEnabled, bgmVolume, bgmController) {
        RewindDeckAudio(bgmEnabled, bgmVolume, bgmController)
    }
}
