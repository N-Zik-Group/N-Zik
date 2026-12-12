package app.n_zik.android.components.ui.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.core.coil.resize
import app.n_zik.android.enums.PipModule
import app.n_zik.android.extensions.pip.PipModuleContainer
import app.n_zik.android.extensions.pip.PipModuleCover
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.ui.components.themed.CrossfadeContainer
import app.n_zik.android.ui.screens.player.PlayerSheetState
import app.n_zik.android.ui.screens.player.components.ClipPanelHost
import app.n_zik.android.ui.screens.player.components.LocalPlayerMusicVideo
import app.n_zik.android.ui.screens.player.components.MusicVideoPresentation
import app.n_zik.android.ui.screens.player.components.PlayerMusicVideo
import app.n_zik.android.ui.screens.player.components.rememberPlayerMusicVideo
import app.n_zik.android.utils.LocalPlaybackPositionClock
import app.n_zik.android.utils.PlaybackPositionClock
import app.n_zik.android.utils.pipModuleKey
import app.n_zik.android.utils.rememberPlaybackPositionClock
import app.n_zik.android.utils.rememberPreference
import timber.log.Timber

@Composable
internal fun MainActivityVideoScene(
    binder: PlayerServiceModern.Binder?,
    pipState: State<Boolean>,
    playerSheetState: PlayerSheetState,
    offlineMode: Boolean,
    content: @Composable (PlayerMusicVideo, PlaybackPositionClock?) -> Unit,
) {
    val positionClock = binder?.takeUnless { pipState.value }?.let { service ->
        val generation by service.playerUpdateTrigger.collectAsStateWithLifecycle()
        service.player.rememberPlaybackPositionClock(generation)
    }
    val videoSession = rememberPlayerMusicVideo(
        audio = binder?.player,
        collapsed = playerSheetState.isCollapsed || playerSheetState.isDismissed,
        inPip = pipState.value,
        enabled = !offlineMode,
    )
    Box(Modifier.fillMaxSize()) {
        CrossfadeContainer(state = pipState.value) { isCurrentInPip ->
            Timber.tag("MainActivity").d("pipState ${pipState.value} CrossfadeContainer isCurrentInPip $isCurrentInPip ")
            val pipModule by rememberPreference(pipModuleKey, PipModule.Cover)
            if (isCurrentInPip && videoSession.selected) {
                MusicVideoPresentation(videoSession, binder?.player, inPip = true)
            } else if (isCurrentInPip) {
                Box(Modifier.fillMaxSize().background(Color.Transparent)) {
                    when (pipModule) {
                        PipModule.Cover -> PipModuleContainer {
                            PipModuleCover(
                                url = binder?.player?.currentMediaItem?.mediaMetadata?.artworkUri
                                    ?.toString()
                                    ?.resize(1000, 1000)
                                    .orEmpty(),
                            )
                        }
                    }
                }
            } else {
                content(videoSession, positionClock)
            }
        }

        if (videoSession.selected && videoSession.fullscreen && !pipState.value) {
            Box(Modifier.fillMaxSize().zIndex(1f)) {
                CompositionLocalProvider(
                    LocalPlayerMusicVideo provides videoSession,
                    LocalPlayerServiceBinder provides binder,
                    LocalPlaybackPositionClock provides positionClock,
                ) {
                    MusicVideoPresentation(videoSession, binder?.player, inPip = false)
                }
            }
        }
        if (!pipState.value && !offlineMode) {
            videoSession.clip?.let { clip ->
                ClipPanelHost(clip, binder)
            }
        }
    }
}
