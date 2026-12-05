package app.n_zik.android.core.migration

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Rows and, for fallback judgments, the selected songs at verdict time. */
internal data class RememberedComposition(
    val rows: Set<String>,
    val songs: Set<String>? = null,
)

/** Remembers unresolved groups until their rows or selected fallback songs change. */
internal interface SkipStore {

    /** The remembered composition of [groupName], null when it is not remembered. */
    fun rememberedComposition(groupName: String): RememberedComposition?

    /** Remembers [composition] for [groupName]; null forgets the entry (the group is fully resolved). */
    fun remember(groupName: String, composition: RememberedComposition?)
}

/**
 * Stores one JSON object per group. Only the absent songs key means a primary judgment.
 * Legacy row arrays and malformed songs values represent unknown songs and are reconsidered when linked songs exist.
 */
internal class PrefsSkipStore(context: Context) : SkipStore {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun rememberedComposition(groupName: String): RememberedComposition? = load()[groupName]

    override fun remember(groupName: String, composition: RememberedComposition?) {
        val map = load().toMutableMap()
        if (composition == null) map.remove(groupName) else map[groupName] = composition
        prefs.edit().putString(KEY_REMEMBERED, toJson(map)).apply()
    }

    private fun load(): Map<String, RememberedComposition> = runCatching {
        val json = JSONObject(prefs.getString(KEY_REMEMBERED, "{}") ?: "{}")
        buildMap {
            json.keys().forEach { name ->
                when (val value = json.get(name)) {
                    is JSONObject -> put(
                        name,
                        RememberedComposition(
                            rows = stringSetOf(value.optJSONArray("rows")),
                            // A malformed songs value must remain distinct from a primary judgment.
                            songs = if (value.has("songs")) value.optJSONArray("songs")?.let(::stringSetOf) ?: emptySet() else null,
                        )
                    )
                    // Legacy verdicts did not record which songs had been selected.
                    is JSONArray -> put(name, RememberedComposition(stringSetOf(value), emptySet()))
                    else -> {} // Malformed entry: dropped, the group is re-judged
                }
            }
        }
    }.getOrDefault(emptyMap())

    private fun toJson(map: Map<String, RememberedComposition>): String {
        val json = JSONObject()
        map.forEach { (name, composition) ->
            val entry = JSONObject().put("rows", jsonArrayOf(composition.rows))
            composition.songs?.let { entry.put("songs", jsonArrayOf(it)) }
            json.put(name, entry)
        }
        return json.toString()
    }

    private fun stringSetOf(array: JSONArray?): Set<String> = buildSet(array?.length() ?: 0) {
        if (array != null) for (i in 0 until array.length()) add(array.getString(i))
    }

    private fun jsonArrayOf(ids: Set<String>): JSONArray = JSONArray().apply { ids.forEach(::put) }

    private companion object {
        const val PREFS_NAME = "same_name_artist_dedup"
        const val KEY_REMEMBERED = "remembered_groups"
    }
}
