package app.n_zik.android.feature.settings.components.appearance.preview.format

import app.n_zik.android.data.settings.options.DurationInMilliseconds
import app.n_zik.android.data.settings.playbackFadeAudioDurationKey
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.themePreviewPreferences
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreGroup
import app.n_zik.android.feature.settings.components.appearance.preview.store.toStoreGroups
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Test

class ThemePauseResumeFadeTest {
    private val empty = emptyMap<String, Any>()
    private val key = playbackFadeAudioDurationKey

    @Test fun v3RoundTripsEveryDurationAcrossThePlayerAndBothPreviews() {
        assertEquals("string", portablePlainSettingTypes[key])
        for (duration in DurationInMilliseconds.entries) {
            val plain = mapOf(key to duration.name)
            assertEquals(ThemeAppearanceV3, themeAppearanceSchemaFor(100, plain))
            val source = encodeThemeAppearance(plain, empty, schemaVersion = ThemeAppearanceV3)
            assertEquals(101, themeAppearancePublicationMinimumVersionCode(source))
            val groups = parseThemeAppearance(source).toStoreGroups()
            assertEquals(duration.name, groups.getValue(StoreGroup.PlayerAndQueue).plain[key])
            for (glass in listOf(false, true)) {
                assertEquals(duration.name, themePreviewPreferences(source, glass).plain[key])
            }
        }
    }

    @Test fun missingFadeDefaultsOnlyInPreviewsAndFreshV3Exports() {
        val stock = encodeThemeAppearance(empty, empty, schemaVersion = ThemeAppearanceV3)
        val document = Json.parseToJsonElement(stock).jsonObject
        val categories = document.getValue("categories").jsonObject
        val player = categories.getValue("playerAndQueue").jsonObject
        val field = "pauseResumeFade"
        fun withFade(value: JsonElement?): String {
            val fields = if (value == null) player - field else player + (field to value)
            val updated = JsonObject(categories + ("playerAndQueue" to JsonObject(fields)))
            return JsonObject(document + ("categories" to updated)).toString()
        }
        assertEquals("300ms", parseThemeAppearance(stock).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain[key])
        val older = withFade(null)
        for (document in listOf(older, encodeThemeAppearance(empty, empty, schemaVersion = 2),
            encodeThemeAppearance(empty, empty, schemaVersion = 1))) {
            assertFalse(key in parseThemeAppearance(document).getValue(ThemeCategory.PLAYER_AND_QUEUE).plain)
            for (glass in listOf(false, true)) {
                assertEquals("300ms", themePreviewPreferences(document, glass).plain[key])
                assertEquals("300ms", themePreviewPreferences(null, glass).plain[key])
            }
        }
        for (invalid in listOf(JsonPrimitive(300), JsonNull, JsonPrimitive("250ms"), JsonPrimitive("Disabled"))) {
            assertThrows(IllegalArgumentException::class.java) {
                parseThemeAppearance(withFade(invalid))
            }
        }
        for (schema in 1..2) {
            assertThrows(IllegalArgumentException::class.java) {
                encodeThemeAppearance(mapOf(key to "300ms"), empty, schemaVersion = schema)
            }
        }
    }
}
