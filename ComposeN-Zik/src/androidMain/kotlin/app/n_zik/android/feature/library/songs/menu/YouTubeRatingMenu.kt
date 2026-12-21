package app.n_zik.android.feature.library.songs.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.DialogActionList
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.progress.InProgressDialog
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.youtube.actions.rememberYouTubeAction
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.sync.isYouTubeSyncVideoId
import app.n_zik.innertube.commands.YouTubeRating
import app.n_zik.innertube.commands.rateVideo
import app.n_zik.innertube.commands.readRating

@Composable
internal fun rememberRatingMenu(song: Song): MenuIcon? {
    if (!isYouTubeSyncVideoId(song.id)) return null
    val action = rememberYouTubeAction() ?: return null
    val scope = rememberCoroutineScope()
    var visible by remember(action, song.id) { mutableStateOf(false) }
    var busy by remember(action, song.id) { mutableStateOf(false) }
    var uncertain by remember(action, song.id) { mutableStateOf(false) }
    var selected by remember(action, song.id) { mutableStateOf<YouTubeRating?>(null) }
    fun refresh() {
        if (busy) return
        busy = true
        visible = true
        scope.launch {
            try {
                selected = withContext(NzikDispatchers.DATA) { action.readRating(song.id) }
                uncertain = false
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                Timber.tag("YouTubeRating").w("Unable to refresh video")
                uncertain = true
            } finally {
                busy = false
            }
        }
    }
    val title = stringResource(R.string.library_yt_rate) + " · " + action.channel
    DialogPresence(visible) {
        if (busy) InProgressDialog(total = 0, done = 0, text = title)
        else DialogActionList(
            title = title + "\n" + song.title,
            onDismiss = { visible = false },
            actions = if (uncertain) listOf(DialogButton(stringResource(R.string.library_yt_refresh), ::refresh))
            else YouTubeRating.entries.map { rating ->
                val label = when (rating) {
                    YouTubeRating.Like -> R.string.library_yt_like
                    YouTubeRating.Neutral -> R.string.library_yt_neutral
                    YouTubeRating.Dislike -> R.string.library_yt_dislike
                }
                DialogButton(stringResource(label), {
                    if (!busy && !uncertain && visible) {
                        busy = true
                        scope.launch {
                            try {
                                withContext(NzikDispatchers.DATA) { action.rateVideo(song.id, rating) }
                                Toaster.s(R.string.library_yt_updated)
                                visible = false
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                Timber.tag("YouTubeRating").w("Rating not confirmed")
                                uncertain = true
                                Toaster.e(R.string.library_yt_failed)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }, enabled = selected != rating)
            },
        )
    }
    return remember(action, song.id) {
        object : MenuIcon {
            override val iconId = R.drawable.logo_youtube
            @get:Composable
            override val menuIconTitle get() = stringResource(R.string.library_yt_rate)
            override fun onShortClick() = refresh()
        }
    }
}
