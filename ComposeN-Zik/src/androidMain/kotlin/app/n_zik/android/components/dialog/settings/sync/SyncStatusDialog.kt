package app.n_zik.android.components.dialog.settings.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.frame.ButtonRow
import app.n_zik.android.components.dialog.common.frame.DialogButton
import app.n_zik.android.components.dialog.common.frame.InteractiveDialog
import app.n_zik.android.ui.styling.colorPalette
import app.n_zik.android.ui.styling.typography
import app.n_zik.android.ui.styling.uiRoundnessShape
import app.n_zik.android.core.sync.SyncStatusDetail
import app.n_zik.android.core.sync.syncStatus

internal fun syncItemStateLabel(state: String): Int = when (state) {
    "syncing" -> R.string.sync_running_status
    "error" -> R.string.sync_failed
    "idle" -> R.string.sync_status_idle
    else -> R.string.common_unknown
}

object SyncStatusDialog : InteractiveDialog {
    override var isActive: Boolean by mutableStateOf(false)

    override val bodyPadding: PaddingValues get() = PaddingValues(0.dp)

    @get:Composable
    override val dialogTitle: String
        get() = stringResource(R.string.sync_status_detail)

    @Composable
    override fun DialogBody() {
        val status by syncStatus.collectAsStateWithLifecycle()
        var expandedItem by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }

        val statusItems = listOf(
            stringResource(R.string.sync_likes) to status.likedSongs,
            stringResource(R.string.sync_import_library_songs) to status.librarySongs,
            stringResource(R.string.sync_import_uploaded_songs) to status.uploadedSongs,
            stringResource(R.string.sync_albums) to status.likedAlbums,
            stringResource(R.string.sync_import_uploaded_albums) to status.uploadedAlbums,
            stringResource(R.string.sync_channels) to status.artists,
            stringResource(R.string.sync_imported_playlists_automatic_title) to status.playlists,
            stringResource(R.string.sync_import_episodes) to status.episodes,
            stringResource(R.string.sync_push_song_like) to status.pushLikedSongs,
            stringResource(R.string.sync_push_album_bookmark) to status.pushAlbumBookmarks,
            stringResource(R.string.sync_push_artist_follow) to status.pushArtistFollows,
            stringResource(R.string.sync_push_playlist) to status.pushPlaylists,
            stringResource(R.string.sync_push_episode) to status.pushEpisodes,
        )

        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()).padding(24.dp)
        ) {
            statusItems.forEach { (name, syncItemStatus) ->
                val isExpanded = expandedItem == name
                val detail = when (val result = syncItemStatus.detail) {
                    is SyncStatusDetail.Text -> stringResource(result.resource)
                    is SyncStatusDetail.Count -> pluralStringResource(result.resource, result.count, result.count)
                    is SyncStatusDetail.PushResult -> stringResource(R.string.sync_detail_push_result, result.succeeded, result.failed)
                    null -> null
                }
                val hasDetail = detail != null
                val stateLabel = stringResource(syncItemStateLabel(syncItemStatus.state))
                val rotation by androidx.compose.animation.core.animateFloatAsState(if (isExpanded) 180f else 0f)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(uiRoundnessShape())
                        .then(if (hasDetail) Modifier.clickable {
                            expandedItem = if (isExpanded) null else name
                        } else Modifier)
                        .semantics(mergeDescendants = true) { stateDescription = stateLabel }
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                    ) {
                        BasicText(
                            text = name,
                            style = typography().xs,
                            modifier = Modifier.weight(1f)
                        )
                        
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            val (iconRes, tintColor) = when (syncItemStatus.state) {
                                "syncing" -> R.drawable.sync to colorPalette().accent
                                "idle" -> R.drawable.checkmark to colorPalette().textDisabled
                                "error" -> R.drawable.close to colorPalette().red
                                else -> R.drawable.information to colorPalette().textDisabled
                            }
                            androidx.compose.material3.Icon(
                                painter = androidx.compose.ui.res.painterResource(iconRes),
                                contentDescription = null,
                                tint = tintColor,
                                modifier = Modifier.size(16.dp)
                            )
                            
                            if (hasDetail) {
                                androidx.compose.material3.Icon(
                                    painter = androidx.compose.ui.res.painterResource(R.drawable.chevron_down),
                                    contentDescription = null,
                                    tint = colorPalette().textDisabled,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                        .size(16.dp)
                                        .graphicsLayer { rotationZ = rotation }
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(visible = isExpanded && hasDetail) {
                        BasicText(
                            text = detail.orEmpty(),
                            style = typography().xxs.copy(color = if (syncItemStatus.state == "error") colorPalette().red else colorPalette().textDisabled),
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }
        }
    }

    @Composable
    override fun Buttons() = ButtonRow(
        buttons = listOf(
            DialogButton(
                text = stringResource(R.string.common_action_close),
                onClick = { hideDialog() },
                danger = true
            )
        )
    )
}
