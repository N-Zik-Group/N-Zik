package app.n_zik.android.components.ui.screens.home.feed.sections

import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.components.glass.actions.GlassSectionAction
import app.n_zik.android.components.glass.actions.GlassSectionActions
import app.n_zik.android.components.glass.actions.GlassTitleActionRow
import app.n_zik.android.components.navigation.header.sectionHeaderPadding
import app.n_zik.android.components.navigation.rail.LocalSideRailContentInsets
import app.n_zik.android.components.ui.icons.shuffleButtonIcon
import app.n_zik.android.components.ui.screens.home.feed.state.currentHomeAccountIdentity
import app.n_zik.android.core.profiles.getActiveProfile
import app.n_zik.android.core.runtime.appContext
import app.n_zik.android.core.settings.getEnum
import app.n_zik.android.core.settings.maxSongsInQueueKey
import app.n_zik.android.core.settings.parentalControlEnabledKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.rememberPreference
import app.n_zik.android.utils.toast.Toaster
import app.n_zik.android.enums.library.MaxSongs
import app.n_zik.android.playback.services.metadata.beginImmediateQueueSelection
import app.n_zik.android.playback.utils.Shuffler
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.player.forcePlayFromBeginning
import app.n_zik.android.utils.media.PlaybackSurface
import app.n_zik.android.utils.media.fromSurface
import app.n_zik.android.utils.media.isExplicit
import app.n_zik.android.utils.media.remoteHomeSection
import app.n_zik.android.utils.ui.semiBold

internal val homeSectionSpacing = 12.dp
internal val homeItemInset = 16.dp
internal val moodCardInset = 5.dp

internal typealias ShelfTracks = suspend () -> List<MediaItem>
@Composable
internal fun HomeSectionTitle(
    title: String,
    verticalPadding: Dp = 12.dp,
    sectionSpacing: Dp = homeSectionSpacing,
    onClick: (() -> Unit)? = null,
    settingsAction: Boolean = false,
    tracks: ShelfTracks? = null,
    historySection: String = remoteHomeSection(title),
) {
    val arrowScaleX = if (!settingsAction && LocalLayoutDirection.current == LayoutDirection.Rtl) -1f else 1f
    val actionLabel = if (settingsAction) stringResource(R.string.home_shortcuts_edit) else title
    val binder = LocalPlayerServiceBinder.current
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    val parental = if (binder != null) rememberPreference(parentalControlEnabledKey, false) else null
    fun start(shuffle: Boolean) {
        if (loading || binder == null || tracks == null) return
        val owner = currentHomeAccountIdentity()
        val profile = getActiveProfile(appContext())
        val player = binder.player
        val ownsSelection = beginImmediateQueueSelection(player, awaitingTracks = true)
        fun sameOwner() = binder.player === player && owner == currentHomeAccountIdentity() &&
            profile == getActiveProfile(appContext())
        fun current() = ownsSelection() && sameOwner()
        loading = true
        scope.launch {
            try {
                val songs = withContext(NzikDispatchers.DATA) { tracks() }
                if (!current()) return@launch
                val playable = songs.filterNot { parental?.value == true && it.isExplicit }
                    .map { it.fromSurface(PlaybackSurface.Home, historySection) }
                if (playable.isEmpty()) Toaster.e(R.string.player_no_song_found)
                else if (shuffle) Shuffler.playOwned(binder, playable, ownsSelection, ::sameOwner)
                else {
                    binder.stopRadio()
                    binder.player.forcePlayFromBeginning(playable.take(homeQueueLimit()))
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("HomePlayback").w("Shelf failed: %s", error.javaClass.simpleName)
                if (current()) Toaster.e(R.string.common_load_failed)
            } finally {
                loading = false
            }
        }
    }
    GlassTitleActionRow(
        modifier = Modifier.fillMaxWidth().padding(top = sectionSpacing)
            .padding(LocalSideRailContentInsets.current.asPaddingValues()),
        verticalPadding = verticalPadding,
        hasTrailingActions = tracks != null || onClick != null,
        contentPadding = sectionHeaderPadding(verticalPadding),
        onClick = onClick,
    ) {
        Text(
            text = title,
            style = TextStyle(
                fontSize = typography().l.semiBold.fontSize,
                fontWeight = typography().l.semiBold.fontWeight,
                color = colorPalette().text,
                textAlign = TextAlign.Start,
            ),
            modifier = Modifier.weight(1f),
        )
        val tint = colorPalette().text
        val shuffleLabel = stringResource(R.string.home_action_shuffle)
        val playLabel = stringResource(R.string.home_action_play_all)
        val shuffleIcon = shuffleButtonIcon()
        GlassSectionActions(actions = buildList {
            if (tracks != null) {
                add(GlassSectionAction(R.drawable.play, playLabel, nativeColor = tint,
                    enabled = !loading, loading = loading, onClick = { start(false) }))
                add(GlassSectionAction(shuffleIcon, shuffleLabel, nativeColor = tint,
                    enabled = !loading, onClick = { start(true) }))
            }
            if (onClick != null) add(GlassSectionAction(
                icon = if (settingsAction) R.drawable.settings else R.drawable.arrow_forward,
                contentDescription = actionLabel,
                iconModifier = Modifier.scale(scaleX = arrowScaleX, scaleY = 1f),
                nativeColor = tint,
                separateBefore = tracks != null,
                onClick = onClick,
            ))
        })
    }
}

internal fun homeQueueLimit() = appContext().preferences.getEnum(maxSongsInQueueKey, MaxSongs.Unlimited).toInt()
