package app.n_zik.innertube.utils.conversions

import app.n_zik.innertube.models.common.Runs
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.MusicShelfRenderer

private val MusicShelfRenderer.Content.hasExplicitBadge: Boolean
    get() = musicResponsiveListItemRenderer?.badges?.any {
        it.musicInlineBadgeRenderer?.icon?.iconType == "MUSIC_EXPLICIT_BADGE"
    } == true

internal fun Innertube.SongItem.Companion.convert(content: MusicShelfRenderer.Content): Innertube.SongItem? {
    val (mainRuns, otherRuns) = content.runs

    val album: Innertube.Info<NavigationEndpoint.Endpoint.Browse>? = otherRuns
        .getOrNull(otherRuns.lastIndex - 1)
        ?.firstOrNull()
        ?.takeIf { run ->
            run
                .navigationEndpoint
                ?.browseEndpoint
                ?.type == "MUSIC_PAGE_TYPE_ALBUM"
        }
        ?.let { Innertube.Info(it.text, it.navigationEndpoint?.browseEndpoint) }

    return Innertube.SongItem(
        info = mainRuns
            .firstOrNull()
            ?.let { Innertube.Info(it.text, it.navigationEndpoint?.watchEndpoint) },
        authors = otherRuns
            .getOrNull(otherRuns.lastIndex - if (album == null) 1 else 2)
            ?.map { Innertube.Info(it.text, it.navigationEndpoint?.browseEndpoint) },
        album = album,
        durationText = otherRuns
            .lastOrNull()
            ?.firstOrNull()?.text,
        thumbnail = content
            .thumbnail,
        explicit = content.hasExplicitBadge
    ).takeIf { it.info?.endpoint?.videoId != null }
}

internal fun Innertube.VideoItem.Companion.convert(content: MusicShelfRenderer.Content): Innertube.VideoItem? {
    val (mainRuns, otherRuns) = content.runs

    val linkedAuthors = otherRuns.linkedAuthors()

    val duration = otherRuns.flatten()
        .find { it.text?.matches(Regex("\\d+:\\d+")) == true }
        ?.text

    val views = otherRuns.flatten()
        .find {
            val text = it.text ?: ""
            text.any { it.isDigit() } && !text.contains(":") && !text.matches(Regex("\\d{4}"))
        }?.text

    val fallbackAuthor = if (linkedAuthors.isEmpty()) {
        val nonDigitNonYear = otherRuns.flatten().filter { run ->
            val text = run.text ?: ""
            text.isNotBlank() && text != duration && text != views && !text.any { it.isDigit() }
        }
        // Take the last non-digit segment as the fallback author (skips leading type labels)
        nonDigitNonYear.lastOrNull()?.let { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, null) }
    } else null

    return Innertube.VideoItem(
        info = mainRuns
            .firstOrNull()
            ?.let { Innertube.Info(it.text, it.navigationEndpoint?.watchEndpoint) },
        authors = linkedAuthors.ifEmpty { fallbackAuthor?.let { listOf(it) } },
        viewsText = views,
        durationText = duration,
        thumbnail = content.thumbnail,
        explicit = content.hasExplicitBadge,
    ).takeIf { it.info?.endpoint?.videoId != null }
}

private val albumYearPattern = Regex("\\d{4}")

internal fun Innertube.AlbumItem.Companion.convert(content: MusicShelfRenderer.Content): Innertube.AlbumItem? {
    val (mainRuns, otherRuns) = content.runs

    val linkedAuthors = otherRuns.linkedAuthors()

    val year = otherRuns.asSequence().flatten()
        .find { it.text?.matches(albumYearPattern) == true }
        ?.text

    val fallbackAuthors: List<Innertube.Info<NavigationEndpoint.Endpoint.Browse>> = if (linkedAuthors.isEmpty()) {
        val nonDigitNonYear = otherRuns.flatten().filter { run ->
            val text = run.text ?: ""
            text.isNotBlank() && text != year && !text.any { it.isDigit() }
        }
        // Skip the first segment (likely type label like "Album", "Playlist") IF there are multiple
        if (nonDigitNonYear.size > 1) {
            nonDigitNonYear.drop(1).map { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, null) }
        } else {
            nonDigitNonYear.map { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, null) }
        }
    } else emptyList()

    val fallbackNames = if (fallbackAuthors.isEmpty()) emptySet() else fallbackAuthors.mapTo(hashSetOf()) { it.name }

    return Innertube.AlbumItem(
        info = Innertube.Info(
            name = mainRuns
                .firstOrNull()
                ?.text,
            endpoint = content
                .musicResponsiveListItemRenderer
                ?.navigationEndpoint
                ?.browseEndpoint
        ),
        authors = linkedAuthors.ifEmpty { fallbackAuthors.ifEmpty { null } },
        year = year,
        songCount = null,
        description = otherRuns.albumDescription(fallbackNames),
        thumbnail = content
            .thumbnail
    ).takeIf { it.info?.endpoint?.browseId != null }
}

internal fun List<List<Runs.Run>>.albumDescription(fallbackNames: Set<String?>): String? =
    asSequence().filter { runs ->
        runs.none { it.navigationEndpoint?.browseEndpoint != null } &&
            runs.singleOrNull()?.text?.matches(albumYearPattern) != true &&
            runs.any { it.text?.any(Char::isDigit) == true } &&
            (fallbackNames.isEmpty() || runs.none { it.text in fallbackNames })
    }.flatten().joinToString(" • ") { it.text.orEmpty() }.takeIf(String::isNotBlank)

internal fun Innertube.ArtistItem.Companion.convert(content: MusicShelfRenderer.Content): Innertube.ArtistItem? {
    val (mainRuns, otherRuns) = content.runs

    return Innertube.ArtistItem(
        info = Innertube.Info(
            name = mainRuns
                .firstOrNull()
                ?.text,
            endpoint = content
                .musicResponsiveListItemRenderer
                ?.navigationEndpoint
                ?.browseEndpoint
        ),
        subscribersCountText = null,
        songCount = null,
        description = otherRuns.filter { runs ->
            runs.any { it.text?.any { char -> char.isDigit() } == true }
        }.flatten().joinToString(" • ") { it.text ?: "" }.takeIf { it.isNotBlank() },
        thumbnail = content
            .thumbnail
    ).takeIf { it.info?.endpoint?.browseId != null }
}

internal fun Innertube.PlaylistItem.Companion.convert(content: MusicShelfRenderer.Content): Innertube.PlaylistItem? {
    val (mainRuns, otherRuns) = content.runs

    val linkedChannel = otherRuns.filter { runs ->
        runs.any { it.navigationEndpoint?.browseEndpoint != null }
    }.flatten().map { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, it.navigationEndpoint?.browseEndpoint) }.firstOrNull()

    val fallbackChannel = if (linkedChannel == null) {
        val nonDigit = otherRuns.flatten().filter { run ->
            val text = run.text ?: ""
            text.isNotBlank() && !text.any { it.isDigit() }
        }
        // Skip first label if multiple exist (to skip "Playlist", "Podcast" types)
        if (nonDigit.size > 1) {
            nonDigit.drop(1).firstOrNull()?.let { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, null) }
        } else {
            nonDigit.firstOrNull()?.let { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, null) }
        }
    } else null

    return Innertube.PlaylistItem(
        info = Innertube.Info(
            name = mainRuns
                .firstOrNull()
                ?.text,
            endpoint = content
                .musicResponsiveListItemRenderer
                ?.navigationEndpoint
                ?.browseEndpoint
        ),
        channel = linkedChannel ?: fallbackChannel,
        songCount = null,
        thumbnail = content
            .thumbnail,
        description = otherRuns.filter { runs ->
            val isChannel = runs.any { it.navigationEndpoint?.browseEndpoint != null }
            val isFallbackChannel = fallbackChannel != null && runs.any { it.text == fallbackChannel.name }
            val hasDigits = runs.any { it.text?.any { char -> char.isDigit() } == true }
            !isChannel && !isFallbackChannel && hasDigits
        }.flatten().joinToString(" • ") { it.text ?: "" }.takeIf { it.isNotBlank() },
        isEditable = false
    ).takeIf { it.info?.endpoint?.browseId != null }
}

private fun List<List<Runs.Run>>.linkedAuthors() =
    filter { runs ->
        runs.any { it.navigationEndpoint?.browseEndpoint != null }
    }.flatten().map { Innertube.Info<NavigationEndpoint.Endpoint.Browse>(it.text, it.navigationEndpoint?.browseEndpoint) }
