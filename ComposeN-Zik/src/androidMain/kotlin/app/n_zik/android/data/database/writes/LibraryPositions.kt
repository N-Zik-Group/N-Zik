package app.n_zik.android.data.database.writes

import app.n_zik.android.data.database.Database

// The write queue serializes drops but only a Room transaction keeps a drop atomic.
internal suspend fun <T> Database.updatePositions(
    items: List<T>,
    update: suspend Database.(T, Int) -> Unit,
) {
    if (items.isEmpty()) return
    transaction {
        items.forEachIndexed { index, item -> update(item, index) }
    }
}
