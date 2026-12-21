package app.n_zik.android.feature.home.screen.playback

/** forcePlay already installed this occurrence. Keep the order of the rest of the visible shelf. */
internal fun <T> List<T>.remainingShelfItems(selected: T, limit: Int): List<T> {
    val index = indexOfFirst { it === selected }
    return asSequence().filterIndexed { position, _ -> position != index }
        .take(limit.coerceAtLeast(1) - 1)
        .toList()
}
