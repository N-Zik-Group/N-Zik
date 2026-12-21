package app.n_zik.android.feature.library.songs.dialog.metadata

import androidx.compose.ui.text.input.TextFieldValue

import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.models.Song

/** Orders fields once per loaded file so changing a value cannot move its editor. */
internal fun orderEditableMetadataFields(
    fields: List<EditMetadataDialog.EditableField>,
): List<EditMetadataDialog.EditableField> = fields.sortedBy { field ->
    when {
        field.isCoverArt -> -2
        field.value.text.isBlank() -> Int.MAX_VALUE
        else -> EditMetadataDialog.STANDARD_TAGS.indexOf(field.key).takeIf { it >= 0 } ?: Int.MAX_VALUE - 1
    }
}

internal fun changedMetadataFields(
    fields: List<EditMetadataDialog.EditableField>,
): List<EditMetadataDialog.EditableField> = fields.filter { !it.isCoverArt && it.value.text != it.initialText }

private val metadataControlCharacters = Regex("[\\x00-\\x08\\x0E-\\x1F]")

private fun metadataFieldValue(field: EditMetadataDialog.EditableField): String = field.value.text.trim()
    .replace('\n', ' ')
    .replace("\r", "")
    .replace(metadataControlCharacters, "")

internal fun metadataTagArguments(
    fields: List<EditMetadataDialog.EditableField>,
    isOgg: Boolean,
): List<String> = buildList {
    fields.forEach { field ->
        val tag = "${field.rawId}=${metadataFieldValue(field)}"
        add("-metadata")
        add(tag)
        if (isOgg) {
            // Ogg muxers merge global defaults into comments on each audio stream.
            add("-metadata:s:a")
            add(tag)
        }
    }
}

internal fun metadataLibraryValue(
    fields: List<EditMetadataDialog.EditableField>,
    key: String,
): String? = fields.firstOrNull { it.key == key }?.let(::metadataFieldValue)?.takeIf { it.isNotEmpty() }


internal fun appendEditableMetadataTags(
    tags: Map<String, String>,
    seen: MutableSet<String>,
    result: MutableList<EditMetadataDialog.EditableField>,
) {
    val COVER_ART_TAG_KEYS = setOf("METADATA_BLOCK_PICTURE", "COVR", "APIC", "COVERART")
    tags.forEach { (key, value) ->
        val upperKey = key.uppercase()
        if (upperKey in COVER_ART_TAG_KEYS) return@forEach
        val tagKey = when (upperKey) {
            "TITLE" -> "TITLE"
            "ARTIST" -> "ARTIST"
            "ALBUM" -> "ALBUM"
            "DATE", "YEAR" -> "DATE"
            "TRACK", "TRACKNUMBER" -> "TRACK"
            "DISC", "DISCNUMBER", "TPOS", "DISK" -> "DISC_NUMBER"
            "ALBUMARTIST", "ALBUM_ARTIST", "TPE2" -> "ALBUM_ARTIST"
            "GENRE" -> "GENRE"
            "COMPOSER" -> "COMPOSER"
            "COPYRIGHT" -> "COPYRIGHT"
            "COMMENT" -> "COMMENT"
            "ENCODER" -> "ENCODER"
            "EXPORTED" -> "EXPORTED"
            "BPM", "TBPM", "TMPO" -> "BPM"
            "ISRC", "TSRC" -> "ISRC"
            "PUBLISHER", "LABEL", "TPUB" -> "PUBLISHER"
            "LYRICIST", "TEXT" -> "LYRICIST"
            "CONDUCTOR", "TPE3" -> "CONDUCTOR"
            "REMIXER", "TPE4" -> "REMIXER"
            else -> upperKey
        }
        if (tagKey !in seen && value.isNotEmpty()) {
            seen += tagKey
            result.add(EditMetadataDialog.EditableField(tagKey, key, TextFieldValue(value), true))
        }
    }
}

internal fun appendDefaultMetadataFields(
    song: Song,
    seen: Set<String>,
    result: MutableList<EditMetadataDialog.EditableField>,
) {
    result.add(EditMetadataDialog.EditableField("COVERART", "covr", TextFieldValue(""), true, isCoverArt = true))

    EditMetadataDialog.STANDARD_TAGS.forEach { defaultKey ->
        if (defaultKey !in seen) {
            val fallback = when (defaultKey) {
                "TITLE" -> cleanPrefix(song.title)
                "ARTIST" -> song.artistsText?.let { cleanPrefix(it) } ?: ""
                "EXPORTED" -> "N-Zik"
                else -> ""
            }
            val ffmpegKey = EditMetadataDialog.FFMPEG_KEY_MAP.getValue(defaultKey)
            result.add(EditMetadataDialog.EditableField(defaultKey, ffmpegKey, TextFieldValue(fallback), true))
        }
    }
}
