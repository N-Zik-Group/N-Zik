package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.buttons.UiRetryButton
import app.n_zik.android.design.glass.policy.defaultGlassQuality
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.feature.settings.components.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.feature.settings.components.appearance.preview.format.encodeThemeAppearance
import app.n_zik.android.feature.settings.components.appearance.preview.format.portableBurgerKeys
import app.n_zik.android.feature.settings.components.appearance.preview.format.themeAppearanceSchemaFor
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreSupport
import app.n_zik.android.feature.settings.components.appearance.preview.store.ThemeStoreLibrary
import app.n_zik.android.feature.settings.components.appearance.preview.store.supportAt
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

internal data class ThemeSubmissionRevision(val editBase: StoreTheme?, val nextRevision: Int)

internal fun themeSubmissionRevision(
    published: List<StoreTheme>,
    themeId: String,
    creatorId: Long?,
    appVersionCode: Int,
): ThemeSubmissionRevision {
    val revisions = published.filter { it.themeId == themeId }
    val editBase = revisions.filter {
        it.author.githubId == creatorId && it.supportAt(appVersionCode) == StoreSupport.Supported
    }.maxByOrNull(StoreTheme::revision)
    return ThemeSubmissionRevision(editBase, (revisions.maxOfOrNull(StoreTheme::revision) ?: 0) + 1)
}

@Composable
internal fun ThemeSubmissionPage(navController: NavController, themeId: String) {
    val context = LocalContext.current
    val profileId = getActiveProfile(context)
    val localKey = themeId.takeIf { it.startsWith("local:") }?.removePrefix("local:")
    val library = remember(context, profileId) { ThemeStoreLibrary(context.preferences) }
    val localTheme = rememberLocalEditorTheme(profileId, localKey, library)
    val creatingLocal = themeId == "local-new"
    val localOnly = creatingLocal || localKey != null
    val catalog = remember(context, localOnly) { themeStoreCatalog(context, localOnly) }
    val published = rememberPublishedThemes(catalog, localOnly)
    val ownId = if (localOnly) null else signedInCreatorId()
    var creatorRetry by remember(themeId) { mutableIntStateOf(0) }
    val publishedCreator = rememberPublishedCreator(catalog, localOnly, ownId, creatorRetry)
    val submission = remember(published, themeId, ownId) {
        themeSubmissionRevision(published.orEmpty(), themeId, ownId, BuildConfig.VERSION_CODE)
    }
    val existing = localTheme?.theme ?: submission.editBase
    val revision = localTheme?.theme?.revision ?: submission.nextRevision
    var appearanceRetry by remember(themeId) { mutableIntStateOf(0) }
    val publishedAppearance by rememberPublishedAppearance(catalog, existing, localOnly, appearanceRetry)
    val title = themeSubmissionTitle(themeId, localKey)
    Skeleton(navController = navController, topInsetHandledByContent = true,
        capturePageGlassBackdrop = false,
        navBarContent = { item -> item(0, title, R.drawable.ui) }) {
        val padding = rememberPageChromeContentPadding(PaddingValues(top = 12.dp))
        val loaded = published
        val initial = publishedAppearance
        if (loaded == null || publishedCreator == null || awaitingAppearance(localOnly, existing, initial)) {
            ThemeSubmissionLoading(padding) { navController.popBackStack() }
        } else if (requiresPublishedCreator(localOnly, themeId, publishedCreator)) {
            val message = if (publishedCreator.isFailure) R.string.theme_store_catalog_unavailable
            else R.string.theme_store_published_creator_required
            SubmissionRetry(padding, message) { creatorRetry++ }
        } else if (initial?.isFailure == true) {
            SubmissionRetry(padding, R.string.theme_store_catalog_unavailable) { appearanceRetry++ }
        } else if (canOpenThemeForm(creatingLocal, themeId, existing)) {
            ThemeSubmissionForm(
                existing,
                revision,
                loaded,
                padding,
                localOnly,
                localTheme,
                publishedCreator.getOrNull() == true,
                initialAppearance = localTheme?.document ?: initial?.getOrNull(),
                currentAppearance = { currentSubmissionAppearance(context, profileId) },
                onLocalSaved = { saved ->
                    check(getActiveProfile(context) == profileId)
                    if (creatingLocal) library.save(saved)
                    else library.saveLocalEdit(checkNotNull(localTheme), saved)
                },
                dismiss = { navController.popBackStack() }
            )
        } else {
            Text(stringResource(R.string.theme_store_catalog_unavailable), Modifier.padding(padding))
        }
    }
}

@Composable
private fun rememberLocalEditorTheme(
    profileId: String,
    localKey: String?,
    library: ThemeStoreLibrary,
): SavedTheme? {
    val localThemeSnapshot by rememberSaveable(profileId, localKey) {
        mutableStateOf(localKey?.let(library::download)?.takeIf { it.imported }?.let {
            Json.encodeToString(SavedTheme.serializer(), it)
        })
    }
    return remember(localThemeSnapshot) {
        localThemeSnapshot?.let { Json.decodeFromString(SavedTheme.serializer(), it) }
    }
}

@Composable
private fun rememberPublishedThemes(
    catalog: ThemeStoreCatalog,
    localOnly: Boolean,
): List<StoreTheme>? {
    return if (localOnly) emptyList() else produceState<List<StoreTheme>?>(null, catalog) {
        value = try {
            catalog.refreshForEditing()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not load all catalog editions")
            catalog.cachedForEditing()
        }
    }.value
}

@Composable
private fun rememberPublishedCreator(
    catalog: ThemeStoreCatalog,
    localOnly: Boolean,
    ownId: Long?,
    creatorRetry: Int,
): Result<Boolean>? {
    if (localOnly) return Result.success(true)
    return produceState<Result<Boolean>?>(null, catalog, ownId, creatorRetry) {
        value = null
        value = try {
            Result.success(catalog.creators().any { it.githubId == ownId })
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Timber.tag("ThemeStore").w(error, "Could not verify published creator profile")
            Result.failure(error)
        }
    }.value
}

@Composable
private fun rememberPublishedAppearance(
    catalog: ThemeStoreCatalog,
    existing: StoreTheme?,
    localOnly: Boolean,
    appearanceRetry: Int,
): State<Result<String>?> {
    return produceState<Result<String>?>(null, existing, localOnly, appearanceRetry) {
        value = null
        val revision = existing
        if (!localOnly && revision != null) {
            value = try {
                Result.success(catalog.download(revision))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ThemeStore").w(error, "Could not load published theme for editing")
                Result.failure(error)
            }
        }
    }
}

@Composable
private fun themeSubmissionTitle(themeId: String, localKey: String?): String {
    return stringResource(when (themeId) {
        "local-new" -> R.string.theme_store_create_local
        "new" -> R.string.theme_store_creator_publish_theme
        else -> if (localKey != null) R.string.theme_store_edit_local else R.string.theme_store_creator_edit_theme
    })
}

private fun currentSubmissionAppearance(context: Context, profileId: String): String {
    val preferences = context.preferences.all +
        DataStoreUtils.prefs(context).all.filterKeys { it in portableBurgerKeys }
    val glass = GlassProfilePreferences.preferences(context, profileId).all
    return encodeThemeAppearance(
        preferences,
        glass,
        schemaVersion = themeAppearanceSchemaFor(BuildConfig.VERSION_CODE, preferences, glass),
        defaultGlassQuality = defaultGlassQuality(
            Build.VERSION.SDK_INT,
            context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true,
        ),
    )
}

@Composable
private fun SubmissionRetry(
    padding: PaddingValues,
    message: Int,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(padding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SettingsDescription(stringResource(message))
        UiRetryButton(onClick = onRetry)
    }
}

private fun awaitingAppearance(localOnly: Boolean, existing: StoreTheme?, initial: Result<String>?): Boolean =
    !localOnly && existing != null && initial == null

private fun requiresPublishedCreator(localOnly: Boolean, themeId: String, creator: Result<Boolean>): Boolean =
    !localOnly && themeId == "new" && creator.getOrNull() != true

private fun canOpenThemeForm(creatingLocal: Boolean, themeId: String, existing: StoreTheme?): Boolean {
    return creatingLocal || themeId == "new" || existing != null
}
