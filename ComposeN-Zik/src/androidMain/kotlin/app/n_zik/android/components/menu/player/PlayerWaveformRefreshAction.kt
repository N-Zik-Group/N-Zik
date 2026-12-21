package app.n_zik.android.components.menu.player

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.components.menu.state.MenuState
import app.n_zik.android.components.tab.toolbar.Clickable
import app.n_zik.android.components.tab.toolbar.Descriptive
import app.n_zik.android.components.tab.toolbar.MenuIcon
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.enums.media.DownloadedStateMedia
import app.n_zik.android.extensions.audiobar.utils.WaveformExtractor
import app.n_zik.android.extensions.audiobar.utils.WaveformResult
import app.n_zik.android.extensions.audiobar.utils.waveformDurationHint
import app.n_zik.android.playback.services.PlayerServiceModern

@OptIn(UnstableApi::class)
@Composable
internal fun rememberPlayerWaveformRefreshAction(
    binder: PlayerServiceModern.Binder,
    audioMediaId: String,
    downloadStateMediaState: State<DownloadedStateMedia>,
    isDownloadInProgressState: State<Boolean>,
    menuState: MenuState,
): MenuIcon {
    return remember(binder, audioMediaId) {
        object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.playing_indicator
            override val messageId: Int = R.string.audio_waveform_action_refresh
            @get:Composable
            override val menuIconTitle: String get() = stringResource(R.string.audio_waveform_action_refresh)
            override val isEnabled: Boolean
                get() = canRefreshPlayerWaveform(downloadStateMediaState.value, isDownloadInProgressState.value)
            override fun onShortClick() {
                if (!isEnabled) return
                Toaster.i(R.string.audio_waveform_updating_message)
                val caches = listOfNotNull(binder.cache, binder.downloadCache)
                val durationHintMs = binder.player.waveformDurationHint(audioMediaId)
                WaveformExtractor.requestUpdateWaveform(appContext(), audioMediaId, caches, durationHintMs) { result ->
                    when (result) {
                        is WaveformResult.Success -> Toaster.s(R.string.audio_waveform_updated_message)
                        is WaveformResult.NotReady -> Toaster.i(R.string.audio_waveform_waiting_for_download_message)
                        is WaveformResult.NoCache, is WaveformResult.Failed -> Toaster.e(R.string.audio_waveform_update_failed_message)
                    }
                }
                menuState.hide()
            }
            override fun onLongClick() {}
        }
    }
}
