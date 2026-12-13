package app.n_zik.android.components.ui.screens.home.quickpicks

/** forcePlay already installed this occurrence. Keep the order of the rest of the visible shelf. */
internal fun <T> List<T>.remainingShelfItems(selected: T): List<T> {
    val index = indexOfFirst { it === selected }
    return filterIndexed { position, _ -> position != index }
}
