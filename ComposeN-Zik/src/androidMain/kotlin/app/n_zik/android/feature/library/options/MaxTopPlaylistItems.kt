package app.n_zik.android.feature.library.options

/** The top playlist preference retains its own enum identity and stored names. */
enum class MaxTopPlaylistItems : LibraryItemLimit {
    `10`,
    `20`,
    `30`,
    `40`,
    `50`,
    `70`,
    `90`,
    `100`,
    `150`,
    `200`,
    Custom,
    Unlimited
}
