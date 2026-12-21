package app.n_zik.android.feature.library.songs.dialog.lyrics

import android.content.Context
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.feature.lyrics.options.LyricsType

/** The recreation bundle identifies the song and its owner. The text stays in the original profile. */
internal class LyricsEditorDrafts(context: Context, owner: ProfileStorageIdentity, songId: String) {
    companion object {
        fun preferencesName(profileId: String) = "lyrics_editor_drafts_$profileId"
    }

    private val prefs = context.getSharedPreferences(preferencesName(owner.id), Context.MODE_PRIVATE)
    private val key = "${owner.generation}/${songId.length}:$songId/"

    data class Draft(val text: String, val type: LyricsType, val importPreview: Boolean)

    fun load(): Draft? {
        val type = prefs.getString(key + "type", null)?.let { name ->
            LyricsType.entries.firstOrNull { it.name == name }
        } ?: return null
        val text = prefs.getString(key + "text", null) ?: return null
        return Draft(text, type, prefs.getBoolean(key + "import", false))
    }

    fun save(text: String, type: LyricsType, importPreview: Boolean) {
        prefs.edit().putString(key + "type", type.name)
            .putString(key + "text", text)
            .putBoolean(key + "import", importPreview)
            .apply()
    }

    fun clear() {
        if (!prefs.contains(key + "type")) return
        prefs.edit().remove(key + "type").remove(key + "text").remove(key + "import").apply()
    }
}
