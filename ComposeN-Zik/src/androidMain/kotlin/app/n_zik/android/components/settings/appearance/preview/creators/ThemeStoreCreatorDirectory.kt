package app.n_zik.android.components.settings.appearance.preview.creators

import java.io.File
import java.io.IOException

import android.util.AtomicFile
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreFile
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeMetadataLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreImageLimit
import app.n_zik.android.components.settings.appearance.preview.catalog.VerifiedCreatorsFileName
import app.n_zik.android.components.settings.appearance.preview.catalog.readThemeBytes
import app.n_zik.android.components.settings.appearance.preview.catalog.sha256
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreLoginPattern
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreSha256Pattern
import app.n_zik.android.components.settings.appearance.preview.catalog.themeTextLength
import app.n_zik.android.components.settings.appearance.preview.catalog.withThemeCatalogMetadata
import app.n_zik.android.components.settings.appearance.preview.catalog.writeThemeFile

private val creatorAssetPath = Regex("[a-z0-9][a-z0-9_-]{0,63}[.](webp|png|jpg)")

@Serializable
private data class VerifiedCreators(val schemaVersion: Int, val githubIds: List<Long>)

@Serializable
private data class CreatorIndex(val schemaVersion: Int, val creators: List<CreatorIndexEntry>)

@Serializable
private data class CreatorIndexEntry(val githubId: Long, val profileSha256: String)

@Serializable
internal data class CreatorMedia(val source: String, val asset: StoreFile? = null)

@Serializable
internal data class CreatorProfile(
    val schemaVersion: Int,
    val githubId: Long,
    val login: String,
    val displayName: String,
    val bio: String,
    val avatar: CreatorMedia,
    val banner: CreatorMedia,
)

internal class ThemeStoreCreatorDirectory(
    private val directory: File,
    private val fetch: (String, Int) -> ByteArray,
) {
    suspend fun verifiedCreatorIds(): Set<Long> = runInterruptible(NzikDispatchers.DATA) {
        val disk = AtomicFile(File(directory, VerifiedCreatorsFileName))
        fun validated(bytes: ByteArray): Set<Long> {
            val document = Json.decodeFromString<VerifiedCreators>(bytes.decodeToString(throwOnInvalidSequence = true))
            require(document.schemaVersion == 1 && document.githubIds.all { it > 0 })
            return document.githubIds.toSet().also { require(it.size == document.githubIds.size) }
        }
        val bytes = try {
            fetch("catalog/creators/verified.json", ThemeMetadataLimit)
        } catch (error: IOException) {
            return@runInterruptible withThemeCatalogMetadata {
                if (!disk.baseFile.isFile) throw error
                validated(disk.openRead().use { it.readThemeBytes(ThemeMetadataLimit) })
            }
        }
        validated(bytes).also {
            withThemeCatalogMetadata {
                if (!disk.baseFile.isFile || !disk.readFully().contentEquals(bytes)) writeThemeFile(disk, bytes)
            }
        }
    }

    suspend fun creators(): List<CreatorProfile> = runInterruptible(NzikDispatchers.DATA) {
        val index = Json.decodeFromString<CreatorIndex>(
            fetch("catalog/creators/index.json", ThemeMetadataLimit).decodeToString(throwOnInvalidSequence = true),
        )
        require(index.schemaVersion == 1 && index.creators.distinctBy { it.githubId }.size == index.creators.size)
        index.creators.map { entry ->
            require(entry.githubId > 0 && themeStoreSha256Pattern.matches(entry.profileSha256))
            val bytes = fetch("catalog/creators/${entry.githubId}/profile.json?sha=${entry.profileSha256}", ThemeMetadataLimit)
            require(bytes.sha256() == entry.profileSha256)
            Json.decodeFromString<CreatorProfile>(bytes.decodeToString(throwOnInvalidSequence = true)).also {
                require(it.schemaVersion == 1 && it.githubId == entry.githubId && themeStoreLoginPattern.matches(it.login))
                require(it.displayName.isNotBlank() && it.displayName.themeTextLength <= 60 && it.bio.themeTextLength <= 280)
            }
        }
    }

    suspend fun creatorImage(profile: CreatorProfile, media: CreatorMedia): Any? {
        if (media.source == "github") return "https://avatars.githubusercontent.com/u/${profile.githubId}"
        val asset = media.asset ?: return null
        if (media.source != "custom" || !creatorAssetPath.matches(asset.path) || !themeStoreSha256Pattern.matches(asset.sha256)) return null
        return runInterruptible(NzikDispatchers.DATA) {
            val file = File(directory, "${asset.sha256}.${asset.path.substringAfterLast('.')}")
            if (file.isFile && file.inputStream().use { it.readThemeBytes(ThemeStoreImageLimit) }.sha256() == asset.sha256) return@runInterruptible file
            val bytes = fetch("catalog/creators/${profile.githubId}/${asset.path}?sha=${asset.sha256}", ThemeStoreImageLimit)
            require(bytes.sha256() == asset.sha256)
            check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
            withThemeCatalogMetadata { writeThemeFile(AtomicFile(file), bytes) }
            file
        }
    }
}
