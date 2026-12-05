package app.n_zik.android.components.settings.appearance.preview

import android.content.ActivityNotFoundException
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.flowOf

import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.artistThumbnailShape
import app.n_zik.android.colorPalette
import app.n_zik.android.components.artist.ArtistFollowButton
import app.n_zik.android.components.dialog.common.ButtonRow
import app.n_zik.android.components.dialog.common.DefaultDialog
import app.n_zik.android.components.dialog.common.DialogButton
import app.n_zik.android.components.dialog.common.DialogButtonPlacement
import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.glass.GlassProfilePreferences
import app.n_zik.android.components.settings.common.OtherInfoSettingsEntry
import app.n_zik.android.components.settings.common.SettingsDescription
import app.n_zik.android.components.ui.UiTextButton
import app.n_zik.android.core.network.OfflineMode
import app.n_zik.android.core.utils.Toaster
import app.n_zik.android.typography
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.uiRoundnessShape
import app.n_zik.android.utils.FaceAvatar
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.getActiveProfile
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.shimmerEffect

private enum class DetailDialog { Customize, Reviews, Revisions, Remove, UpdateSettings, Withdraw }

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
    val ownsPublishedTheme = !localPackage && accountId != null && accountId == theme.author.githubId
    val verifiedIds = rememberVerifiedCreatorIds(catalog, retry)
    val pendingReports = rememberPendingThemeStoreReports(retry)
    val official = builtIn != null || verifiedIds?.contains(theme.author.githubId) == true
    if (!localPackage && !official && "${theme.themeId}:theme" in pendingReports) {
        Column(Modifier.fillMaxSize().padding(padding), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(120.dp)) { StorePreviewImage(null, null, showImageRim = false) }
            SettingsDescription(stringResource(R.string.theme_store_report_theme_suspended))
        }
        return
    }
    var reportTheme by rememberSaveable { mutableStateOf(false) }
    if (reportTheme && !offline) {
        ThemeReportDialog(theme, null) { reportTheme = false }
    }
    val creator by produceState<CreatorProfile?>(null, theme.author, catalog, retry) {
        if (offline || localPackage) return@produceState
        value = loadDetail("creator") { catalog.creators().firstOrNull { it.githubId == theme.author.githubId } }
    }
    var reviewRetry by remember { mutableIntStateOf(0) }
    val reviewRead = rememberStoreReviews(catalog, theme, !offline && !localPackage, retry, reviewRetry)
    val reviews = reviewRead.summary
    val reviewScroll = rememberScrollState()
    val id = "${theme.themeId}:${theme.revision}"
    val downloaded = builtIn ?: downloads.firstOrNull { it.id == id }
    val appVersion = BuildConfig.VERSION_CODE
    val isStock = builtIn?.theme == theme && theme.themeId == BundledThemeId
    val manifestSupport = theme.supportAt(appVersion)
    var appearance by remember(theme.appearance) { mutableStateOf<StoreAppearance?>(null) }
    var appearanceFailed by remember(theme.appearance) { mutableStateOf(false) }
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
    val supported = support == StoreSupport.Supported
    val downloadQueue = rememberThemeStoreDownloadQueue(profileId)
    val pendingDownloads by remember(downloadQueue) { downloadQueue?.activeDownloads ?: flowOf(emptySet<String>()) }
        .collectAsStateWithLifecycle(initialValue = emptySet(), context = NzikDispatchers.DATA)
    val downloading = id in pendingDownloads
    var followed by remember { mutableStateOf(library.follows().any { it.githubId == theme.author.githubId }) }
    var publicationAlerts by remember(library, theme.author) { mutableStateOf(library.publicationsEnabled(theme.author.githubId)) }
    val publicationCatalog by produceState<List<StoreTheme>?>(null, catalog, retry) {
        if (!localPackage) value = catalog.cached() ?: if (offline) null else loadDetail("catalog for publication alerts") { catalog.refresh() }
    }
    val canWithdraw = ownsPublishedTheme && !offline && publicationCatalog?.any { it.themeId == theme.themeId } == true
    val firstPublication by produceState(theme.publishedOn.takeIf { theme.revision == 1 }, theme, catalog, retry) {
        if (theme.revision > 1 && !localPackage) {
            value = library.download("${theme.themeId}:1")?.theme?.publishedOn
                ?: if (offline) null else loadDetail("first publication date") { catalog.firstPublicationDate(theme) }
        }
    }
    val revisions by produceState(listOf(theme), catalog, theme, retry, publicationCatalog, downloads) {
        val indexed = if (offline) emptyList() else publicationCatalog.orEmpty().filter { it.themeId == theme.themeId }
        val saved = downloads.mapNotNull { it.theme?.takeIf { savedTheme -> savedTheme.themeId == theme.themeId } }
        value = (listOf(theme) + indexed + saved).distinctBy { it.revision }.sortedByDescending { it.revision }
    }
    var selectedTag by rememberSaveable { mutableStateOf<String?>(null) }
    val onOpenTag: (String?) -> Unit = { selectedTag = it }
    DialogPresence(target = selectedTag) { tag ->
        DefaultDialog(title = storeTagLabel(tag), onDismiss = { selectedTag = null },
            footer = { DetailCloseButton { selectedTag = null } },
        ) { SettingsDescription(theme.description) }
    }
    var dialog by rememberSaveable { mutableStateOf<DetailDialog?>(null) }
    var updateMode by remember(library, theme.themeId) { mutableStateOf(library.updateMode(theme.themeId)) }
    var undo by remember { mutableStateOf<(() -> Unit)?>(null) }
    val dismiss = { dialog = null }
    val apply: (Set<StoreGroup>) -> Unit = { groups ->
        if (getActiveProfile(context) == profileId) {
            appearance?.selectedSettings(theme, appVersion, groups, bundled = isStock)?.let { settings ->
                undo = settings.applyTo(
                    context.preferences,
                    GlassProfilePreferences.preferences(context, profileId),
                    app.n_zik.android.utils.DataStoreUtils.prefs(context),
                )
                Toaster.i(R.string.theme_store_applied)
            }
        }
    }
    DialogPresence(target = dialog.takeUnless { it == DetailDialog.Withdraw && !canWithdraw }) { visibleDialog ->
        when (visibleDialog) {
            DetailDialog.Customize -> if (supported) appearance?.let { parsed ->
                ThemeCustomizeDialog(
                    groups = parsed.groups,
                    compatibilityNotice = null,
                    dismiss = dismiss,
                ) { selection ->
                    apply(selection)
                    dismiss()
                }
            }
            DetailDialog.Reviews -> {
                ThemeReviewsDialog(theme, reviewRead, catalog, offline, reviewScroll, {
                    expireThemeStoreReviews(theme)
                    reviewRetry++
                }, dismiss)
            }
            DetailDialog.UpdateSettings -> ValueSelectorDialog(
                title = stringResource(R.string.theme_store_update_settings),
                titleSecondary = stringResource(R.string.theme_store_update_apply_manually),
                selectedValue = updateMode,
                values = ThemeUpdateMode.entries,
                onDismiss = dismiss,
                onValueSelected = { mode ->
                    if (getActiveProfile(context) == profileId) {
                        library.setUpdateMode(theme.themeId, mode)
                        updateMode = mode
                    }
                },
                valueText = { mode ->
                    stringResource(when (mode) {
                        ThemeUpdateMode.AutoDownload -> R.string.theme_store_update_auto_download
                        ThemeUpdateMode.Notify -> R.string.theme_store_update_notify_only
                        ThemeUpdateMode.Off -> R.string.theme_store_update_off
                    })
                },
            )
            DetailDialog.Revisions -> DefaultDialog(
                title = stringResource(R.string.theme_store_choose_revision),
                onDismiss = dismiss,
                footer = { DetailCloseButton(dismiss) },
            ) {
                revisions.forEach { revision ->
                    DetailRow(revisionLabel(revision), R.drawable.alternative_version, shimmer) {
                        dismiss()
                        if (revision.revision != theme.revision) onRevision(revision.revision)
                    }
                }
            }
            DetailDialog.Withdraw -> {
                ThemeWithdrawalDialog(theme, profileId, dismiss)
            }
            DetailDialog.Remove -> DefaultDialog(
                title = stringResource(R.string.theme_store_remove_title),
                onDismiss = dismiss,
                footer = {
                    ButtonRow(listOf(
                        DialogButton(stringResource(R.string.common_action_cancel), dismiss,
                            placement = DialogButtonPlacement.Start),
                        DialogButton(stringResource(R.string.common_action_delete), {
                            if (getActiveProfile(context) == profileId) {
                                library.removeDownload(id)
                                Toaster.s(R.string.theme_store_remove_done)
                                if (localPackage) onRemoved()
                            }
                            dismiss()
                        }, danger = true, placement = DialogButtonPlacement.End),
                    ))
                },
            ) {
                SettingsDescription(stringResource(R.string.theme_store_remove_confirm))
            }
        }
    }
    LazyColumn(
        state = scroll,
        modifier = modifier.fillMaxSize(),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(10.dp),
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
        if (localPackage) item {
            val authorName = localThemeCreatorName(theme)
            Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (shimmer) {
                    Spacer(Modifier.size(40.dp).clip(artistThumbnailShape()).shimmerEffect())
                } else if (builtIn != null) {
                    Icon(painterResource(R.drawable.ic_launcher_box), null,
                        Modifier.size(40.dp).clip(uiRoundnessShape()), tint = Color.Unspecified)
                } else if (theme.author.githubId > 0) {
                    CreatorAvatar(null, theme.author, catalog, 40.dp)
                } else {
                    app.n_zik.android.components.ui.screens.profiles.ProfileFaceAvatar(
                        avatar = FaceAvatar.Initials(authorName), faceName = authorName, size = 40.dp,
                    )
                }
                val style = typography().s.copy(fontWeight = FontWeight.Bold)
                if (shimmer) StoreLoadingLine(authorName, style)
                else StoreText(authorName, style = style)
                OfficialCreatorBadge(builtIn != null)
            }
        }
        if (!localPackage) item {
            Row(
                modifier = Modifier.padding(vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    Modifier.weight(1f).clip(uiRoundnessShape()).clickable(onClick = onOpenCreator),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (shimmer) Spacer(Modifier.size(40.dp).clip(artistThumbnailShape()).shimmerEffect())
                    else CreatorAvatar(creator, theme.author, catalog, 40.dp)
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(Modifier.weight(1f, fill = false)) {
                                val name = creator?.displayName ?: theme.author.login
                                val style = typography().s.copy(fontWeight = FontWeight.Bold)
                                if (shimmer) StoreLoadingLine(name, style)
                                else StoreText(name, style = style)
                            }
                            OfficialCreatorBadge(verifiedIds?.contains(theme.author.githubId) == true)
                        }
                        val handle = "@${theme.author.login}"
                        if (shimmer) StoreLoadingLine(handle, typography().xs)
                        else StoreText(handle, secondary = true, style = typography().xs)
                    }
                }
                if (!ownsPublishedTheme) {
                ArtistFollowButton(likeState = true.takeIf { followed }, onClick = {
                    if (getActiveProfile(context) == profileId) {
                        followed = !followed
                        library.setFollowed(theme.author, followed)
                        Toaster.i(if (followed) R.string.theme_store_followed else R.string.theme_store_unfollowed)
                    }
                })
                CreatorPublicationBell(publicationAlerts, !offline && publicationCatalog != null) {
                    publicationCatalog?.let { current ->
                        publicationAlerts = !publicationAlerts
                        library.setPublicationsEnabled(theme.author.githubId, publicationAlerts, current)
                    }
                }
                }
                val shareLabel = stringResource(R.string.theme_store_share)
                StoreIconAction(
                    onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                            .putExtra(Intent.EXTRA_TEXT, "nzik://theme/${theme.themeId}/${theme.revision}")
                        try {
                            context.startActivity(Intent.createChooser(send, shareLabel))
                        } catch (error: ActivityNotFoundException) {
                            Toaster.e(R.string.theme_store_share_failed)
                        }
                    },
                ) {
                    DetailIcon(R.drawable.share_social, Modifier.size(20.dp), shareLabel)
                }
                if (canWithdraw) {
                    StoreIconAction(onClick = { dialog = DetailDialog.Withdraw }) {
                        DetailIcon(R.drawable.trash, Modifier.size(20.dp), stringResource(R.string.theme_store_withdraw))
                    }
                }
                if (downloaded != null) {
                    StoreIconAction(onClick = { dialog = DetailDialog.UpdateSettings }) {
                        DetailIcon(R.drawable.settings, Modifier.size(20.dp), stringResource(R.string.theme_store_update_settings))
                    }
                }
            }
        }
        item {
            ThemeCardSurface {
                Column {
                    if (!localPackage) {
                        val summaryPending = reviewRead.initialPending
                        DetailRow(
                            if (summaryPending) stringResource(R.string.theme_store_reviews) else reviewLabel(reviews),
                            R.drawable.star_brilliant,
                            shimmer || summaryPending,
                        ) { dialog = DetailDialog.Reviews }
                        if (builtIn == null) {
                            DetailRow(revisionLabel(theme), R.drawable.alternative_version, shimmer) { dialog = DetailDialog.Revisions }
                        }
                        firstPublication?.let { DetailRow(stringResource(R.string.theme_store_published_on, it), R.drawable.calendar, shimmer) }
                        DetailRow(
                            appearance?.let { Formatter.formatShortFileSize(context, it.size.toLong()) }
                                ?: stringResource(R.string.theme_store_size_unavailable),
                            R.drawable.download,
                            shimmer,
                        )
                    }
                    if (builtIn == null && (appearance != null || appearanceFailed || !supported)) OtherInfoSettingsEntry(
                        title = stringResource(R.string.theme_store_compatibility),
                        text = if (appearanceFailed) stringResource(R.string.theme_store_appearance_unreadable)
                        else compatibilityLabel(support),
                        icon = R.drawable.information,
                        shimmerText = shimmer,
                    )
                    if (!offline && verifiedIds != null && !official && publicationCatalog.orEmpty().any { it.themeId == theme.themeId }) {
                        DetailRow(stringResource(R.string.theme_store_report_theme), R.drawable.information) {
                            reportTheme = true
                        }
                    }
                }
            }
        }
        item {
            val hasGroups = appearance?.groups?.isNotEmpty() == true
            val latestTheme = publicationCatalog.orEmpty().filter { it.themeId == theme.themeId }
                .maxByOrNull { it.revision }
            val updateTarget = latestTheme?.takeIf {
                !offline && !localPackage && downloaded != null && it.revision > theme.revision &&
                    it.supportAt(appVersion) == StoreSupport.Supported &&
                    library.download("${theme.themeId}:${it.revision}") == null
            }?.revision
            val isUpdate = !localPackage && latestTheme?.revision == theme.revision && library.downloads().any {
                it.theme?.themeId == theme.themeId && it.theme.revision < theme.revision
            }
            Column(
                modifier = Modifier.padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (supported && downloaded == null && !localPackage) {
                    ButtonRow(listOf(DialogButton(
                        stringResource(when {
                            downloading -> R.string.theme_store_downloading
                            isUpdate -> R.string.common_action_update
                            else -> R.string.theme_store_download
                        }),
                        { downloadQueue?.enqueue(theme) },
                        enabled = !downloading && !offline && downloadQueue != null,
                        primary = true,
                    )))
                } else if (downloaded != null) {
                    if (updateTarget != null) ButtonRow(listOf(DialogButton(
                        stringResource(R.string.common_action_update),
                        { onRevision(updateTarget) },
                        primary = true,
                    )))
                    if (supported) ButtonRow(listOf(
                        DialogButton(stringResource(R.string.theme_store_customize), { dialog = DetailDialog.Customize }, enabled = hasGroups),
                        DialogButton(stringResource(R.string.common_action_apply), { apply(appearance?.groups?.keys.orEmpty()) }, primary = true, enabled = hasGroups),
                    ))
                    if (builtIn == null) ButtonRow(listOf(DialogButton(
                        stringResource(R.string.common_action_delete),
                        { dialog = DetailDialog.Remove },
                        danger = true,
                    )))
                }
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

@Composable
private fun revisionLabel(theme: StoreTheme): String =
    theme.publishedOn?.let { stringResource(R.string.theme_store_revision_dated, theme.revision, it) }
        ?: stringResource(R.string.theme_store_revision, theme.revision)

@Composable
private fun compatibilityLabel(support: StoreSupport): String = when (support) {
    StoreSupport.Pending -> stringResource(R.string.theme_store_support_pending)
    StoreSupport.RequiresUpdate -> stringResource(R.string.theme_store_support_requires_update)
    StoreSupport.Legacy -> stringResource(R.string.theme_store_support_legacy, ThemeLegacyMaxVersionCode)
    StoreSupport.Supported -> stringResource(R.string.theme_store_support_minimum)
}

@Composable
private fun DetailCloseButton(dismiss: () -> Unit) {
    ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), dismiss, danger = true)))
}

@Composable
private fun ThemeCustomizeDialog(
    groups: Map<StoreGroup, ThemeSettings>,
    compatibilityNotice: String?,
    dismiss: () -> Unit,
    onApply: (Set<StoreGroup>) -> Unit,
) {
    var selected by remember(groups) { mutableStateOf(groups.keys) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val canApply = selected.isNotEmpty() && compatibilityNotice == null
    DefaultDialog(
        title = stringResource(R.string.theme_store_customize),
        onDismiss = dismiss,
        footer = {
            ButtonRow(listOf(
                DialogButton(stringResource(R.string.common_action_cancel), dismiss, danger = true),
                DialogButton(
                    stringResource(R.string.common_action_apply),
                    { onApply(selected) },
                    primary = true,
                    enabled = canApply,
                ),
            ))
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsDescription(stringResource(R.string.theme_store_choose_groups))
            StoreGroup.entries.forEach { group ->
                val (label, icon) = when (group) {
                    StoreGroup.Colors -> R.string.theme_store_group_colors to R.drawable.color_palette
                    StoreGroup.PlayerAndQueue -> R.string.theme_store_group_player_queue to R.drawable.musical_notes
                    StoreGroup.Glass -> R.string.theme_store_preview_glass to R.drawable.sparkles
                    StoreGroup.Font -> R.string.theme_store_group_font to R.drawable.text
                    StoreGroup.Navigation -> R.string.theme_store_group_navigation to R.drawable.arrow_forward
                    StoreGroup.PageLayout -> R.string.theme_store_group_layout to R.drawable.sort_grid
                    StoreGroup.Lyrics -> R.string.theme_store_group_lyrics to R.drawable.song_lyrics
                    StoreGroup.Animations -> R.string.theme_store_group_animations to R.drawable.star_brilliant
                }
                ThemeSettingsCategoryRow(
                    label, icon, groups[group], group in selected, expanded == group.name,
                    onCheckedChange = { checked -> selected = if (checked) selected + group else selected - group },
                    onExpand = { expanded = if (expanded == group.name) null else group.name },
                )
            }
            SettingsDescription(stringResource(R.string.theme_store_customize_description))
            compatibilityNotice?.let { SettingsDescription(it) }
        }
    }
}
