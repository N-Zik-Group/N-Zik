package app.n_zik.android.design.menu.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.EXPLICIT_PREFIX
import app.n_zik.android.data.metadata.hasExplicitPrefix
import app.n_zik.android.feature.listentogether.session.playback.listenTogetherGuestLock
import app.n_zik.android.models.Song
import app.n_zik.android.core.coroutines.NzikDispatchers

internal fun MenuIcon.withMenuClick(
    enabledWhen: () -> Boolean = { true },
    onClick: () -> Unit,
): MenuIcon = object : MenuIcon by this {
    override val isEnabled: Boolean get() = this@withMenuClick.isEnabled && enabledWhen()

    override fun onShortClick() {
        if (enabledWhen()) onClick()
    }

    @Composable
    override fun ListMenuItem() = super<MenuIcon>.ListMenuItem()

    @Composable
    override fun GridMenuItem() = super<MenuIcon>.GridMenuItem()
}

internal fun MenuIcon.withMenuGuestLock(
    enabled: Boolean = true,
    onClick: () -> Unit = this::onShortClick,
): MenuIcon = withMenuClick(enabledWhen = { enabled && !listenTogetherGuestLock.value }, onClick = onClick)

internal fun menuAllowsTrack(title: String, parentalControlEnabled: Boolean): Boolean =
    !parentalControlEnabled || (!title.hasExplicitPrefix() && !title.startsWith(EXPLICIT_PREFIX, ignoreCase = true))

internal fun collectionMenuPickerSongs(
    completeOrStored: List<Song>?,
    partial: List<Song>?,
    parentalControlEnabled: Boolean,
): List<Song> = completeOrStored.orEmpty().ifEmpty { partial.orEmpty() }
    .filter { menuAllowsTrack(it.title, parentalControlEnabled) }

/** Observes song metadata even when the provider collection has never been saved locally. */
@Composable
internal fun rememberMenuSongs(
    fetched: List<Song>?,
    parentalControlEnabled: Boolean = false,
): State<List<Song>?> {
    val saved by rememberMenuSongMetadata(fetched)
    return rememberUpdatedState(resolveMenuSongs(fetched, saved, parentalControlEnabled))
}

@Composable
internal fun rememberMenuSongMetadata(fetched: List<Song>?): State<List<Song>?> {
    val ids = remember(fetched) { fetched.orEmpty().map(Song::id).distinct() }
    return key(ids) {
        remember(ids) { menuSongRows(ids, Database.songTable::findByIds) }
            .collectAsStateWithLifecycle<List<Song>?>(null, context = NzikDispatchers.DATA)
    }
}

internal fun resolveMenuSongs(
    fetched: List<Song>?,
    saved: List<Song>?,
    parentalControlEnabled: Boolean,
): List<Song>? {
    if (!parentalControlEnabled) return overlayMenuSongs(fetched, saved.orEmpty())
    if (saved == null && !fetched.isNullOrEmpty()) return null
    return overlayMenuSongs(fetched, saved.orEmpty())
        ?.filter { menuAllowsTrack(it.title, parentalControlEnabled = true) }
}

/** Batches long provider queues below SQLite's bind limit without one subscription per song. */
internal fun menuSongRows(
    ids: List<String>,
    query: (List<String>) -> Flow<List<Song>>
): Flow<List<Song>> {
    val batches = ids.distinct().chunked(900).map(query)
    return when (batches.size) {
        0 -> flowOf(emptyList())
        1 -> batches.first()
        else -> combine(batches) { it.flatMap { rows -> rows } }
    }
}
