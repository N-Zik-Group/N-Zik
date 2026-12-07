package app.n_zik.android.bridge

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** `quality` of a forge body, `null` when the body or the value is invalid. */
internal fun parseForgeQuality(body: String): AudioQuality? {
    val json = runCatching { BridgeJson.parseToJsonElement(body) as? JsonObject }.getOrNull() ?: return null
    val quality = json["quality"] as? JsonPrimitive ?: return null
    return if (quality.isString) AudioQuality.parse(quality.content) else null
}
