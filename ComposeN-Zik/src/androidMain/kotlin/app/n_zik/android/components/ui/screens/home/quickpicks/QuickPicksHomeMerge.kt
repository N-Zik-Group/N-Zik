package app.n_zik.android.components.ui.screens.home.quickpicks

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.HomePage

internal fun Innertube.Item.shelfKey(): String? = when (this) {
    is Innertube.SongItem -> info?.endpoint?.videoId
    is Innertube.VideoItem -> info?.endpoint?.videoId
    is Innertube.AlbumItem -> info?.endpoint?.browseId
    is Innertube.ArtistItem -> info?.endpoint?.browseId
    is Innertube.PlaylistItem -> info?.endpoint?.browseId
}

/** Preserve shelf order and merge overlapping responses from retries by item identity. */
internal fun mergeQuickPicksHome(previous: HomePage?, update: HomePage): HomePage {
    val sections = previous?.sections.orEmpty().toMutableList()
    for (incoming in update.sections) {
        if (incoming.title.contains("Quick picks", ignoreCase = true)) continue
        val index = sections.indexOfFirst { it.title == incoming.title }
        if (index < 0) {
            sections.add(incoming)
        } else {
            val current = sections[index]
            sections[index] = current.copy(
                items = (current.items + incoming.items).filterNotNull()
                    .filter { !it.shelfKey().isNullOrBlank() }.distinctBy { it.key },
            )
        }
    }
    return HomePage(
        sections = sections,
        chips = (previous?.chips.orEmpty() + update.chips.orEmpty()).distinctBy { it.title },
        isComplete = update.isComplete,
    )
}

/** A shorter retry must not remove songs received earlier in the same Home load. */
internal fun mergePersonalizedPicks(
    previous: List<Innertube.SongItem>,
    update: HomePage,
): List<Innertube.SongItem> {
    val songs = previous.associateByTo(linkedMapOf()) { it.key }
    for (section in update.sections) {
        if (!section.title.contains("Quick picks", ignoreCase = true)) continue
        for (item in section.items) {
            if (item is Innertube.SongItem && !item.shelfKey().isNullOrBlank()) {
                songs[item.key] = item
            }
        }
    }
    return songs.values.toList()
}
