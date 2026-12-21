package app.n_zik.android.playback.services.automotive.session.library

import android.content.Context
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import kotlinx.coroutines.withContext
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.browse.handlers.autoHomeTabIds
import app.n_zik.android.playback.services.automotive.browse.AutoBrowseTree
import app.n_zik.android.playback.services.automotive.browse.playlist.isAutoSavedPlaylistParent
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants.ID_QUICK_PICKS
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.core.coroutines.NzikDispatchers

internal fun publishAutoSavedPlaylistChildren(
    session: MediaLibrarySession,
    profile: String,
    context: Context,
    autoBrowseTree: AutoBrowseTree,
    browsedParents: MutableMap<String, Int>,
) {
    if (getActiveProfile(context) != profile) return
    autoBrowseTree.invalidateSavedPlaylistContent()
    val playlistParents = synchronized(browsedParents) {
        browsedParents.keys.filter { parent ->
            isAutoSavedPlaylistParent(AutoMediaIdContract.parsePage(parent)?.parentId ?: parent)
        }.onEach { browsedParents[it] = Int.MAX_VALUE }
    }
    playlistParents.forEach { session.notifyChildrenChanged(it, Int.MAX_VALUE, null) }
}

internal suspend fun publishChangedAutoArtwork(
    session: MediaLibrarySession,
    context: Context,
    autoBrowseTree: AutoBrowseTree,
) {
    val profile = getActiveProfile(context)
    val changes = withContext(NzikDispatchers.DATA) { autoBrowseTree.refreshChangedArtwork() }
    if (getActiveProfile(context) != profile) return
    changes.forEach { change ->
        val browser = change.browser as? MediaSession.ControllerInfo ?: return@forEach
        session.notifyChildrenChanged(browser, change.parentId, change.itemCount, null)
    }
}

internal fun publishAutoKnownChildren(
    session: MediaLibrarySession,
    context: Context,
    parents: MutableMap<String, Int>,
    online: Boolean,
    accessChanged: Boolean,
) {
    if (accessChanged || PlayerServiceModern.ROOT in parents) {
        parents[PlayerServiceModern.ROOT] = autoHomeTabIds(context).size
    }
    // Physical disconnection still allows local Home sections.
    val homeAvailable = online || !OfflineMode.enabled(context)
    parents.replaceAll { parent, count ->
        val actualParent = AutoMediaIdContract.parsePage(parent)?.parentId ?: parent
        if (actualParent == ID_QUICK_PICKS) {
            if (homeAvailable) Int.MAX_VALUE else 0
        } else count
    }
    parents.forEach { (parent, count) -> session.notifyChildrenChanged(parent, count, null) }
}
