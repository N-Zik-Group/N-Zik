package app.n_zik.android.playback.services.automotive.artwork

import java.util.UUID

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.findPlaylistThumbnail
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper

/** Matches the phone's custom cover, four corners and first-track fallback without loading pixels during browse. */
internal object AutoPlaylistArtwork {
    private const val MAX_MOSAICS = 1024
    private const val PATH = "playlist-mosaic"
    private data class Mosaic(val owner: ProfileStorageIdentity, val sources: List<String>)
    private val mosaics = LinkedHashMap<String, Mosaic>(MAX_MOSAICS, 0.75f, true)

    suspend fun uri(context: Context, database: Database, playlistId: Long): Uri? {
        val owner = profileStorageIdentity(context, getActiveProfile(context)) ?: return null
        if (!isCurrentProcessStorageProfile(context, owner)) return null
        findPlaylistThumbnail(context, playlistId, owner.id)?.let { file ->
            return ArtworkContentProvider.uriForSource(context, owner.id, "playlist:$playlistId", file)
        }
        val songs = database.songPlaylistMapTable.coverThumbnailSongs(playlistId).first()
        if (!isCurrentProcessStorageProfile(context, owner)) return null
        val artwork = songs.take(4).mapNotNull { song ->
            val uri = SessionMediaItemMapper.baseMediaItem(song).mediaMetadata.artworkUri ?: return@mapNotNull null
            val remote = ArtworkContentProvider.retainedRemoteSource(uri, owner.id)
            val source = remote ?: ArtworkContentProvider.registeredSourceFile(context, owner.id, uri)?.absolutePath
                ?: uri.takeIf { ArtworkContentProvider.isSongArtworkUri(it, song.id) }?.toString()
                ?: return@mapNotNull null
            uri to source
        }
        if (artwork.size < 4) return artwork.firstOrNull()?.first
        val mosaic = Mosaic(owner, artwork.map { it.second })
        val token = synchronized(mosaics) {
            val existing = mosaics.entries.firstOrNull { it.value == mosaic }?.key
            if (existing != null) {
                mosaics[existing]
                existing
            } else UUID.randomUUID().toString().also {
                mosaics[it] = mosaic
                if (mosaics.size > MAX_MOSAICS) mosaics.remove(mosaics.keys.first())
            }
        }
        return versionedUri(token, mosaic)
    }

    private fun versionedUri(token: String, mosaic: Mosaic): Uri {
        val revision = mosaic.sources.joinToString("-") { ImageCacheFactory.artworkSourceRevision(it, mosaic.owner.id).toString() }
        return Uri.Builder().scheme("content").authority(ArtworkContentProvider.AUTHORITY)
            .appendPath(PATH).appendPath(token).appendQueryParameter("r", revision).build()
    }

    fun handles(uri: Uri): Boolean = uri.scheme == "content" && uri.authority == ArtworkContentProvider.AUTHORITY &&
        uri.pathSegments.size == 2 && uri.pathSegments.first() == PATH

    fun refresh(uri: Uri, owner: ProfileStorageIdentity): Uri? {
        if (!handles(uri)) return null
        val token = uri.lastPathSegment ?: return null
        val mosaic = synchronized(mosaics) { mosaics[token] }?.takeIf { it.owner == owner } ?: return null
        return versionedUri(token, mosaic)
    }

    suspend fun load(context: Context, owner: ProfileStorageIdentity, uri: Uri): ByteArray? {
        val visibility = MediaVisibility.current
        if (visibility.hidden || !handles(uri) || !isCurrentProcessStorageProfile(context, owner)) return null
        val token = uri.lastPathSegment ?: return null
        val mosaic = synchronized(mosaics) { mosaics[token] }?.takeIf { it.owner == owner } ?: return null
        val covers = coroutineScope {
            mosaic.sources.map { source ->
                async { withTimeoutOrNull(5_000L) { SessionArtworkLoader.load(source, true, owner.id) } }
            }.awaitAll()
        }
        if (!isCurrentProcessStorageProfile(context, owner)) return null
        if (!visibility.permitsMedia()) return null
        if (covers.any { it == null }) return covers.firstNotNullOfOrNull { it }
        return compose(covers.filterNotNull())?.takeIf { visibility.permitsMedia() }
    }

    private fun compose(covers: List<ByteArray>): ByteArray? {
        val side = ArtworkBitmapDecoder.MAX_SIDE
        val tile = side / 2
        val result = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(result)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            covers.forEachIndexed { index, bytes ->
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return covers.first()
                try {
                    val left = index % 2 * tile
                    val top = index / 2 * tile
                    canvas.drawBitmap(bitmap, null, Rect(left, top, left + tile, top + tile), paint)
                } finally {
                    bitmap.recycle()
                }
            }
            return ArtworkBitmapDecoder.jpeg(result)
        } finally {
            if (!result.isRecycled) result.recycle()
        }
    }
}
