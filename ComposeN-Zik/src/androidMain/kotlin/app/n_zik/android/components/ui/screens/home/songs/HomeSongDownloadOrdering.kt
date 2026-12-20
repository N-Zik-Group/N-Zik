package app.n_zik.android.components.ui.screens.home.songs

import app.n_zik.android.models.Song
import app.n_zik.android.enums.SortOrder

internal fun homeSongsByDownload(songs: List<Song>, sortOrder: SortOrder, downloadedIds: Set<String>): List<Song> =
    if (sortOrder == SortOrder.Ascending) songs.sortedByDescending { it.id in downloadedIds }
    else songs.sortedBy { it.id in downloadedIds }
