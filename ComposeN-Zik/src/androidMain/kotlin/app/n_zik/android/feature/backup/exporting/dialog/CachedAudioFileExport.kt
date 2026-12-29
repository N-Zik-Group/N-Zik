package app.n_zik.android.feature.backup.exporting.dialog

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.Locale
import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Base64
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import timber.log.Timber
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.models.Song
import app.n_zik.android.integration.downloadable.catalog.ModuleState
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.cache.completeStreamingLength
import app.n_zik.android.playback.services.streaming.completedDownload
import app.n_zik.android.playback.services.sabr.expectedSabrDigest
import app.n_zik.android.playback.services.streaming.playbackDownloadFormat
import app.n_zik.android.playback.services.streaming.playbackDownloadLength
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.android.core.network.connectivity.isNetworkConnected
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.playback.songInfo

internal enum class ExportResult { Success, Unavailable, Failed, PreparationCancelled }

@UnstableApi
internal suspend fun exportAudio(
    resolver: ContentResolver,
    parentUri: Uri,
    baseName: String,
    binder: PlayerServiceModern.Binder,
    song: Song,
    prepareFfmpeg: suspend () -> ModuleState? = { ModuleState.READY },
): ExportResult {
    var uri: Uri? = null
    var complete = false
    return try {
        Timber.tag("ExportCache").i("Exporting audio for song: ${song.title}")
        val cacheDir = appContext().cacheDir
        val rawFile = File.createTempFile("export_", ".input", cacheDir)
        var outFile: File? = null
        var coverFile: File? = null

        try {
            val declaredFormat = copyCachedAudio(binder, song.id, rawFile) ?: return ExportResult.Unavailable
            val moduleState = prepareFfmpeg() ?: return ExportResult.PreparationCancelled
            if (moduleState !is ModuleState.READY) return ExportResult.Failed
            val outputFormat = rawFile.exportFormat(declaredFormat)
            val isOgg = outputFormat == ExportAudioFormat.Ogg
            currentCoroutineContext().ensureActive()
            val destination = DocumentsContract.createDocument(
                resolver, parentUri, outputFormat.mimeType, "$baseName.${outputFormat.extension}"
            ) ?: return ExportResult.Failed
            uri = destination
            val taggedFile = File(cacheDir, "${rawFile.nameWithoutExtension}.${outputFormat.extension}")
            outFile = taggedFile

            val tags = audioExportTags(song, rawFile)
            val artworkData = audioExportCover(song)

            val commandBuilder = StringBuilder()
            commandBuilder.append("-y -nostdin -i \"${rawFile.absolutePath}\" ")

            if (artworkData != null && !isOgg) {
                val imgCodec = exportedCoverCodec(artworkData)
                coverFile = File(cacheDir, "${rawFile.nameWithoutExtension}.jpg")
                coverFile.writeBytes(artworkData)
                commandBuilder.append("-i \"${coverFile.absolutePath}\" -map 0:a -map 1:v ")
                commandBuilder.append("-c:v $imgCodec -disposition:v attached_pic ")
            } else {
                commandBuilder.append("-map 0:a ")
            }

            commandBuilder.append("-map_metadata -1 -map_metadata:s:a -1 -c:a copy ")

            appendAudioTags(commandBuilder, song, tags)

            appendOpusCover(commandBuilder, isOgg, artworkData)

            commandBuilder.append("\"${taggedFile.absolutePath}\"")

            val command = commandBuilder.toString()
            Timber.tag("ExportCache").i("Exporting audio with %s container", outputFormat)

            currentCoroutineContext().ensureActive()
            val session = FFmpegKit.execute(command)
            currentCoroutineContext().ensureActive()
            val returnCode = session.returnCode

            if (ReturnCode.isSuccess(returnCode)) {
                Timber.tag("ExportCache").i("FFmpeg success! Transmuxed and tagged successfully.")

                copyTaggedAudio(resolver, taggedFile, destination)
                complete = true
                ExportResult.Success
            } else {
                Timber.tag("ExportCache").e("FFmpeg failed with return code %s", returnCode)
                ExportResult.Failed
            }
        } finally {
            rawFile.delete()
            outFile?.delete()
            coverFile?.delete()
        }

    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        Timber.tag("ExportCache").e(error, "Unable to write exported audio")
        ExportResult.Failed
    } finally {
        if (!complete && uri != null) {
            deleteIncompleteExport(resolver, uri)
        }
    }
}

private fun exportedCoverCodec(artworkData: ByteArray): String {
    val imgOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(artworkData, 0, artworkData.size, imgOpts)
    return when {
        imgOpts.outMimeType?.contains("png") == true -> "png"
        imgOpts.outMimeType?.contains("webp") == true -> "webp"
        else -> "mjpeg"
    }
}

private fun appendOpusCover(commandBuilder: StringBuilder, isOgg: Boolean, artworkData: ByteArray?) {
    if (isOgg && artworkData != null) {
        try {
            val flacPicBase64 = encodeFlacCoverPicture(artworkData)
            commandBuilder.append("-metadata METADATA_BLOCK_PICTURE=\"$flacPicBase64\" ")
        } catch (e: Exception) {
            Timber.tag("ExportCache").e(e, "Failed to build FlacPicture for Opus")
        }
    }
}

private fun deleteIncompleteExport(resolver: ContentResolver, uri: Uri) {
    try {
        DocumentsContract.deleteDocument(resolver, uri)
    } catch (error: Exception) {
        Timber.tag("ExportCacheDialog").w(error, "Unable to delete incomplete export")
    }
}

private data class AudioExportTags(
    val parsed: ParsedMetadata,
    val finalAlbum: String?,
    val finalYear: String?,
    val trackPosition: Int?,
)

private suspend fun audioExportTags(song: Song, rawFile: File): AudioExportTags {
    val album = Database.songAlbumMapTable.findAlbumOf(song.id).first()
    val mappedAlbums = Database.songAlbumMapTable.findAlbumsOfDirect(song.id)
    val trackPosition = Database.songAlbumMapTable.findPositionOf(song.id).first()
    val parsed = parseDescription(exportDescription(song))
    val (embeddedAlbum, embeddedYear) = embeddedTags(rawFile)
    val mappedTitle = album?.title?.takeIf(String::isNotBlank)
    val knownTitle = sequenceOf(mappedTitle, embeddedAlbum, parsed.album)
        .filterNotNull().map(::cleanPrefix).firstOrNull(String::isNotBlank)
    val matchingAlbum = mappedAlbums.firstOrNull {
        exportReleaseYear(it.year) != null &&
            it.title?.let(::cleanPrefix).equals(knownTitle, ignoreCase = true)
    }
    val knownYear = sequenceOf(album?.year, embeddedYear, matchingAlbum?.year, album?.originalYear?.toString())
        .mapNotNull(::exportReleaseYear).firstOrNull()
    return resolveAudioTags(song, parsed, knownTitle, knownYear, trackPosition)
}

private suspend fun exportDescription(song: Song): String? = try {
    Innertube.songInfo(song.id)?.getOrNull()?.description
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (failure: Exception) {
    Timber.tag("ExportCache").w(failure, "Description unavailable for offline export")
    null
}

private fun embeddedTags(rawFile: File): Pair<String?, String?> {
    val embedded = MediaMetadataRetriever()
    return try {
        embedded.setDataSource(rawFile.absolutePath)
        embedded.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM) to
            embedded.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR)
    } catch (error: RuntimeException) {
        Timber.tag("ExportCache").d(error, "Cached audio has no readable tags")
        null to null
    } finally {
        embedded.release()
    }
}

private suspend fun resolveAudioTags(
    song: Song,
    parsed: ParsedMetadata,
    knownTitle: String?,
    knownYear: String?,
    trackPosition: Int?,
): AudioExportTags {
    val sourceAlbum = if ((knownTitle == null || knownYear == null) &&
        song.id.matches(Regex("[A-Za-z0-9_-]{11}")) && isNetworkConnected(appContext())
    ) {
        Innertube.nextPage(videoId = song.id)?.getOrNull()?.itemsPage?.items
            ?.firstOrNull { it.key == song.id }?.album
    } else null
    val sourceAlbumMatches = knownTitle == null || sourceAlbum?.name?.let(::cleanPrefix)
        .equals(knownTitle, ignoreCase = true)
    val sourceYear = if (knownYear == null && sourceAlbumMatches) {
        sourceAlbum?.endpoint?.browseId?.let { browseId ->
            YtMusic.getAlbum(browseId, withSongs = false).getOrNull()?.album?.year
        }
    } else null
    val finalAlbum = knownTitle ?: sourceAlbum?.name?.let(::cleanPrefix)
    val finalYear = knownYear ?: exportReleaseYear(sourceYear) ?: exportReleaseYear(parsed.year)
    return AudioExportTags(parsed, finalAlbum, finalYear, trackPosition)
}

private suspend fun audioExportCover(song: Song): ByteArray? {
    val url = song.thumbnailUrl?.takeIf(String::isNotEmpty) ?: return null
    return try {
        val bitmap = ImageCacheFactory.loadBitmap(url) ?: return null
        val stream = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)
        stream.toByteArray()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag("ExportCache").w(failure, "Failed to download artwork for export")
        null
    }
}

private fun appendAudioTags(commandBuilder: StringBuilder, song: Song, tags: AudioExportTags) {
    val (parsed, finalAlbum, finalYear, trackPosition) = tags
    fun escape(str: String?): String {
        if (str == null) return ""
        return str.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\n", " ")
            .replace("\r", "")
            .replace("\u0000", "")
            .replace(Regex("[\\x00-\\x08\\x0E-\\x1F]"), "")
    }

    commandBuilder.append("-metadata title=\"${escape(song.cleanTitle())}\" ")
    commandBuilder.append("-metadata artist=\"${escape(song.cleanArtistsText())}\" ")
    finalAlbum?.let { commandBuilder.append("-metadata album=\"${escape(it)}\" ") }
    finalYear?.let { commandBuilder.append("-metadata date=\"${escape(it)}\" ") }
    trackPosition?.let { if (it >= 0) commandBuilder.append("-metadata track=\"${it + 1}\" ") }
    parsed.genre?.let { commandBuilder.append("-metadata genre=\"${escape(it)}\" ") }
    parsed.copyright?.let { commandBuilder.append("-metadata copyright=\"${escape(it)}\" ") }
    if (parsed.composers.isNotEmpty()) {
        commandBuilder.append("-metadata composer=\"${escape(parsed.composers.joinToString(", "))}\" ")
    }
    commandBuilder.append("-metadata EXPORTED=\"N-Zik\" ")
}

private fun copyTaggedAudio(resolver: ContentResolver, taggedFile: File, destination: Uri) {
        if (!taggedFile.exists() || taggedFile.length() == 0L) {
            throw Exception("FFmpeg returned success but output file is missing or empty")
        }

        // Copy the tagged file to the destination SAF URI
        val outputStream = resolver.openOutputStream(destination)
        if (outputStream == null) {
            Timber.tag("ExportCache").e("Failed to open output stream for URI")
            throw Exception("Failed to open output stream for destination URI")
        }
        outputStream.use { outStream ->
            taggedFile.inputStream().use { inStream ->
                inStream.copyTo(outStream)
            }
        }
}

private data class ParsedMetadata(
    val album: String?,
    val year: String?,
    val composers: List<String>,
    val copyright: String?,
    val genre: String?
)

private fun parseDescription(description: String?): ParsedMetadata {
    val composers = mutableListOf<String>()
    var copyright: String? = null
    var genre: String? = null
    var descAlbum: String? = null
    var descYear: String? = null

    val descLines = description?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
    if (descLines.firstOrNull()?.startsWith("Provided to YouTube by") == true) {
        if (descLines.size >= 4) {
            descAlbum = descLines[2]
            val pLine = descLines[3]
            if (pLine.startsWith("℗") || pLine.startsWith("(P)")) {
                val yearMatch = Regex("""\d{4}""").find(pLine)
                descYear = yearMatch?.value
            }
        }
    }

    description?.lines()?.forEach { line ->
        val trimmed = line.trim()
        when {
            trimmed.startsWith("Composer:", ignoreCase = true) -> {
                composers.add(trimmed.removePrefix("Composer:").trim())
            }
            trimmed.startsWith("℗", ignoreCase = false) || trimmed.startsWith("(P)", ignoreCase = true) -> {
                copyright = trimmed.removePrefix("℗").removePrefix("(P)").trim()
                if (descYear == null) {
                    val yearMatch = Regex("""\d{4}""").find(trimmed)
                    descYear = yearMatch?.value
                }
            }
            trimmed.startsWith("Genre:", ignoreCase = true) -> {
                genre = trimmed.removePrefix("Genre:").trim()
            }
        }
    }
    return ParsedMetadata(descAlbum, descYear, composers, copyright, genre)
}

internal fun encodeFlacCoverPicture(imageData: ByteArray): String {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(imageData, 0, imageData.size, options)
    val width = options.outWidth.takeIf { it > 0 } ?: 0
    val height = options.outHeight.takeIf { it > 0 } ?: 0
    val mimeType = options.outMimeType ?: "image/jpeg"

    val mimeBytes = mimeType.toByteArray(Charsets.US_ASCII)
    val descBytes = ByteArray(0)

    val size = 4 + 4 + mimeBytes.size + 4 + descBytes.size + 4 + 4 + 4 + 4 + 4 + imageData.size
    val buffer = ByteBuffer.allocate(size).order(ByteOrder.BIG_ENDIAN)

    buffer.putInt(3) // Picture Type: 3 = Front Cover
    buffer.putInt(mimeBytes.size)
    buffer.put(mimeBytes)
    buffer.putInt(descBytes.size)
    buffer.put(descBytes)
    buffer.putInt(width)
    buffer.putInt(height)
    buffer.putInt(24) // Color depth
    buffer.putInt(0)  // Indexed colors
    buffer.putInt(imageData.size)
    buffer.put(imageData)

    return Base64.encodeToString(buffer.array(), Base64.NO_WRAP)
}

internal enum class ExportAudioFormat(val extension: String, val mimeType: String) {
    Ogg("ogg", "audio/ogg"),
    M4a("m4a", "audio/mp4");

    companion object {
        fun fromMimeType(mimeType: String?): ExportAudioFormat =
            if (listOf("webm", "ogg", "opus").any { mimeType?.contains(it, ignoreCase = true) == true }) Ogg else M4a
    }
}

@UnstableApi
private suspend fun copyCachedAudio(
    binder: PlayerServiceModern.Binder,
    songId: String,
    rawFile: File,
): ExportAudioFormat? {
    val streaming = binder.cache
    try {
        StreamingCacheReaders.acquire(streaming, songId).use {
            val rendition = streaming.streamingRendition(songId)
            val length = streaming.completeStreamingLength(songId, rendition)
            if (length != null) {
                val format = rendition?.format
                    ?: Database.formatTable.findBySongId(songId).first()?.takeIf { it.contentLength == length }
                streaming.copyAudioSpans(songId, length, rawFile, expectedSabrDigest(rendition?.identity))
                return ExportAudioFormat.fromMimeType(format?.mimeType)
            }
        }
    } catch (failure: IOException) {
        Timber.tag("ExportCache").w(failure, "Could not copy the streaming cache entry")
    }

    val download = completedDownload(songId) ?: return null
    val cache = binder.downloadCache
    val key = download.request.cacheKey
    StreamingCacheReaders.acquire(cache, key).use {
        val length = cache.playbackDownloadLength(download) ?: return null
        val format = cache.playbackDownloadFormat(songId, key, length)
            ?: Database.formatTable.findBySongId(songId).first()?.takeIf { it.contentLength == length }
        val identity = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
        cache.copyAudioSpans(key, length, rawFile, expectedSabrDigest(identity))
        return ExportAudioFormat.fromMimeType(format?.mimeType)
    }
}

@UnstableApi
private suspend fun Cache.copyAudioSpans(key: String, length: Long, rawFile: File, expectedDigest: String?) {
    val context = currentCoroutineContext()
    val digest = expectedDigest?.let { MessageDigest.getInstance("SHA-256") }
    var copied = 0L
    val fileOutput = rawFile.outputStream()
    val target = if (digest == null) fileOutput else DigestOutputStream(fileOutput, digest)
    target.use { output ->
        for (span in getCachedSpans(key)) {
            context.ensureActive()
            val file = span.file ?: throw IOException("The cached audio span is missing")
            if (span.position != copied) throw IOException("The cached audio spans changed during export")
            val count = file.inputStream().use { it.copyTo(output) }
            if (count != span.length) throw IOException("The cached audio span changed during export")
            copied += count
        }
    }
    if (copied != length) throw IOException("The cached audio is incomplete")
    if (digest != null && digest.digest().toHexString() != expectedDigest) throw IOException("The cached audio is corrupt")
}

private fun File.exportFormat(fallback: ExportAudioFormat): ExportAudioFormat {
    val codec = try {
        FFprobeKit.getMediaInformation(absolutePath).mediaInformation?.streams
            ?.firstOrNull { it.type == "audio" }?.codec
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Timber.tag("ExportCache").w(failure, "Could not probe the cached audio codec")
        null
    }
    return when (codec?.lowercase(Locale.ROOT)) {
        null -> fallback
        "opus", "vorbis" -> ExportAudioFormat.Ogg
        else -> ExportAudioFormat.M4a
    }
}
