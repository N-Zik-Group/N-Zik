package app.n_zik.android.feature.library.artists.menu

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.R
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.sync.showFavoriteChange
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.models.Artist
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber

@Composable
internal fun artistMenuFavoriteClick(
    artist: Artist,
    profile: String,
    allowDislike: Boolean,
    insertIfMissing: Boolean,
): () -> Unit {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    return favoriteClick@{
        val owner = ProfileWorkOwner.capture(context)?.takeIf { it.id == profile } ?: return@favoriteClick
        scope.launch {
            try {
                val change = Database.awaitWriteBatch {
                    if (ProfileWorkOwner.isBound(context, owner)) {
                        changeArtistMenuFavorite(artist, allowDislike, insertIfMissing)
                    } else null
                }
                if (ProfileWorkOwner.isBound(context, owner)) {
                    if (change == null) Toaster.e(R.string.library_collection_favorites_update_failed)
                    else showFavoriteChange(change.first, change.second, artist.cleanName())
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ArtistMenu").e(error, "Unable to update artist favorite")
                if (ProfileWorkOwner.isBound(context, owner)) Toaster.e(R.string.library_collection_favorites_update_failed)
            }
        }
    }
}

/** Reads both states in the same transaction as the user's toggle, including consecutive taps. */
internal suspend fun changeArtistMenuFavorite(
    artist: Artist,
    allowDislike: Boolean,
    insertIfMissing: Boolean,
): Pair<Boolean?, Boolean?>? {
    var change: Pair<Boolean?, Boolean?>? = null
    Database.transaction {
        if (insertIfMissing) artistTable.insertIgnore(artist)
        val previous = artistTable.likeState(artist.id).first()
        val updated = if (allowDislike) artistTable.rotateLikeState(artist.id) else artistTable.toggleBookmark(artist.id)
        if (updated > 0) change = previous to artistTable.likeState(artist.id).first()
    }
    return change
}
