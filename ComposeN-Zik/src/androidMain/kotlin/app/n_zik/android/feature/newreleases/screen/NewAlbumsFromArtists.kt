package app.n_zik.android.feature.newreleases.screen

import android.annotation.SuppressLint
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.distinctUntilChanged

import app.n_zik.android.R
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.database.Database
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.discoverPageNewAlbums

@ExperimentalTextApi
@UnstableApi
@SuppressLint("SuspiciousIndentation")
@ExperimentalFoundationApi
@ExperimentalAnimationApi
@Composable
fun NewAlbumsFromArtists(
    navController: NavController
) {
    NewReleaseAlbumGrid(
        navController = navController,
        tag = "newreleases/albumsFromArtists/pageResult",
        title = R.string.recommendations_followed_artists_new_albums_title,
        followedOnly = true,
        fetch = { Innertube.discoverPageNewAlbums() },
    ) { page ->
        val artists by remember {
            Database.artistTable.sortFollowingByName().distinctUntilChanged()
        }.collectAsStateWithLifecycle(null, context = NzikDispatchers.DATA)

        val resolvedArtists = artists
        remember(page, resolvedArtists) {
            if (page == null || resolvedArtists == null) return@remember null
            val followedNames = resolvedArtists.mapTo(HashSet()) { it.name }
            page.newReleaseAlbums.filter { album ->
                album.authors?.firstOrNull()?.name?.let(followedNames::contains) == true
            }.distinctBy { it.key }
        }
    }
}
