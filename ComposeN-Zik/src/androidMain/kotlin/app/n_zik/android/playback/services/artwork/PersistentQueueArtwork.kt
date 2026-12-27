package app.n_zik.android.playback.services.artwork

import java.io.File
import java.io.IOException
import java.net.URI
import java.net.URISyntaxException

import android.content.Context
import android.content.ContentUris
import android.content.pm.PackageManager
import android.content.res.Resources
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.R
import app.n_zik.android.playback.services.ArtworkContentProvider.Companion.isSongArtworkUri
import app.n_zik.android.playback.services.automotive.mapping.AutoMediaItemMapper.drawableUri
import app.n_zik.android.playback.services.automotive.artwork.ArtworkBitmapDecoder
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA

@UnstableApi
internal object PersistentQueueArtwork {
    fun durableUri(source: String?, songId: String? = null): Uri? {
        val clean = source?.let(::cleanPrefix)?.takeIf(String::isNotBlank) ?: return null
        val uri = if (clean.startsWith('/')) Uri.fromFile(File(clean)) else Uri.parse(clean)
        return uri.takeIf {
            when (uri.scheme) {
                "http", "https" -> !uri.host.isNullOrBlank()
                "file" -> !uri.path.isNullOrBlank()
                "content" -> !uri.authority.isNullOrBlank() &&
                    (uri.authority != ArtworkContentProvider.AUTHORITY ||
                        (songId != null && isSongArtworkUri(uri, songId)))
                "android.resource" -> !uri.authority.isNullOrBlank() &&
                    uri.lastPathSegment != R.drawable.ic_launcher_box.toString() &&
                    uri.pathSegments != listOf("drawable", "ic_launcher_box")
                else -> false
            }
        }
    }

    fun originalSource(item: MediaItem): String? =
        item.mediaMetadata.extras?.getString(ORIGINAL_ARTWORK_SOURCE_EXTRA)

    fun readableUri(source: String?, context: () -> Context): Uri? =
        durableUri(source)?.takeIf { uri ->
            when (uri.scheme) {
                "file" -> validated {
                    val file = try {
                        File(URI(uri.toString()))
                    } catch (_: IllegalArgumentException) {
                        File(uri.path.orEmpty())
                    }
                    decodesFile(file)
                }
                "content" -> validated {
                    ArtworkBitmapDecoder.decode { context().contentResolver.openInputStream(uri) }
                        ?.let { it.recycle(); true } == true
                }
                "android.resource" -> validated {
                    val resources = context().packageManager.getResourcesForApplication(requireNotNull(uri.authority))
                    val id = when (uri.pathSegments.size) {
                        1 -> uri.lastPathSegment?.toIntOrNull() ?: 0
                        2 -> resources.getIdentifier(uri.pathSegments[1], uri.pathSegments[0], uri.authority)
                        else -> 0
                    }
                    id != 0 && resources.getDrawable(id, null) != null
                }
                else -> true
            }
        }

    private inline fun validated(check: () -> Boolean): Boolean = try {
        check()
    } catch (_: IOException) {
        false
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalArgumentException) {
        false
    } catch (_: Resources.NotFoundException) {
        false
    } catch (_: PackageManager.NameNotFoundException) {
        false
    } catch (_: URISyntaxException) {
        false
    }

    private fun decodesFile(file: File): Boolean =
        ArtworkBitmapDecoder.file(file)?.let { it.recycle(); true } == true

    private fun scopedCoverUri(context: Context, profile: String, source: String?, songId: String): Uri? =
        durableUri(source, songId)?.takeIf { isSongArtworkUri(it, songId) }
            ?.let { ArtworkContentProvider.bindLocalRequestUri(context, profile, it) }

    private fun decodedCoverFile(context: Context, profile: String, songId: String): File? {
        var cover: File? = null
        validated {
            cover = ArtworkContentProvider.customCoverFile(context, profile, songId)?.takeIf(::decodesFile)
            cover != null
        }
        return cover
    }

    fun backingCoverFile(context: Context, profile: String, source: String?, songId: String): File? =
        scopedCoverUri(context, profile, source, songId)?.let { decodedCoverFile(context, profile, songId) }

    private fun backingCoverUri(context: Context, profile: String, source: String?, songId: String): Uri? =
        scopedCoverUri(context, profile, source, songId)?.takeIf {
            MediaVisibility.hidden || decodedCoverFile(context, profile, songId) != null ||
                validated { ArtworkContentProvider().mediaStoreArtwork(context, songId)?.let { it.recycle(); true } == true }
        }

    fun preserveSnapshotSource(context: Context, profile: String, item: MediaItem): MediaItem {
        val artwork = item.mediaMetadata.artworkUri?.takeIf { it.scheme == "content" } ?: return item
        if (durableUri(originalSource(item)) != null) return item
        val source = try {
            ArtworkContentProvider.remoteSource(artwork, profile)?.first
                ?: ArtworkContentProvider.registeredSourceFile(context, profile, artwork)?.let { Uri.fromFile(it).toString() }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            Timber.tag("PersistentQueueArtwork").w(exception, "Could not preserve queue artwork for %s", item.mediaId)
            null
        } ?: return item
        val extras = Bundle(item.mediaMetadata.extras ?: Bundle()).apply {
            val prefix = if (getBoolean("isCoverModified")) MODIFIED_PREFIX else ""
            putString(ORIGINAL_ARTWORK_SOURCE_EXTRA, prefix + source)
        }
        return item.buildUpon().setMediaMetadata(item.mediaMetadata.buildUpon().setExtras(extras).build()).build()
    }

    internal inline fun restore(
        context: Context,
        profile: String,
        item: MediaItem,
        libraryArtwork: (String) -> String?
    ): MediaItem {
        val metadata = item.mediaMetadata
        val saved = metadata.artworkUri
        val songId = LocalArtworkRules.songIdOf(item.mediaId)
        val customCoverUri = backingCoverUri(context, profile, saved?.toString(), songId)
        val savedModified = metadata.extras?.getBoolean("isCoverModified") == true
        val original = originalSource(item)
        // Retain original sources for later playback without opening a cover while imagery is hidden.
        val queueSource: (String?) -> Uri? = { value ->
            if (MediaVisibility.hidden) durableUri(value) else readableUri(value) { context }
        }
        val originalUri = queueSource(original)
        val source = queueSource(saved?.toString())?.let { it to savedModified }
            ?: customCoverUri?.let { it to savedModified }
            ?: originalUri?.let { it to (original?.startsWith(MODIFIED_PREFIX, true) == true) }
            ?: saved?.let { ArtworkContentProvider.registeredSourceFile(context, profile, it) }
                ?.takeIf { MediaVisibility.hidden || validated { decodesFile(it) } }
                ?.let { Uri.fromFile(it) to savedModified }
            ?: saved?.takeIf { it.scheme == "content" }?.let {
                // The provider authenticates the embedded source and rejects tokens from prior processes.
                ArtworkContentProvider.remoteSource(it, profile)?.first?.let { url -> Uri.parse(url) to savedModified }
            }
            ?: try {
                libraryArtwork(songId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Timber.tag("PersistentQueueArtwork").w(exception, "Artwork lookup failed for %s", songId)
                null
            }?.let { library ->
                val uri = queueSource(library) ?: backingCoverUri(context, profile, library, songId)
                uri?.let { it to library.startsWith(MODIFIED_PREFIX, true) }
            }
        val artwork = source?.first ?: drawableUri(context, R.drawable.ic_launcher_box)
        val extras = Bundle(metadata.extras ?: Bundle()).apply {
            putBoolean("isFromPersistentQueue", true)
            val modified = source?.second == true
            putBoolean("isCoverModified", modified)
            if (originalUri != null) {
                putString(ORIGINAL_ARTWORK_SOURCE_EXTRA, original)
            } else if (source != null && !isSongArtworkUri(source.first, songId)) {
                putString(ORIGINAL_ARTWORK_SOURCE_EXTRA, (if (modified) MODIFIED_PREFIX else "") + source.first)
            }
            else remove(ORIGINAL_ARTWORK_SOURCE_EXTRA)
        }
        // The persisted MediaItem bundle omits its local configuration.
        val localMediaId = item.mediaId.takeIf { it.startsWith(LOCAL_KEY_PREFIX) }
            ?.removePrefix(LOCAL_KEY_PREFIX)?.toLongOrNull()
        val playbackUri = localMediaId?.let {
            ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, it)
        } ?: Uri.parse(item.mediaId)
        return item.buildUpon().setUri(playbackUri).setCustomCacheKey(item.mediaId)
            .setMediaMetadata(metadata.buildUpon().setArtworkUri(artwork).setExtras(extras).build())
            .build()
    }
}
