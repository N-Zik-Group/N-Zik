package app.n_zik.android.feature.library.songs.dialog.metadata

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.provider.MediaStore
import android.util.Base64
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.CancellationException
import timber.log.Timber

import app.n_zik.android.R
import app.n_zik.android.feature.library.songs.dialog.metadata.EditMetadataDialog.EditableField
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX

internal data class LocalMetadataReadResult(
    val path: String?,
    val coverBytes: ByteArray?,
    val fields: List<EditableField>,
    val error: Int? = null,
)

internal fun readTagsFromFile(context: Context, song: Song): LocalMetadataReadResult {
    val path = try {
        resolveFilePath(context, song.id)
    } catch (error: SecurityException) {
        Timber.tag("EditMetadata").w(error, "Unable to resolve metadata file")
        null
    } ?: return LocalMetadataReadResult(null, null, emptyList(), R.string.metadata_file_path_unavailable)

    Timber.tag("EditMetadata").i("readTagsFromFile: song=${song.title}, path=$path")

    try {
        val result = mutableListOf<EditableField>()
        var cover: ByteArray? = null
        val seen = mutableSetOf<String>()

        try {
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(path)
                cover = retriever.embeddedPicture
            }
            Timber.tag("EditMetadata").i("Cover art: ${cover?.size?.let { "$it bytes" } ?: "none"}")
        } catch (e: Exception) {
            Timber.tag("EditMetadata").w(e, "Failed to read cover via MediaMetadataRetriever")
        }

        try {
            val session = FFprobeKit.getMediaInformation(path)
            check(ReturnCode.isSuccess(session.returnCode)) { "FFprobe could not read metadata" }
            val info = requireNotNull(session.mediaInformation) { "No media information was returned" }
            val tags = mutableMapOf<String, String>()

            info.tags?.let { json ->
                Timber.tag("EditMetadata").d("Global tags: ${json.length()} entries")
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    tags[key] = json.optString(key, "")
                }
            }

            info.streams?.forEach { stream ->
                stream.tags?.let { json ->
                    Timber.tag("EditMetadata").d("Stream tags: ${json.length()} entries")
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        tags[key] = json.optString(key, "")
                    }
                }
            }

            Timber.tag("EditMetadata").i("Total raw tags from FFprobeKit: ${tags.size}")
            tags.forEach { (key, value) ->
                if (value.length < 200) {
                    Timber.tag("EditMetadata").d("  [$key] = ${value.take(80)}")
                } else {
                    Timber.tag("EditMetadata").d("  [$key] = <${value.length} chars, skipped>")
                }
            }

            appendEditableMetadataTags(tags, seen, result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.tag("EditMetadata").e(e, "FFprobeKit failed to read tags")
            return LocalMetadataReadResult(null, null, emptyList(), R.string.common_load_failed)
        }

        if (cover == null) {
            try {
                if (hasOggMetadataExtension(File(path).extension)) {
                    val session = FFprobeKit.getMediaInformation(path)
                    val mbpTag = session.mediaInformation?.tags?.optString("METADATA_BLOCK_PICTURE", null)
                        ?: session.mediaInformation?.streams?.firstOrNull()?.tags?.optString("METADATA_BLOCK_PICTURE", null)
                    if (mbpTag != null) {
                        val decoded = Base64.decode(mbpTag, Base64.DEFAULT)
                        val buf = ByteBuffer.wrap(decoded).order(ByteOrder.BIG_ENDIAN)
                        if (buf.remaining() < 32) throw Exception("METADATA_BLOCK_PICTURE too short")
                        buf.getInt() // picture type
                        val mimeLen = buf.getInt()
                        if (buf.remaining() < mimeLen + 4) throw Exception("Truncated MIME in METADATA_BLOCK_PICTURE")
                        buf.position(buf.position() + mimeLen) // skip MIME
                        val descLen = buf.getInt()
                        if (buf.remaining() < descLen + 20) throw Exception("Truncated description in METADATA_BLOCK_PICTURE")
                        buf.position(buf.position() + descLen) // skip description
                        buf.getInt() // width
                        buf.getInt() // height
                        buf.getInt() // color depth
                        buf.getInt() // indexed colors
                        val dataLen = buf.getInt()
                        if (buf.remaining() < dataLen) throw Exception("Truncated image data in METADATA_BLOCK_PICTURE")
                        val imgData = ByteArray(dataLen)
                        buf.get(imgData)
                        cover = imgData
                        Timber.tag("EditMetadata").i("Cover art from METADATA_BLOCK_PICTURE: ${imgData.size} bytes")
                    }
                }
            } catch (e: Exception) {
                Timber.tag("EditMetadata").w(e, "Failed to extract cover from METADATA_BLOCK_PICTURE")
            }
        }

        appendDefaultMetadataFields(song, seen, result)

        Timber.tag("EditMetadata").i("Total fields: ${result.size}")
        result.forEach { Timber.tag("EditMetadata").d("  [${it.key}] ${it.value.text.take(80)}") }

        return LocalMetadataReadResult(path, cover, result)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Timber.tag("EditMetadata").e(e, "Failed to read tags")
        return LocalMetadataReadResult(null, null, emptyList(), R.string.common_load_failed)
    }
}

private fun resolveFilePath(context: Context, songId: String): String? {
    val mediaStoreId = songId.substringAfter(LOCAL_KEY_PREFIX).toLongOrNull() ?: return null
    val uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaStoreId)
    context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val path = cursor.getString(0)
            if (!path.isNullOrEmpty()) return path
        }
    }
    return null
}
