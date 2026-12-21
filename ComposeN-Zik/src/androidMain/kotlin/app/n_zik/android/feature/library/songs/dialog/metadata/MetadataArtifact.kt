package app.n_zik.android.feature.library.songs.dialog.metadata

import java.io.File
import java.util.UUID

import android.graphics.BitmapFactory
import android.net.Uri
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import timber.log.Timber

import app.n_zik.android.feature.backup.exporting.dialog.encodeFlacCoverPicture

private val oggExtensions = setOf("ogg", "opus", "oga", "spx")

internal fun hasOggMetadataExtension(extension: String): Boolean =
    extension.lowercase() in oggExtensions

/** Holds the output and optional cover until the writer transfers or releases them. */
internal class MetadataArtifact(private val cacheDir: File, private val originalFile: File) {
    private val ext = originalFile.extension
    private val tempExt = if (ext.equals("opus", ignoreCase = true) || ext.equals("ogg", ignoreCase = true)) "ogg" else ext
    private val tempId = UUID.randomUUID()
    private var tempFile = File(cacheDir, "edit_meta_$tempId.$tempExt")

    private var coverFile: File? = null

    fun encode(request: MetadataSaveRequest, replaceCover: Boolean, mediaStoreUri: Uri?): File {
        val selectedCoverBytes = request.coverBytes
        val arguments = mutableListOf("-y", "-nostdin", "-i", originalFile.absolutePath)
        var isOgg = hasOggMetadataExtension(tempExt)

        if (!isOgg) {
            try {
                val probeSession = FFprobeKit.getMediaInformation(originalFile.absolutePath)
                val codec = probeSession.mediaInformation?.streams?.firstOrNull()?.codec
                Timber.tag("EditMetadata").i("Probed codec: $codec")
                if (codec?.contains("opus", ignoreCase = true) == true) {
                    isOgg = true
                    tempFile = File(cacheDir, "edit_meta_$tempId.ogg")
                    Timber.tag("EditMetadata").w("Extension mismatch: file contains Opus but ext=$ext. Overriding, tempFile=${tempFile.name}")
                }
            } catch (e: Exception) {
                Timber.tag("EditMetadata").w(e, "Failed to probe file codec, using extension")
            }
        }

        Timber.tag("EditMetadata").i("isOgg=$isOgg, hasCover=${selectedCoverBytes != null}, mediaStoreUri=$mediaStoreUri")

        if (replaceCover && selectedCoverBytes != null && !isOgg) {
            val bytes = selectedCoverBytes
            val imgOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, imgOpts)
            val imgCodec = when {
                imgOpts.outMimeType?.contains("png") == true -> "png"
                imgOpts.outMimeType?.contains("webp") == true -> "webp"
                else -> "mjpeg"
            }
            val cover = File(cacheDir, "temp_cover_$tempId.jpg")
            coverFile = cover
            cover.writeBytes(bytes)
            Timber.tag("EditMetadata").i("Cover file created: ${cover.absolutePath} (${bytes.size} bytes, codec=$imgCodec)")
            arguments += listOf("-i", cover.absolutePath, "-map", "0:a", "-map", "1:v")
            arguments += listOf("-c:v", imgCodec, "-disposition:v", "attached_pic")
        } else {
            arguments += listOf("-map", "0:a")
            if (!isOgg) {
                // Preserve attached artwork without copying regular video streams.
                arguments += listOf("-map", "0:v?", "-map", "-0:V?", "-c:v", "copy")
            }
        }

        arguments += listOf("-c:a", "copy")
        arguments += metadataTagArguments(request.fields, isOgg)

        if (isOgg && selectedCoverBytes != null) {
            val flacPicBase64 = encodeFlacCoverPicture(selectedCoverBytes)
            arguments += listOf("-metadata:s:a", "METADATA_BLOCK_PICTURE=$flacPicBase64")
        }

        arguments += tempFile.absolutePath
        val session = FFmpegKit.executeWithArguments(arguments.toTypedArray())
        val returnCode = session.returnCode
        if (!ReturnCode.isSuccess(returnCode)) {
            val logs = session.allLogsAsString
            Timber.tag("EditMetadata").e("FFmpeg failed with return code $returnCode. Logs: $logs")
            throw Exception("FFmpeg failed to write tags: $logs")
        }
        Timber.tag("EditMetadata").i("FFmpeg success! Tags written to ${tempFile.absolutePath}")

        return tempFile
    }

    fun release(retainedForPermission: Boolean) {
        if (!retainedForPermission) {
            tempFile.delete()
        }
        coverFile?.delete()
    }
}
