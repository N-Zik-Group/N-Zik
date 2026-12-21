package app.n_zik.innertube.utils

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicShelfRenderer
import app.n_zik.innertube.utils.conversions.convert

fun Innertube.SongItem.Companion.from(content: MusicShelfRenderer.Content): Innertube.SongItem? =
    convert(content)

fun Innertube.VideoItem.Companion.from(content: MusicShelfRenderer.Content): Innertube.VideoItem? =
    convert(content)

fun Innertube.AlbumItem.Companion.from(content: MusicShelfRenderer.Content): Innertube.AlbumItem? =
    convert(content)

fun Innertube.ArtistItem.Companion.from(content: MusicShelfRenderer.Content): Innertube.ArtistItem? =
    convert(content)

fun Innertube.PlaylistItem.Companion.from(content: MusicShelfRenderer.Content): Innertube.PlaylistItem? =
    convert(content)
