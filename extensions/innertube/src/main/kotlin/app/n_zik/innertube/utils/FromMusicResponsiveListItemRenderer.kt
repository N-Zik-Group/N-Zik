package app.n_zik.innertube.utils

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.renderers.MusicResponsiveListItemRenderer
import app.n_zik.innertube.utils.conversions.convert

fun Innertube.SongItem.Companion.from(renderer: MusicResponsiveListItemRenderer): Innertube.SongItem? =
    convert(renderer)
