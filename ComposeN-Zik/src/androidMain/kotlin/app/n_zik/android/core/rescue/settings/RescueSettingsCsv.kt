package app.n_zik.android.core.rescue.settings

import java.io.InputStream
import java.io.OutputStream

import com.github.doyaaaaaken.kotlincsv.dsl.csvReader
import com.github.doyaaaaaken.kotlincsv.dsl.csvWriter
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary

internal object RescueSettingsCsv {
    const val PUBLICATIONS = "NzikThemePublicationsV1"

    fun publicationRecord(key: String, value: Any?): Triple<String, String, Any> {
        require(ThemeStoreLibrary.validPublicationKey(key) && value is Set<*>)
        val ids = value.map { require(it is String && it.isNotBlank()); it }.sorted()
        return Triple(PUBLICATIONS, key, Json.encodeToString(ids))
    }

    fun publicationIds(key: String, value: String): Set<String> {
        require(ThemeStoreLibrary.validPublicationKey(key))
        val ids = try {
            Json.decodeFromString<List<String>>(value)
        } catch (_: SerializationException) {
            throw IllegalArgumentException("Invalid theme publications")
        }
        val distinct = ids.toSet()
        require(distinct.size == ids.size && ids.none { it.isBlank() })
        return distinct
    }

    fun write(outStream: OutputStream, entries: List<Triple<String, String, Any>>) {
        csvWriter().open(outStream) {
            writeRow("Type", "Key", "Value")
            entries.forEach { (type, key, value) -> writeRow(type, key, value) }
        }
    }

    fun read(inStream: InputStream): List<Triple<String, String, String>> =
        csvReader().readAllWithHeader(inStream).mapNotNull { row ->
            val key = row["Key"]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            Triple(row["Type"].orEmpty(), key, row["Value"].orEmpty())
        }
}
