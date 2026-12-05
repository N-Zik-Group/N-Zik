package app.n_zik.android.components.dialog.song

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
