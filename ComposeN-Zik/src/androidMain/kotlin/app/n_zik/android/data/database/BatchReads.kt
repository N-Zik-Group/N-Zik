package app.n_zik.android.data.database

/** Leaves room for fixed parameters on SQLite builds limited to 999 bindings. */
internal suspend fun <T> Iterable<String>.readInBatches(query: suspend (List<String>) -> List<T>): List<T> =
    distinct().chunked(500).flatMap { query(it) }
