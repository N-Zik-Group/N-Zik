package app.n_zik.android.components.artist

import app.n_zik.android.core.sync.showFavoriteChange
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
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
import app.n_zik.android.enums.DislikeMode
import app.n_zik.android.enums.SyncDirection
import app.n_zik.android.models.Artist
import app.n_zik.android.ui.components.tab.toolbar.Button
import app.n_zik.android.ui.components.tab.toolbar.Descriptive
import app.n_zik.android.utils.excludeDislikedArtistsKey
import app.n_zik.android.utils.getSyncDirection
import app.n_zik.android.utils.isNetworkConnected
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.syncPushArtistFollowKey
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.components.ui.toolbarInformation
import app.n_zik.android.R
import app.n_zik.android.appContext
import app.n_zik.android.colorPalette
import app.n_zik.android.surfaceColor
import app.n_zik.android.components.glass.GlassActionCellHeight
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.LiquidButton
import app.n_zik.android.components.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.components.glass.forArea
import app.n_zik.android.components.glass.glassAreaContour
import app.n_zik.android.components.glass.rememberGlassSettings
import app.n_zik.android.components.glass.usesGlassMaterial
import app.n_zik.android.components.glass.effectiveSurfaceColor
import app.n_zik.android.components.glass.glassFilmColor
import app.n_zik.android.components.glass.glassPaneForeground
import app.n_zik.android.components.glass.glassSurfaceDarkness
import app.n_zik.android.components.glass.TextContrast
import app.n_zik.android.components.settings.accounts.isYouTubeSyncEnabled
import app.n_zik.android.core.database.Database
import app.n_zik.android.typography
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.innertube.YtMusic
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import timber.log.Timber

/** Local and online artist action bars share the same visible footprint. */
const val ArtistToolbarActionCount = 4

class FollowButton private constructor(
    private val localOnly: Boolean,
    private val enabled: Boolean,
    private val getArtist: () -> Artist
): Button, Descriptive {

    companion object {
        @Composable
        operator fun invoke(
            localOnly: Boolean = false,
            enabled: Boolean = true,
            getArtist: () -> Artist,
        ): FollowButton = FollowButton(localOnly, enabled, getArtist)
    }

    override val messageId: Int = R.string.artist_action_follow

    override fun onShortClick() {
        if (!enabled) return
        if (!localOnly && isYouTubeSyncEnabled() && !isNetworkConnected(appContext())){
            Toaster.noInternet()
        } else {
            val artist = getArtist()
            val currentState = artist.let {
                when {
                    it.dislikedAt != null -> false // disliked
                    it.bookmarkedAt != null -> true // followed
                    else -> null // neutral
                }
            }

            val showDisliked = appContext().preferences.getString(excludeDislikedArtistsKey, DislikeMode.Enabled.name)?.let { runCatching { DislikeMode.valueOf(it) }.getOrNull() }?.isEnabled ?: true

            val newState = if (showDisliked) {
                when(currentState) {
                    true -> false // followed → disliked
                    false -> null // disliked → neutral
                    null -> true  // neutral → followed
                }
            } else {
                when(currentState) {
                    true -> null  // followed → neutral
                    false -> true // disliked → followed
                    null -> true  // neutral → followed
                }
            }
            NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                val updated = try {
                    Database.awaitWriteBatch {
                        if (showDisliked) artistTable.rotateLikeState(artist.id)
                        else artistTable.toggleBookmark(artist.id)
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    Timber.w(error, "Unable to update the artist follow state")
                    0
                }
                if (updated == 0) {
                    Toaster.e(R.string.library_collection_favorites_update_failed)
                    return@launch
                }
                val canPush = !localOnly && newState != false && isYouTubeSyncEnabled() &&
                    appContext().preferences.getBoolean(syncPushArtistFollowKey, false) &&
                    getSyncDirection() != SyncDirection.YT_TO_APP
                val pushOffline = canPush && !isNetworkConnected(appContext())
                val error = if (canPush && !pushOffline) {
                    val remote = if (newState == null) YtMusic.unsubscribeChannel(artist.id)
                        else YtMusic.subscribeChannel(artist.id)
                    remote.exceptionOrNull()
                } else null
                if (error is CancellationException) throw error
                if (error != null || pushOffline) {
                    Toaster.w(R.string.library_collection_favorites_sync_failed)
                } else {
                    showFavoriteChange(currentState, newState, artist.name)
                }
            }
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




