package app.n_zik.android.feature.player.options

import app.n_zik.android.core.resources.TextView

/** Width of the lower player rail in the safe layout area. */
enum class PlayerActionBarWidth(val timelineSize: PlayerTimelineSize) : TextView {
    Medium(PlayerTimelineSize.Medium),
    Small(PlayerTimelineSize.Small),
    Big(PlayerTimelineSize.Big),
    Biggest(PlayerTimelineSize.Biggest),
    Expanded(PlayerTimelineSize.Expanded);

    override val textId: Int get() = timelineSize.textId
}
