package app.n_zik.android.feature.player.menu

import androidx.annotation.OptIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import kotlinx.coroutines.flow.map

import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Clickable
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.media.options.DownloadedStateMedia
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.getDownloadStateMedia
import app.n_zik.android.data.settings.playerTimelineTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.player.options.PlayerTimelineType
import app.n_zik.android.integration.audiobar.waveform.WaveformExtractor
import app.n_zik.android.integration.audiobar.waveform.WaveformResult
import app.n_zik.android.integration.audiobar.waveform.waveformDurationHint
import app.n_zik.android.playback.services.PlayerServiceModern

@OptIn(UnstableApi::class)
@Composable
internal fun rememberPlayerWaveformRefreshAction(
    binder: PlayerServiceModern.Binder?,
    audioMediaId: String,
    downloadStateMediaState: State<DownloadedStateMedia>,
    isDownloadInProgressState: State<Boolean>,
    menuState: MenuState,
    warnIfUnavailable: Boolean = false,
): MenuIcon {
    return remember(binder, audioMediaId, menuState, warnIfUnavailable) {
        object : MenuIcon, Descriptive, Clickable {
            override val iconId: Int = R.drawable.playing_indicator
            override val messageId: Int = R.string.audio_waveform_action_refresh
            @get:Composable
            override val menuIconTitle: String get() = stringResource(R.string.audio_waveform_action_refresh)
            override val isEnabled: Boolean
                get() = canRefreshPlayerWaveform(downloadStateMediaState.value, isDownloadInProgressState.value)
            override fun onShortClick() {
                if (!isEnabled) {
                    if (warnIfUnavailable) Toaster.w(R.string.audio_waveform_complete_file_required_message)
                    return
                }
                Toaster.i(R.string.audio_waveform_updating_message)
                val caches = listOfNotNull(binder?.cache, binder?.downloadCache)
                val durationHintMs = binder?.player?.waveformDurationHint(audioMediaId) ?: 0L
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

@OptIn(UnstableApi::class)
@Composable
internal fun rememberItemWaveformRefreshAction(
    binder: PlayerServiceModern.Binder?,
    mediaId: String,
    menuState: MenuState,
): MenuIcon? {
    val timeline by rememberPreference(playerTimelineTypeKey, PlayerTimelineType.Wavy)
    val action = rememberTrackWaveformRefreshAction(binder, mediaId, menuState, warnIfUnavailable = true)
    return action.takeIf { timeline == PlayerTimelineType.AudioWaves }
}

@OptIn(UnstableApi::class)
@Composable
internal fun rememberTrackWaveformRefreshAction(
    binder: PlayerServiceModern.Binder?,
    mediaId: String,
    menuState: MenuState,
    warnIfUnavailable: Boolean,
): MenuIcon {
    val state = rememberUpdatedState(
        binder?.let { getDownloadStateMedia(it, mediaId) } ?: DownloadedStateMedia.NOT_CACHED_OR_DOWNLOADED
    )
    val inProgress = remember(mediaId) {
        MyDownloadHelper.getDownload(mediaId).map { download ->
            when (download?.state) {
                Download.STATE_QUEUED, Download.STATE_DOWNLOADING, Download.STATE_RESTARTING -> true
                else -> false
            }
        }
    }.collectAsStateWithLifecycle(initialValue = false, context = NzikDispatchers.DATA)
    return rememberPlayerWaveformRefreshAction(
        binder, mediaId, state, inProgress, menuState, warnIfUnavailable,
    )
}
