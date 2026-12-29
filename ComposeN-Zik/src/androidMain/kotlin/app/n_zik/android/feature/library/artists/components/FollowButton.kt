package app.n_zik.android.feature.library.artists.components

import java.util.concurrent.atomic.AtomicBoolean
import android.content.Context
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.settings.excludeDislikedArtistsKey
import app.n_zik.android.data.settings.options.DislikeMode
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.syncPushArtistFollowKey
import app.n_zik.android.data.sync.getSyncDirection
import app.n_zik.android.data.sync.isYouTubeSyncEnabled
import app.n_zik.android.data.sync.showFavoriteChange
import app.n_zik.android.design.glass.actions.GlassActionCellHeight
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.controls.LiquidButton
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.effectiveSurfaceColor
import app.n_zik.android.design.glass.material.surfaces.glassAreaContour
import app.n_zik.android.design.glass.material.surfaces.glassFilmColor
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.forArea
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.design.toolbar.toolbarInformation
import app.n_zik.android.models.Artist
import app.n_zik.innertube.YtMusic

class FollowButton private constructor(
    private val localOnly: Boolean,
    private val enabled: Boolean,
    private val pending: AtomicBoolean,
    private val getArtist: () -> Artist
): Button, Descriptive {

    companion object {
        @Composable
        operator fun invoke(
            localOnly: Boolean = false,
            enabled: Boolean = true,
            getArtist: () -> Artist,
        ): FollowButton {
            val pending = remember(getArtist().id) { AtomicBoolean(false) }
            return FollowButton(localOnly, enabled, pending, getArtist)
        }
    }

    override val messageId: Int = R.string.artist_action_follow

    override fun onShortClick() {
        if (!enabled) return
        val app = appContext()
        val artist = getArtist()
        val currentState = artist.followState()
        val showDisliked = app.preferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)
            ?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() }?.isEnabled ?: true
        val newState = nextFollowState(currentState, showDisliked)

        val subscriptionChange = artistFollowSubscriptionChange(currentState, newState)
        fun canPush() = canSyncFollow(app, subscriptionChange)

        if (canPush() && !isNetworkConnected(app)) {
            Toaster.noInternet()
            return
        }
        if (!pending.compareAndSet(false, true)) return
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
            val updated = storeFollowChange(artist, showDisliked)
            if (updated == 0) {
                Toaster.e(R.string.library_collection_favorites_update_failed)
                return@launch
            }
            publishFollowChange(app, artist, canPush(), subscriptionChange, currentState, newState)
        }.invokeOnCompletion { pending.set(false) }
    }

    private fun Artist.followState(): Boolean? = when {
        dislikedAt != null -> false
        bookmarkedAt != null -> true
        else -> null
    }

    private fun nextFollowState(currentState: Boolean?, showDisliked: Boolean): Boolean? =
        if (showDisliked) {
            when (currentState) {
                true -> false
                false -> null
                null -> true
            }
        } else if (currentState == true) null else true

    private fun canSyncFollow(app: Context, subscriptionChange: Boolean?): Boolean =
        !localOnly && subscriptionChange != null && isYouTubeSyncEnabled() &&
            app.preferences.getBoolean(syncPushArtistFollowKey, false) &&
            getSyncDirection() != SyncDirection.YT_TO_APP

    private suspend fun storeFollowChange(artist: Artist, showDisliked: Boolean): Int = try {
        Database.awaitWriteBatch {
            val existing = artistTable.findByIdDirect(artist.id) ?: return@awaitWriteBatch 0
            if (!existing.hasSameFollowState(artist)) return@awaitWriteBatch 0
            if (showDisliked) artistTable.rotateLikeState(artist.id)
            else artistTable.toggleBookmark(artist.id)
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("FollowButton").w(error, "Unable to update the artist follow state")
        0
    }

    private suspend fun publishFollowChange(
        app: Context,
        artist: Artist,
        push: Boolean,
        subscriptionChange: Boolean?,
        currentState: Boolean?,
        newState: Boolean?,
    ) {
        val pushOffline = push && !isNetworkConnected(app)
        val error = if (push && !pushOffline) {
            val remote = if (subscriptionChange == true) YtMusic.subscribeChannel(artist.id)
                else YtMusic.unsubscribeChannel(artist.id)
            remote.exceptionOrNull()
        } else null
        if (error is CancellationException) throw error
        if (error != null || pushOffline) {
            Toaster.w(R.string.library_collection_favorites_sync_failed)
        } else {
            showFavoriteChange(currentState, newState, artist.name)
        }
    }

    @Composable
    override fun ToolBarButton() {
        val artistId = getArtist().id
        val likeState by remember(artistId) {
            Database.artistTable
                    .likeState(artistId)
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)
        ArtistFollowButton(likeState, onClick = ::onShortClick, enabled = enabled)
    }
}

private fun Artist.hasSameFollowState(other: Artist): Boolean {
    val isBookmarked = bookmarkedAt != null
    val isDisliked = dislikedAt != null
    return isBookmarked == (other.bookmarkedAt != null) && isDisliked == (other.dislikedAt != null)
}

internal fun artistFollowSubscriptionChange(previous: Boolean?, next: Boolean?): Boolean? =
    (next == true).takeIf { it != (previous == true) }

/** Presentation is separate from following/syncing so palette updates stay reactive. */
@Composable
@OptIn(ExperimentalFoundationApi::class)
internal fun ArtistFollowButton(
    likeState: Boolean?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(),
    enabled: Boolean = true,
) {
        val colorPalette = colorPalette()
        val unfollowedBackground = surfaceColor(colorPalette.background2)

        val buttonProps: Triple<Int, Color, Color> = run {
            val text = when(likeState) {
                true -> R.string.artist_following_status
                false -> R.string.library_disliked_title
                null -> R.string.artist_action_follow
            }
            val background = when(likeState) {
                true -> colorPalette.accent
                false -> colorPalette.red
                null -> unfollowedBackground
            }
            val foreground = when(likeState) {
                true -> colorPalette.onAccent
                false -> colorPalette.onAccent
                null -> colorPalette.text
            }

            Triple(text, background, foreground)
        }

        val shape = uiRoundnessShape()
        val label = stringResource(buttonProps.first)
        val holdAction = toolbarInformation(label)
        val material = settings.usesGlassMaterial(GlassArea.ActionButtons)
        val height = GlassActionCellHeight
        val bounds = modifier.requiredSize(100.dp, height)
        if (material) {
            val background = colorPalette.background0
            val drawBackground: DrawScope.() -> Unit = remember(background) { { drawRect(background) } }
            val backdrop = rememberCanvasBackdrop(drawBackground)
            val foreground = glassPaneForeground(buttonProps.third, effectiveSurfaceColor(background,
                glassFilmColor(settings.forArea(GlassArea.ActionButtons), buttonProps.second, menu = false)),
                TextContrast, glassSurfaceDarkness(settings))
            LiquidButton(
                onClick = onClick,
                backdrop = backdrop,
                modifier = bounds,
                onLongClick = holdAction,
                onLongClickLabel = label,
                settings = settings.forArea(GlassArea.ActionButtons),
                enabled = enabled,
                filmColor = buttonProps.second,
                contentHeight = height,
                contentPadding = 0.dp,
                shape = shape,
            ) {
                BasicText(label, style = typography().s.copy(
                    color = if (enabled) foreground else colorPalette.textDisabled,
                ))
            }
            return
        }
        Box(
            modifier = bounds
                               .clip(shape)
                               .background(buttonProps.second)
                               .glassAreaContour(settings, GlassArea.ActionButtons, shape)
                               .combinedClickable(enabled = enabled, onClick = onClick,
                                   onLongClick = holdAction, onLongClickLabel = label),
            contentAlignment = Alignment.Center
        ) {
            BasicText(
                text = label,
                style = typography().s.copy(color = if (enabled) buttonProps.third else colorPalette.textDisabled),
            )
        }
}
