package app.n_zik.android.feature.player.components.lyrics.overlay

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.MediaMetadata
import app.n_zik.android.R
import app.n_zik.android.feature.lyrics.menu.LyricsSettingsMenu
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.lyrics.options.LyricsType
import app.n_zik.android.models.Lyrics

@Composable
internal fun BoxScope.LyricsOverlaySettings(
    menuState: MenuState,
    ownedMenu: MutableState<MenuState.Entry?>,
    showLyricsThumbnail: Boolean,
    isOnCover: () -> Boolean,
    autoScrollEnabled: Boolean,
    onRecenter: () -> Unit,
    isLandscape: Boolean,
    translateEnabled: MutableState<Boolean>,
    getLyrics: () -> Lyrics?,
    mediaMetadataProvider: () -> MediaMetadata,
    onShowLyricsSizeDialog: () -> Unit,
    onEditLyrics: () -> Unit,
    onCopyLyrics: () -> Unit,
    onRefetchLyrics: () -> Unit,
    onPickFromLrcLib: @Composable () -> Unit,
    onShowProviders: () -> Unit,
    onShowOffsetDialog: () -> Unit,
) {
    val context = LocalContext.current
    LyricsOverlayControls(
        showLyricsThumbnail = showLyricsThumbnail,
        autoScrollEnabled = autoScrollEnabled,
        onRecenter = onRecenter,
    ) {
        menuState.display {
            LyricsSettingsMenu(
                isLandscape = isLandscape,
                isOnCover = isOnCover,
                translateEnabled = translateEnabled,
                canRefetchLyrics = { getLyrics()?.isEdited == false },
                actualLyricsType = {
                    getLyrics()?.type?.let { typeString ->
                        LyricsType.entries.find { it.name == typeString }
                    }
                },
                onShowLyricsSizeDialog = onShowLyricsSizeDialog,
                onEditLyrics = onEditLyrics,
                canCopyLyrics = { !getLyrics()?.data.isNullOrBlank() },
                onCopyLyrics = onCopyLyrics,
                onSearchLyricsOnline = searchOnline@{
                    if (OfflineMode.enabled(context)) return@searchOnline
                    val mediaMetadata = mediaMetadataProvider()
                    try {
                        val title = cleanPrefix(mediaMetadata.title?.toString() ?: "").let { if (it == "null") "" else it }
                        val artist = mediaMetadata.artist?.toString()?.takeUnless { it == "null" }.orEmpty()
                        context.startActivity(Intent(Intent.ACTION_WEB_SEARCH).apply {
                            putExtra(SearchManager.QUERY, "$title $artist lyrics")
                        })
                        menuState.hide()
                    } catch (_: ActivityNotFoundException) {
                        Toaster.e(R.string.lyrics_browser_application_unavailable_message)
                    }
                },
                onFetchLyricsAgain = refetch@{
                    if (OfflineMode.enabled(context) || getLyrics()?.isEdited != false) return@refetch
                    onRefetchLyrics()
                },
                onPickFromLrcLib = {
                    menuState.display { onPickFromLrcLib() }
                },
                onShowProviders = onShowProviders,
                onShowOffsetDialog = onShowOffsetDialog,
            ).MenuComponent()
        }
        ownedMenu.value = menuState.presentationState.second
    }
}
