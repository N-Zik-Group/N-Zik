package app.n_zik.android.feature.settings.components.appearance.preview.format

import app.n_zik.android.data.settings.chromeCollapseDistanceKey
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

import app.n_zik.android.feature.settings.dialog.home.readHomeToolbar
import app.n_zik.android.feature.settings.dialog.home.mergeDisplayAction
import app.n_zik.android.feature.player.components.actions.defaultPlayerActionBarTopSlots
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.data.settings.miniPlayerButtonOrderKey
import app.n_zik.android.data.settings.playerActionBarButtonOrderKey

internal class ExportThemeFields(private val preferences: Map<String, *>) : ThemeFields {
    val values = mutableMapOf<String, JsonElement>()

    fun hasPreference(key: String): Boolean = key in preferences

    fun homeToolbarVisibility(list: PortableControlList): Map<String, Boolean> =
        list.readHomeToolbar(preferences).visibility

    override fun flag(field: String, key: String, default: Boolean) {
        values[field] = JsonPrimitive(preferences[key] as? Boolean ?: default)
    }

    override fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean) {
        val stored = preferences[key] as? Number
        if (allowDefault && stored == null) {
            values[field] = JsonNull
            return
        }
        val value = stored?.toDouble() ?: default.toDouble()
        require(value in range) { "Number outside portable range for $field" }
        values[field] = JsonPrimitive(value)
    }

    override fun option(field: String, key: String, default: String, values: Set<String>) {
        val name = preferences[key] as? String ?: default
        require(name in values) { "Unsupported portable value for $field" }
        this.values[field] = JsonPrimitive(wireName(name))
    }

    override fun layoutMask(field: String, key: String, default: String) {
        val previous = (preferences[key] as? String)?.takeIf { it.isLayoutMask(default.length) }
        values[field] = JsonPrimitive(previous ?: default)
    }

    override fun integer(field: String, key: String, default: Int) {
        val value = preferences[key] as? Int ?: default
        values[field] = JsonPrimitive(if (key == chromeCollapseDistanceKey) {
            app.n_zik.android.app.navigation.header.chromeDistanceDp(value)
        } else value)
    }

    override fun order(field: String, key: String, allowedIds: Set<String>?, repeats: Map<String, Int>) {
        val stored = (preferences[key] as? String).orEmpty()
        val saved = runCatching { Json.parseToJsonElement(stored) as JsonArray }.getOrNull()
            .orEmpty().mapNotNull { (it as? JsonPrimitive)?.content }
        val migrated = if (allowedIds?.contains("display") == true && "item_size" !in allowedIds) {
            saved.mergeDisplayAction()
        } else saved
        val order = migrated.filter { allowedIds?.contains(it) ?: dockPreferenceId.matches(it) }
        val counts = mutableMapOf<String, Int>()
        val validOrder = order.filter { id ->
            val count = counts.getOrDefault(id, 0) + 1
            counts[id] = count
            count <= repeats.getOrDefault(id, 1)
        }
        val portableOrder = if (allowedIds == null) validOrder.take(MAX_DOCK_ORDER_ENTRIES) else validOrder
        values[field] = JsonArray(portableOrder.map { JsonPrimitive(it.replace('_', '-')) })
    }

    override fun group(field: String, block: ThemeFields.() -> Unit) {
        values[field] = JsonObject(ExportThemeFields(preferences).apply(block).values)
    }
}

private fun String.isLayoutMask(length: Int): Boolean = this.length == length && all { it == '0' || it == '1' }

internal class ImportThemeFields(content: JsonElement, private val schemaVersion: Int) : ThemeFields {
    private val remaining = (content as? JsonObject ?: error("Expected theme settings object")).toMutableMap()
    private val values = mutableMapOf<String, Any>()

    fun has(field: String): Boolean = field in remaining

    fun requireNonEmptyGroup() {
        require(remaining.isNotEmpty()) { "Expected at least one theme setting" }
    }

    fun result(): Map<String, Any> {
        require(remaining.isEmpty()) { "Unrecognized theme fields" }
        return values
    }

    override fun flag(field: String, key: String, default: Boolean) {
        values[key] = readBoolean(field)
    }

    override fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean) {
        val primitive = primitive(field)
        if (allowDefault && primitive == JsonNull) {
            values[key] = UseThemeDefault
            return
        }
        require(!primitive.isString && primitive.content.isJsonNumber()) { "Invalid number for $field" }
        val value = primitive.content.toDoubleOrNull()
        require(value != null && value in range) { "Number outside range for $field" }
        values[key] = value.toFloat()
    }

    override fun option(field: String, key: String, default: String, values: Set<String>) {
        val value = primitive(field)
        require(value.isString) { "Invalid value for $field" }
        this.values[key] = requireNotNull(values.firstOrNull { wireName(it) == value.content }) { "Unknown value for $field" }
    }

    override fun layoutMask(field: String, key: String, default: String) {
        val value = primitive(field)
        require(value.isString && value.content.isLayoutMask(default.length)) { "Invalid layout mask for $field" }
        values[key] = value.content
    }

    override fun integer(field: String, key: String, default: Int) {
        val value = primitive(field)
        require(!value.isString) { "Invalid integer for $field" }
        val parsed = requireNotNull(runCatching { value.content.toBigDecimalOrNull()?.intValueExact() }.getOrNull())
        if (key == chromeCollapseDistanceKey) require(parsed in app.n_zik.android.app.navigation.header.ChromeCollapseChoices)
        values[key] = parsed
    }

    override fun order(field: String, key: String, allowedIds: Set<String>?, repeats: Map<String, Int>) {
        val importedOrder = remaining.remove(field) as? JsonArray ?: error("Invalid order for $field")
        val order = if (schemaVersion == 1 && key in setOf(miniPlayerButtonOrderKey, playerActionBarButtonOrderKey)) {
            importedOrder.filterNot { it == JsonPrimitive("video") }
        } else importedOrder
        if (key == playerActionBarTopSlotsKey) {
            require(order.size == defaultPlayerActionBarTopSlots.size) { "Invalid seat count in $field" }
        }
        require(order.size <= (allowedIds?.size ?: MAX_DOCK_ORDER_ENTRIES) + repeats.values.sum() - repeats.size) { "Too many buttons in $field" }
        val names = order.map { element ->
            val value = element as? JsonPrimitive ?: error("Invalid button in $field")
            require(value.isString) { "Invalid button in $field" }
            if (allowedIds == null) {
                val id = value.content.replace('-', '_')
                require(dockPreferenceId.matches(id) && '_' !in value.content) { "Invalid dock icon ID" }
                id
            } else {
                requireNotNull(allowedIds.firstOrNull { it.replace('_', '-') == value.content }) { "Unknown button in $field" }
            }
        }
        require(names.groupingBy { it }.eachCount().all { (id, count) -> count <= (repeats[id] ?: 1) }) {
            "Duplicate entries in $field"
        }
        values[key] = JsonArray(names.map(::JsonPrimitive)).toString()
    }

    override fun group(field: String, block: ThemeFields.() -> Unit) {
        values.putAll(ImportThemeFields(requireNotNull(remaining.remove(field)), schemaVersion).apply(block).result())
    }

    fun readBoolean(field: String): Boolean {
        val value = primitive(field)
        require(!value.isString && value.content in setOf("true", "false")) { "Invalid boolean for $field" }
        return value.content == "true"
    }

    private fun primitive(field: String): JsonPrimitive =
        requireNotNull(remaining.remove(field) as? JsonPrimitive) { "Missing or invalid field $field" }
}

// Dock IDs are drawable resource entry names registered across all destinations.
private val dockPreferenceId = Regex("[a-z][a-z0-9_]{0,79}")
private const val MAX_DOCK_ORDER_ENTRIES = 512
