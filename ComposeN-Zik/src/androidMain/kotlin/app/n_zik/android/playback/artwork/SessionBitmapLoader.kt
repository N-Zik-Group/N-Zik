package app.n_zik.android.playback.artwork

import java.io.File
import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.guava.future
import app.n_zik.android.core.coil.request.CoilBitmapLoader
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.profiles.storage.profileStorageIdentity
import app.n_zik.android.playback.services.ArtworkContentProvider
import app.n_zik.android.playback.services.automotive.models.artwork.ArtworkBitmapDecoder

/**
 * Session BitmapLoader for the MediaLibrarySession: repairs the session metadata
 * artwork (Android Auto home big player, notification) for local content:// and
 * file:// sources that [CoilBitmapLoader] cannot resolve on a shared-cache miss
 * (it falls back to a placeholder). Those streams are opened in-process, where
 * the app holds the MediaStore permissions; every other scheme delegates to the
 * legacy loader unchanged.
 */
@UnstableApi
class SessionBitmapLoader(
    private val context: Context,
    private val scope: CoroutineScope,
    bitmapSize: Int,
) : BitmapLoader {

    private val inner = CoilBitmapLoader(context, scope, bitmapSize)

    override fun supportsMimeType(mimeType: String): Boolean = inner.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = inner.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT, ContentResolver.SCHEME_FILE -> {
                val profile = getActiveProfile(context)
                val owner = profileStorageIdentity(context, profile)
                val requestUri = owner?.let { ArtworkContentProvider.bindLocalRequestUri(context, profile, uri) }
                scope.future(NzikDispatchers.DATA) {
                    if (owner == null || requestUri == null || !isCurrentProcessStorageProfile(context, owner)) {
                        return@future inner.fallbackBitmap()
                    }
                    val borrowed = tryLocal { inner.loadSource(requestUri, profile) }
                    if (!isCurrentProcessStorageProfile(context, owner)) return@future inner.fallbackBitmap()
                    if (borrowed != null) return@future borrowed
                    val decoded = decodeLocal(requestUri)
                    if (!isCurrentProcessStorageProfile(context, owner)) {
                        decoded?.recycle()
                        return@future inner.fallbackBitmap()
                    }
                    decoded ?: inner.fallbackBitmap()
                }
            }

            else -> inner.loadBitmap(uri)
        }

    private fun decodeLocal(uri: Uri): Bitmap? = tryLocal {
        val decoded = if (uri.authority == ArtworkContentProvider.AUTHORITY) {
            // This provider emits an already bounded, correctly oriented JPEG.
            // Opening it once avoids regenerating that JPEG for each decode pass.
            context.contentResolver.openFileDescriptor(uri, "r")?.use {
                BitmapFactory.decodeFileDescriptor(it.fileDescriptor)
            }
        } else {
            ArtworkBitmapDecoder.decode {
                if (uri.scheme == ContentResolver.SCHEME_FILE) uri.path?.let { File(it).inputStream() }
                else context.contentResolver.openInputStream(uri)
            }
        }
        decoded?.let { inner.fitToSession(it, owned = true) }
    }

    private inline fun tryLocal(load: () -> Bitmap?): Bitmap? = try {
        load()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }
}
