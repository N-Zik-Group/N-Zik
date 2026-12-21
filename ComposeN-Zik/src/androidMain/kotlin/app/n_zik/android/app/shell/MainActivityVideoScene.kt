package app.n_zik.android.app.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.core.coil.artwork.resize
import app.n_zik.android.feature.player.options.PipModule
import app.n_zik.android.integration.pip.PipModuleContainer
import app.n_zik.android.integration.pip.PipModuleCover
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.design.layout.CrossfadeContainer
import app.n_zik.android.feature.player.components.sheet.PlayerSheetState
import app.n_zik.android.feature.player.screen.components.video.MusicVideoPresentation
import app.n_zik.android.feature.player.screen.components.video.PlayerMusicVideo
import app.n_zik.android.feature.player.screen.components.video.rememberPlayerMusicVideo
import app.n_zik.android.playback.controls.PlaybackPositionClock
import app.n_zik.android.data.settings.pipModuleKey
import app.n_zik.android.playback.controls.rememberPlaybackPositionClock
import app.n_zik.android.data.settings.rememberPreference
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
    }
}
