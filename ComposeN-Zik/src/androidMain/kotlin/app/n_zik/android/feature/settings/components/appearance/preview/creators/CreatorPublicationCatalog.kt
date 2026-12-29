package app.n_zik.android.feature.settings.components.appearance.preview.creators

import android.util.Base64
import org.json.JSONObject
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV1Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV2Path
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeCatalogV3Path
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeCatalogIndexPath

internal class CreatorPublicationCatalog(
    private val id: Long,
    private val baseSha: String,
    private val read: (path: String, optional: Boolean) -> String?,
) {
    private val upstream = "repos/$creatorThemeStoreRepo"

    private fun readContents(path: String, optional: Boolean = false): ByteArray? =
        read("$upstream/contents/$path?ref=$baseSha", optional)?.let {
            Base64.decode(JSONObject(it).getString("content"), Base64.DEFAULT)
        }

    fun readDocument(path: String, optional: Boolean = false): JSONObject? =
        readContents(path, optional)?.let { JSONObject(it.decodeToString()) }

    private fun verifyPublishedTheme(entry: JSONObject, themeId: String) {
        val revision = entry.getInt("revision")
        val bytes = checkNotNull(readContents("catalog/themes/$themeId/$revision/manifest.json"))
        check(bytes.sha256() == entry.getString("manifestSha256"))
        val manifest = JSONObject(bytes.decodeToString())
        check(manifest.getString("themeId") == themeId && manifest.getInt("revision") == revision)
        if (manifest.getJSONObject("author").getLong("githubId") != id) {
            throw CreatorPublicationAccountMismatch()
        }
    }

    fun withdrawalFiles(withdrawal: StoreTheme): Map<String, ByteArray> {
        val changes = buildMap {
            for (path in listOf(ThemeCatalogV1Path, ThemeCatalogV2Path, ThemeCatalogV3Path)) {
                val index = readDocument(path, optional = path != ThemeCatalogV1Path) ?: continue
                val entry = index.themeEntry(withdrawal.themeId) ?: continue
                verifyPublishedTheme(entry, withdrawal.themeId)
                index.put("themes", index.themesWithout(withdrawal.themeId))
                put(path, index.toDocumentBytes())
            }
        }
        if (changes.isEmpty()) throw CreatorPublicationUnchanged()
        return changes
    }

    fun themeFiles(theme: StoreTheme, submittedFiles: Map<String, ByteArray>): Map<String, ByteArray> {
        val path = themeCatalogIndexPath(theme.schemaVersion)
        val indexes = listOf(ThemeCatalogV1Path, ThemeCatalogV2Path, ThemeCatalogV3Path).associateWith { indexPath ->
            readDocument(indexPath, optional = indexPath != ThemeCatalogV1Path && indexPath != path)
        }
        val index = checkNotNull(indexes[path])
        val priorRevisions = indexes.values.mapNotNull { it?.themeEntry(theme.themeId) }
        val previous = priorRevisions.maxByOrNull { it.getInt("revision") }
        check(theme.revision == (previous?.getInt("revision") ?: 0) + 1)
        priorRevisions.distinctBy { it.getInt("revision") to it.getString("manifestSha256") }
            .forEach { verifyPublishedTheme(it, theme.themeId) }
        val updatedEntry = JSONObject().put("themeId", theme.themeId).put("revision", theme.revision)
            .put("manifestSha256", submittedFiles.getValue(theme.directory + "manifest.json").sha256())
        index.put("themes", index.themesWithout(theme.themeId).put(updatedEntry))
        return submittedFiles + (path to index.toDocumentBytes())
    }

    fun publishedReviews(theme: StoreTheme): ByteArray? {
        val manifestPath = theme.directory + "manifest.json"
        JSONObject(checkNotNull(read("$upstream/contents/$manifestPath?ref=$baseSha", false)))
        return readContents(theme.directory + "reviews.json", optional = true)
    }
}

internal fun creatorProfileSubmissionBody(
    id: Long,
    published: JSONObject?,
    submittedFiles: Map<String, ByteArray>,
    existing: JSONObject?,
): String {
    val profilePath = "catalog/creators/$id/profile.json"
    return creatorProfilePullBody(published, JSONObject(submittedFiles.getValue(profilePath).decodeToString()))
        ?: if (existing == null) throw CreatorPublicationUnchanged()
        else "## Creator profile update\n\nThe profile fields match the currently published version."
}
