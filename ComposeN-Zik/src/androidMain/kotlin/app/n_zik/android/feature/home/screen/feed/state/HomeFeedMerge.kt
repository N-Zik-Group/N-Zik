package app.n_zik.android.feature.home.screen.feed.state

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.discovery.HomePage

internal fun Innertube.Item.shelfKey(): String? = when (this) {
    is Innertube.SongItem -> info?.endpoint?.videoId
    is Innertube.VideoItem -> info?.endpoint?.videoId
    is Innertube.AlbumItem -> info?.endpoint?.browseId
    is Innertube.ArtistItem -> info?.endpoint?.browseId
    is Innertube.PlaylistItem -> info?.endpoint?.browseId
}

/** Preserve shelf order and merge overlapping responses from retries by item identity. */
internal fun mergeHomeFeed(previous: HomePage?, update: HomePage): HomePage {
    val sections = previous?.sections.orEmpty().toMutableList()
    val firstByTitle = mutableMapOf<String, Int>()
    sections.forEachIndexed { index, section -> firstByTitle.putIfAbsent(section.title, index) }
    val merged = mutableMapOf<Int, MutableMap<String, Innertube.Item>>()
    for (incoming in update.sections) {
        if (incoming.title.contains("Quick picks", ignoreCase = true)) continue
        val index = firstByTitle[incoming.title]
        if (index == null) {
            firstByTitle[incoming.title] = sections.size
            sections.add(incoming)
        } else {
            // Untouched shelves keep their original nulls and duplicates.
            val items =
                merged.getOrPut(index) {
                    linkedMapOf<String, Innertube.Item>().apply { appendShelfItems(sections[index]) }
                }
            items.appendShelfItems(incoming)
        }
    }
    merged.forEach { (index, items) ->
        sections[index] = sections[index].copy(items = items.values.toList())
    }
    return HomePage(
        sections = sections,
        chips = (previous?.chips.orEmpty() + update.chips.orEmpty()).distinctBy { it.title },
        isComplete = update.isComplete,
    )
}

private fun MutableMap<String, Innertube.Item>.appendShelfItems(section: HomePage.Section) {
    for (item in section.items) {
        if (item != null && !item.shelfKey().isNullOrBlank()) putIfAbsent(item.key, item)
    }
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
