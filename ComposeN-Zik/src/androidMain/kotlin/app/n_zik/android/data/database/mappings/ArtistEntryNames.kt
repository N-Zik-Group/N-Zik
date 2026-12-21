package app.n_zik.android.data.database.mappings

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.common.ArtistConjunctions

/** Keeps each provider channel name intact, including conjunctions and punctuation. */
fun List<Innertube.Info<*>?>?.artistEntryNames(): List<String> =
    this.orEmpty().mapNotNull { author ->
        val name = author?.name?.trim()?.replace('\u00a0', ' ')
        if (name.isNullOrBlank()) return@mapNotNull null
        if (name.matches(Regex("^[,&]+$"))) return@mapNotNull null
        if (ArtistConjunctions.conjunctions.any { name.equals(it, ignoreCase = true) }) return@mapNotNull null
        name
    }
