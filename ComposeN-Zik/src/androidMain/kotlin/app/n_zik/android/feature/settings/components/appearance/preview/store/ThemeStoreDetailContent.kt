package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.flowOf
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.archive.BundledThemeId
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.data.profiles.preferences.getActiveProfile
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.buttons.UiTextButton
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.profile.GlassProfilePreferences
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.settings.components.appearance.preview.catalog.expireThemeStoreReviews
import app.n_zik.android.feature.settings.components.appearance.preview.creators.signedInCreatorId
import app.n_zik.android.feature.settings.components.appearance.preview.format.detailCapability
import app.n_zik.android.feature.settings.components.appearance.preview.gallery.ThemePreviewGallery
import app.n_zik.android.feature.settings.components.appearance.preview.rememberThemeStoreDownloadQueue
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

@Composable
internal fun ThemeStoreDetailContent(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    library: ThemeStoreLibrary,
    downloads: List<SavedTheme>,
    retry: Int,
    padding: PaddingValues,
    profileId: String,
    lastSync: Long?,
    localPackage: Boolean,
    builtIn: SavedTheme?,
    scroll: LazyListState,
    modifier: Modifier,
    onRemoved: () -> Unit,
    onRevision: (Int) -> Unit,
    onOpenCreator: () -> Unit,
) {
    val context = LocalContext.current
    val shimmer = forceLoadingShimmerPreview()
    val offline by OfflineMode.rememberEnabled()
    val accountId = signedInCreatorId()
    val verifiedIds = rememberVerifiedCreatorIds(catalog, retry)
    val pendingReports = rememberPendingThemeStoreReports(retry)
    val permissions = DetailPermissions(theme, builtIn, localPackage, offline, accountId, verifiedIds)
    if (themeIsSuspended(theme, localPackage, permissions.official, pendingReports)) {
        SuspendedTheme(padding)
        return
    }
    var reportTheme by rememberSaveable { mutableStateOf(false) }
    if (reportTheme && !offline) {
        ThemeReportDialog(theme, null) { reportTheme = false }
    }
    val creator = rememberThemeAuthor(theme, catalog, retry, localPackage, offline)
    var reviewRetry by remember { mutableIntStateOf(0) }
    val reviewRead = rememberStoreReviews(catalog, theme, !offline && !localPackage, retry, reviewRetry)
    val reviewScroll = rememberScrollState()
    val id = "${theme.themeId}:${theme.revision}"
    val downloaded = builtIn ?: downloads.firstOrNull { it.id == id }
    val appearance = rememberDetailAppearance(theme, catalog, retry, localPackage, builtIn, downloaded)
    val downloadQueue = rememberThemeStoreDownloadQueue(profileId)
    val pendingDownloads by remember(downloadQueue) { downloadQueue?.activeDownloads ?: flowOf(emptySet<String>()) }
        .collectAsStateWithLifecycle(initialValue = emptySet(), context = NzikDispatchers.DATA)
    val downloading = id in pendingDownloads
    val author = remember(theme.author, library, profileId) { DetailAuthorActions(theme, library, profileId) }
    val publications = rememberDetailPublications(theme, catalog, library, downloads, retry, localPackage, offline)
    val canWithdraw = permissions.canWithdraw(publications.history)
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    val onOpenTag: (String?) -> Unit = { selectedTag = it }
    DialogPresence(target = selectedTag) { tag ->
        DefaultDialog(title = storeTagLabel(tag), onDismiss = { selectedTag = null },
            footer = { DetailCloseButton { selectedTag = null } },
        ) { SettingsDescription(theme.description) }
    }
    var dialog by rememberSaveable { mutableStateOf<DetailDialog?>(null) }
    var undo by remember { mutableStateOf<(() -> Unit)?>(null) }
    val apply = rememberThemeApply(theme, profileId, appearance) { undo = it }
    val showDialog: (DetailDialog) -> Unit = { dialog = it }
    ThemeDetailDialogs(
        dialog, theme, catalog, library, profileId, id, localPackage, canWithdraw, publications.revisions,
        appearance, offline, shimmer, reviewRead, reviewScroll,
        onRetryReview = {
            expireThemeStoreReviews(theme)
            reviewRetry++
        },
        apply = apply,
        onRemoved = onRemoved,
        onRevision = onRevision,
        dismiss = { dialog = null },
    )
    LazyColumn(
        state = scroll,
        modifier = modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        themeDetailHeader(theme, catalog, lastSync, retry, shimmer, onOpenTag)
        if (localPackage) item {
            LocalDetailAuthor(theme, catalog, builtIn, shimmer)
        } else item {
            PublishedDetailAuthor(
                theme, catalog, creator, verifiedIds, shimmer, permissions.ownsPublishedTheme, author.followed,
                author.publicationAlerts,
                !offline && publications.catalog != null, canWithdraw, downloaded, onOpenCreator,
                onFollow = { author.toggleFollow(context) },
                onTogglePublications = { author.togglePublications(publications.catalog) },
                showDialog = showDialog,
            )
        }
        item {
            ThemeDetailInformation(
                theme, localPackage, builtIn, reviewRead, publications.firstPublication, appearance, shimmer,
                canReport = permissions.canReport(publications.history),
                onReport = { reportTheme = true },
                showDialog = showDialog,
            )
        }
        item {
            ThemeDetailActions(
                theme, library, localPackage, builtIn, publications.history.latest, downloaded, appearance,
                offline, downloading, downloadQueue, onRevision, apply, showDialog,
            ) {
                undo?.let { restore ->
                    UiTextButton(onClick = {
                        if (getActiveProfile(context) == profileId) {
                            restore()
                            Toaster.i(R.string.theme_store_undo_success)
                        }
                        undo = null
                    }) { StoreText(stringResource(R.string.theme_store_undo)) }
                }
            }
        }
    }
}

private fun LazyListScope.themeDetailHeader(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    lastSync: Long?,
    retry: Int,
    shimmer: Boolean,
    onOpenTag: (String?) -> Unit,
) {
    item { DetailHeader() }
    lastSync?.let { timestamp ->
        item(key = "detail-last-sync") { StoreLastSync(timestamp) }
    }
    item { ThemePreviewGallery(theme, catalog, retry) }
    item {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f, fill = false)) {
                val style = typography().xxl.copy(fontWeight = FontWeight.Bold)
                if (shimmer) StoreLoadingLine(theme.title, style)
                else StoreText(theme.title, style = style)
            }
        }
    }
    item {
        val style = typography().xxs.copy(color = colorPalette().textSecondary)
        if (shimmer) StoreLoadingLine(theme.description, style, maxLines = Int.MAX_VALUE)
        else BasicText(theme.description, style = style)
    }
    if (theme.tags.isNotEmpty()) {
        item {
            ThemeDetailTags(theme, shimmer = shimmer, onSelect = onOpenTag)
        }
    }
}

internal class ThemeDetailAppearance(
    val parsed: StoreAppearance?,
    val failed: Boolean,
    val support: StoreSupport,
    val appVersion: Int,
    val stock: Boolean,
) {
    val supported get() = support == StoreSupport.Supported
    val hasGroups get() = parsed?.groups?.isNotEmpty() == true
    val showCompatibility get() = parsed != null || failed || !supported
}

@Composable
private fun rememberDetailAppearance(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    retry: Int,
    localPackage: Boolean,
    builtIn: SavedTheme?,
    downloaded: SavedTheme?,
): ThemeDetailAppearance {
    val appVersion = theme.detailCapability(
        BuildConfig.VERSION_CODE,
        BuildConfig.DEBUG,
        downloaded.takeIf { localPackage && builtIn == null },
    )
    val isStock = builtIn?.theme == theme && theme.themeId == BundledThemeId
    val manifestSupport = theme.supportAt(appVersion)
    var appearance by remember(theme.appearance, downloaded) { mutableStateOf<StoreAppearance?>(null) }
    var appearanceFailed by remember(theme.appearance, downloaded) { mutableStateOf(false) }
    LaunchedEffect(theme, catalog, retry, downloaded, manifestSupport) {
        if (manifestSupport == StoreSupport.Supported) {
            val loaded = loadDetail("appearance") { catalog.appearance(theme, downloaded) }
            appearance = loaded
            appearanceFailed = loaded == null
        }
    }
    val support = if (appearance?.minimumVersionCode?.let { appVersion < it } == true) {
        StoreSupport.RequiresUpdate
    } else manifestSupport
    return ThemeDetailAppearance(appearance, appearanceFailed, support, appVersion, isStock)
}

private class ThemeDetailPublications(
    val catalog: List<StoreTheme>?,
    val history: ThemeRevisionHistory,
    val firstPublication: String?,
    val revisions: List<StoreTheme>,
)

@Composable
private fun rememberDetailPublications(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    library: ThemeStoreLibrary,
    downloads: List<SavedTheme>,
    retry: Int,
    localPackage: Boolean,
    offline: Boolean,
): ThemeDetailPublications {
    val publicationCatalog by produceState<List<StoreTheme>?>(null, catalog, retry) {
        if (!localPackage) value = catalog.cached() ?: if (offline) null else loadDetail("catalog for publication alerts") { catalog.refresh() }
    }
    val history = remember(theme, publicationCatalog) { ThemeRevisionHistory(theme, publicationCatalog.orEmpty()) }
    val firstPublication by produceState(theme.publishedOn.takeIf { theme.revision == 1 }, theme, catalog, retry) {
        if (theme.revision > 1 && !localPackage) {
            value = library.download("${theme.themeId}:1")?.theme?.publishedOn
                ?: if (offline) null else loadDetail("first publication date") { catalog.firstPublicationDate(theme) }
        }
    }
    val revisions = remember(history, offline, downloads) { history.available(downloads, offline) }
    return ThemeDetailPublications(publicationCatalog, history, firstPublication, revisions)
}

@Composable
private fun rememberThemeAuthor(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    retry: Int,
    localPackage: Boolean,
    offline: Boolean,
): CreatorProfile? {
    val creator by produceState<CreatorProfile?>(null, theme.author, catalog, retry) {
        if (offline || localPackage) return@produceState
        value = loadDetail("creator") { catalog.creators().firstOrNull { it.githubId == theme.author.githubId } }
    }
    return creator
}

@Composable
private fun SuspendedTheme(padding: PaddingValues) {
    Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(120.dp)) { StorePreviewImage(null, null, showImageRim = false) }
        SettingsDescription(stringResource(R.string.theme_store_report_theme_suspended))
    }
}

private fun themeIsSuspended(
    theme: StoreTheme,
    localPackage: Boolean,
    official: Boolean,
    pendingReports: Set<String>,
): Boolean = !localPackage && !official && "${theme.themeId}:theme" in pendingReports

@Composable
private fun rememberThemeApply(
    theme: StoreTheme,
    profileId: String,
    appearance: ThemeDetailAppearance,
    onApplied: (() -> Unit) -> Unit,
): (Set<StoreGroup>) -> Unit {
    val context = LocalContext.current
    return { groups ->
        if (getActiveProfile(context) == profileId) {
            val settings = appearance.parsed?.selectedSettings(
                theme, appearance.appVersion, groups, bundled = appearance.stock,
            )
            if (settings != null) {
                val restore = settings.applyTo(
                    context.preferences,
                    GlassProfilePreferences.preferences(context, profileId),
                    DataStoreUtils.prefs(context),
                )
                onApplied(restore)
                Toaster.i(R.string.theme_store_applied)
            }
        }
    }
}

private class DetailAuthorActions(
    private val theme: StoreTheme,
    private val library: ThemeStoreLibrary,
    private val profileId: String,
) {
    var followed by mutableStateOf(library.follows().any { it.githubId == theme.author.githubId })
        private set
    var publicationAlerts by mutableStateOf(library.publicationsEnabled(theme.author.githubId))
        private set

    fun toggleFollow(context: Context) {
        if (getActiveProfile(context) == profileId) {
            followed = !followed
            library.setFollowed(theme.author, followed)
            Toaster.i(if (followed) R.string.theme_store_followed else R.string.theme_store_unfollowed)
        }
    }

    fun togglePublications(current: List<StoreTheme>?) {
        if (current == null) return
        publicationAlerts = !publicationAlerts
        library.setPublicationsEnabled(theme.author.githubId, publicationAlerts, current)
    }
}

private class DetailPermissions(
    theme: StoreTheme,
    builtIn: SavedTheme?,
    localPackage: Boolean,
    private val offline: Boolean,
    accountId: Long?,
    private val verifiedIds: Set<Long>?,
) {
    val ownsPublishedTheme = !localPackage && accountId != null && accountId == theme.author.githubId
    val official = builtIn != null || verifiedIds?.contains(theme.author.githubId) == true
    fun canWithdraw(history: ThemeRevisionHistory) = ownsPublishedTheme && !offline && history.latest != null
    fun canReport(history: ThemeRevisionHistory) = !offline && verifiedIds != null && !official && history.latest != null
}

/** Keep the viewed revision first on collisions, then the catalog, then local downloads. */
internal class ThemeRevisionHistory(private val current: StoreTheme, catalog: List<StoreTheme>) {
    private val published = catalog.filter { it.themeId == current.themeId }
    val latest = published.maxByOrNull { it.revision }

    fun available(downloads: List<SavedTheme>, offline: Boolean): List<StoreTheme> {
        val saved = downloads.mapNotNull { it.theme?.takeIf { theme -> theme.themeId == current.themeId } }
        val visible = if (offline) emptyList() else published
        return (listOf(current) + visible + saved).distinctBy { it.revision }.sortedByDescending { it.revision }
    }
}
