package app.n_zik.android.feature.settings.dialog.shared

import org.json.JSONArray
import org.json.JSONException
import timber.log.Timber

internal fun savedDialogIds(serialized: String, available: List<String>): MutableList<String>? {
    if (serialized.isBlank()) return null
    return try {
        val values = JSONArray(serialized)
        val seen = linkedSetOf<String>()
        for (index in 0 until values.length()) {
            val id = values.opt(index) as? String
            if (id == null) {
                Timber.tag("SettingsDialogOrder").w("Invalid entry in saved dialog order")
                return null
            }
            if (id in available) seen.add(id)
        }
        seen.toMutableList()
    } catch (_: JSONException) {
        Timber.tag("SettingsDialogOrder").w("Invalid saved dialog order")
        null
    }
}

internal fun dialogOrder(serialized: String, available: List<String>): List<String> {
    val saved = savedDialogIds(serialized, available) ?: return available
    return saved + available.filterNot { it in saved }
}

internal fun movedDialogOrder(
    order: List<String>,
    fromKey: String,
    toKey: String,
    prefix: String = "",
): MutableList<String>? {
    if (!fromKey.startsWith(prefix) || !toKey.startsWith(prefix)) return null
    val from = order.indexOf(fromKey.removePrefix(prefix))
    val to = order.indexOf(toKey.removePrefix(prefix))
    if (from < 0 || to < 0) return null
    return order.toMutableList().apply { add(to, removeAt(from)) }
}

internal fun moveDialogToggle(
    order: List<String>,
    checked: List<Boolean>,
    fromKey: String,
    toKey: String,
    update: (MutableList<String>, MutableList<Boolean>) -> Unit,
) {
    val from = order.indexOf(fromKey)
    val to = order.indexOf(toKey)
    if (from < 0 || to < 0) return
    update(
        order.toMutableList().apply { add(to, removeAt(from)) },
        checked.toMutableList().apply { add(to, removeAt(from)) },
    )
}

internal fun dialogTogglesById(order: List<String>, checked: List<Boolean>): Map<String, Boolean> =
    buildMap { order.forEachIndexed { index, id -> put(id, checked[index]) } }
