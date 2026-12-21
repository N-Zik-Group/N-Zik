package app.n_zik.android.extensions.discord.presence

import android.content.Context
import androidx.media3.common.MediaItem
import app.n_zik.android.R
import app.n_zik.android.utils.media.albumTitleOrDb
import app.n_zik.android.utils.media.artistTextOrDb
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.core.metadata.cleanPrefix
import app.n_zik.android.utils.media.isExplicit

internal suspend fun discordMediaInfo(context: Context, mediaItem: MediaItem): DiscordMediaInfo {
    val cleanTitle = cleanPrefix(mediaItem.mediaMetadata.title?.toString() ?: "").takeIf { it.isNotBlank() }
        ?: context.getString(R.string.metadata_unknown_title)
    return DiscordMediaInfo(
        // Same explicit marker as the activity title above (the app's
        // MediaItem.isExplicit, like the notification).
        title = if (mediaItem.isExplicit) "\uD83C\uDD74 $cleanTitle" else cleanTitle,
        artist = mediaItem.artistTextOrDb().takeIf { it.isNotBlank() } ?: context.getString(R.string.metadata_unknown_artist),
        // Album resolved from metadata then DB (see sendPlayingPresence) — the image
        // tooltips render from this info, so they stay consistent with the activity lines.
        albumName = mediaItem.albumTitleOrDb().takeIf { it.isNotBlank() && it != "null" },
        songId = mediaItem.mediaId,
        isLocal = mediaItem.isLocal,
    )
}

internal fun discordPresenceStrings(context: Context, getVersionName: (Context) -> String) = DiscordStrings(
    nameFallback = context.getString(R.string.discord_presence_name),
    buttonGetNZik = context.getString(R.string.discord_presence_button_get_nzik),
    buttonListenYtmusic = context.getString(R.string.discord_presence_button_listen_ytmusic),
    pausedLineDefault = context.getString(R.string.discord_presence_pause_default),
    unknownAlbum = context.getString(R.string.discord_template_unknown_album),
    appVersion = getVersionName(context),
)
