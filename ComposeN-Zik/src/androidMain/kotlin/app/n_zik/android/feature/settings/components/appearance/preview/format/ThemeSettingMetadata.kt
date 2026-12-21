package app.n_zik.android.feature.settings.components.appearance.preview.format

import app.n_zik.android.design.glass.policy.glassEnabledKey

internal fun collectThemeSettingMetadata(
    fields: ThemeFields.(ThemeCategory, Int) -> Unit,
): Pair<Map<String, String>, Map<String, String>> {
    val names = mutableMapOf<String, String>()
    val plainTypes = mutableMapOf<String, String>()
    var category = ThemeCategory.COLORS
    val collector = object : ThemeFields {
        private val groups = mutableListOf<String>()

        private fun record(key: String, field: String, type: String) {
            names[key] = (groups.filterNot { it == "actionButtons" } + field).joinToString(" / ")
            if (category != ThemeCategory.GLASS || key == glassEnabledKey) plainTypes[key] = type
        }
        override fun flag(field: String, key: String, default: Boolean) {
            record(key, field, "boolean")
        }

        override fun number(field: String, key: String, range: ClosedFloatingPointRange<Double>, default: Float, allowDefault: Boolean) {
            record(key, field, "float")
        }

        override fun option(field: String, key: String, default: String, values: Set<String>) {
            record(key, field, "string")
        }

        override fun layoutMask(field: String, key: String, default: String) {
            record(key, field, "string")
        }

        override fun integer(field: String, key: String, default: Int) {
            record(key, field, "int")
        }

        override fun order(field: String, key: String, allowedIds: Set<String>?, repeats: Map<String, Int>) {
            record(key, field, "string")
        }

        override fun group(field: String, block: ThemeFields.() -> Unit) {
            groups.add(field)
            try {
                block()
            } finally {
                groups.removeAt(groups.lastIndex)
            }
        }
    }
    for (schema in 1..ThemeAppearanceV3) {
        ThemeCategory.entries.forEach {
            category = it
            collector.fields(it, schema)
        }
    }
    return names to plainTypes
}
