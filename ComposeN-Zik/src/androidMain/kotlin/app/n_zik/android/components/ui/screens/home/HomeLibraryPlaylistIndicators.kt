@file:JvmName("HomeLibraryKt")
@file:JvmMultifileClass

@file:Suppress("OPT_IN_USAGE", "OPT_IN_USAGE_ERROR")
package app.n_zik.android.components.ui.screens.home

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics

import app.n_zik.android.R
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.ui.components.themed.HeaderInfo

internal fun Modifier.playlistSelectionSemantics(isSelected: Boolean?): Modifier =
    if (isSelected == null) this else semantics { selected = isSelected }

@Composable
internal fun HomeLibraryPlaylistCount(displayedGrid: List<PlaylistPreview>?) {
    if (displayedGrid != null) HeaderInfo(displayedGrid.size.toString(), R.drawable.playlist)
}
