package app.n_zik.android.feature.settings.components.appearance.preview.store

import android.content.ActivityNotFoundException
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.components.settings.appearance.preview.catalog.StoreTheme
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeLegacyMaxVersionCode
import app.n_zik.android.components.settings.appearance.preview.catalog.ThemeStoreCatalog
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile
import app.n_zik.android.components.settings.appearance.preview.store.SavedTheme
import app.n_zik.android.data.profiles.preferences.FaceAvatar
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.styling.artistThumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.toast.Toaster
import app.n_zik.android.feature.library.artists.components.ArtistFollowButton
import app.n_zik.android.feature.profiles.screen.ProfileFaceAvatar
import app.n_zik.android.feature.settings.components.appearance.preview.ThemeStoreDownloadQueue
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorAvatar
import app.n_zik.android.feature.settings.components.appearance.preview.creators.CreatorPublicationBell
import app.n_zik.android.feature.settings.components.appearance.preview.creators.localThemeCreatorName
import app.n_zik.android.feature.settings.components.common.controls.OtherInfoSettingsEntry

@Composable
internal fun LocalDetailAuthor(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    builtIn: SavedTheme?,
    shimmer: Boolean,
) {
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
            ProfileFaceAvatar(
                avatar = FaceAvatar.Initials(authorName), faceName = authorName, size = 40.dp,
            )
        }
        val style = typography().s.copy(fontWeight = FontWeight.Bold)
        if (shimmer) StoreLoadingLine(authorName, style)
        else StoreText(authorName, style = style)
        OfficialCreatorBadge(builtIn != null)
    }
}

@Composable
private fun ThemeDetailCreator(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    creator: CreatorProfile?,
    verifiedIds: Set<Long>?,
    shimmer: Boolean,
    modifier: Modifier,
    onOpenCreator: () -> Unit,
) {
    Row(
        modifier.clip(uiRoundnessShape()).clickable(onClick = onOpenCreator),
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
}

@Composable
internal fun PublishedDetailAuthor(
    theme: StoreTheme,
    catalog: ThemeStoreCatalog,
    creator: CreatorProfile?,
    verifiedIds: Set<Long>?,
    shimmer: Boolean,
    ownsPublishedTheme: Boolean,
    followed: Boolean,
    publicationAlerts: Boolean,
    canSetPublicationAlerts: Boolean,
    canWithdraw: Boolean,
    downloaded: SavedTheme?,
    onOpenCreator: () -> Unit,
    onFollow: () -> Unit,
    onTogglePublications: () -> Unit,
    showDialog: (DetailDialog) -> Unit,
) {
    Row(
        modifier = Modifier.padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ThemeDetailCreator(theme, catalog, creator, verifiedIds, shimmer, Modifier.weight(1f), onOpenCreator)
        if (!ownsPublishedTheme) {
            ArtistFollowButton(likeState = true.takeIf { followed }, onClick = onFollow)
            CreatorPublicationBell(publicationAlerts, canSetPublicationAlerts, onTogglePublications)
        }
        ShareStoreTheme(theme)
        if (canWithdraw) {
            StoreIconAction(onClick = { showDialog(DetailDialog.Withdraw) }) {
                DetailIcon(R.drawable.trash, Modifier.size(20.dp), stringResource(R.string.theme_store_withdraw))
            }
        }
        if (downloaded != null) {
            StoreIconAction(onClick = { showDialog(DetailDialog.UpdateSettings) }) {
                DetailIcon(R.drawable.settings, Modifier.size(20.dp), stringResource(R.string.theme_store_update_settings))
            }
        }
    }
}

@Composable
private fun ShareStoreTheme(theme: StoreTheme) {
    val context = LocalContext.current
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
}

@Composable
private fun PublishedThemeDetails(
    theme: StoreTheme,
    builtIn: SavedTheme?,
    reviewRead: StoreReviewRead,
    firstPublication: String?,
    appearance: StoreAppearance?,
    shimmer: Boolean,
    showDialog: (DetailDialog) -> Unit,
) {
    val context = LocalContext.current
    val summaryPending = reviewRead.initialPending
    DetailRow(
        if (summaryPending) stringResource(R.string.theme_store_reviews) else reviewLabel(reviewRead.summary),
        R.drawable.star_brilliant,
        shimmer || summaryPending,
    ) { showDialog(DetailDialog.Reviews) }
    if (builtIn == null) {
        DetailRow(revisionLabel(theme), R.drawable.alternative_version, shimmer) { showDialog(DetailDialog.Revisions) }
    }
    firstPublication?.let { DetailRow(stringResource(R.string.theme_store_published_on, it), R.drawable.calendar, shimmer) }
    DetailRow(
        appearance?.let { Formatter.formatShortFileSize(context, it.size.toLong()) }
            ?: stringResource(R.string.theme_store_size_unavailable),
        R.drawable.download,
        shimmer,
    )
}

@Composable
internal fun ThemeDetailInformation(
    theme: StoreTheme,
    localPackage: Boolean,
    builtIn: SavedTheme?,
    reviewRead: StoreReviewRead,
    firstPublication: String?,
    appearance: ThemeDetailAppearance,
    shimmer: Boolean,
    canReport: Boolean,
    onReport: () -> Unit,
    showDialog: (DetailDialog) -> Unit,
) {
    ThemeCardSurface {
        Column {
            if (!localPackage) {
                PublishedThemeDetails(theme, builtIn, reviewRead, firstPublication, appearance.parsed, shimmer, showDialog)
            }
            if (builtIn == null && appearance.showCompatibility) OtherInfoSettingsEntry(
                title = stringResource(R.string.theme_store_compatibility),
                text = if (appearance.failed) stringResource(R.string.theme_store_appearance_unreadable)
                else compatibilityLabel(appearance.support),
                icon = R.drawable.information,
                shimmerText = shimmer,
            )
            if (canReport) {
                DetailRow(stringResource(R.string.theme_store_report_theme), R.drawable.information, onClick = onReport)
            }
        }
    }
}

private fun themeUpdateTarget(
    theme: StoreTheme,
    library: ThemeStoreLibrary,
    localPackage: Boolean,
    latestTheme: StoreTheme?,
    downloaded: SavedTheme?,
    offline: Boolean,
): Int? = latestTheme?.takeIf {
    !offline && !localPackage && downloaded != null && it.revision > theme.revision &&
        it.supportAt(BuildConfig.VERSION_CODE) == StoreSupport.Supported &&
        library.download("${theme.themeId}:${it.revision}") == null
}?.revision

private fun hasOlderDownload(
    theme: StoreTheme,
    library: ThemeStoreLibrary,
    localPackage: Boolean,
    latestTheme: StoreTheme?,
): Boolean = !localPackage && latestTheme?.revision == theme.revision && library.downloads().any {
        it.theme?.themeId == theme.themeId && it.theme.revision < theme.revision
    }

@Composable
internal fun ThemeDetailActions(
    theme: StoreTheme,
    library: ThemeStoreLibrary,
    localPackage: Boolean,
    builtIn: SavedTheme?,
    latestTheme: StoreTheme?,
    downloaded: SavedTheme?,
    appearance: ThemeDetailAppearance,
    offline: Boolean,
    downloading: Boolean,
    downloadQueue: ThemeStoreDownloadQueue?,
    onRevision: (Int) -> Unit,
    apply: (Set<StoreGroup>) -> Unit,
    showDialog: (DetailDialog) -> Unit,
    undo: @Composable () -> Unit,
) {
    val updateTarget = themeUpdateTarget(theme, library, localPackage, latestTheme, downloaded, offline)
    val isUpdate = hasOlderDownload(theme, library, localPackage, latestTheme)
    Column(
        modifier = Modifier.padding(top = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (appearance.supported && downloaded == null && !localPackage) {
            DownloadThemeButton(theme, downloadQueue, isUpdate, downloading, offline)
        } else if (downloaded != null) {
            if (updateTarget != null) ButtonRow(listOf(DialogButton(
                stringResource(R.string.common_action_update),
                { onRevision(updateTarget) },
                primary = true,
            )))
            if (appearance.supported) ApplyThemeButtons(appearance, showDialog, apply)
            if (builtIn == null) ButtonRow(listOf(DialogButton(
                stringResource(R.string.common_action_delete),
                { showDialog(DetailDialog.Remove) },
                danger = true,
            )))
        }
        undo()
    }
}

@Composable
private fun ApplyThemeButtons(
    appearance: ThemeDetailAppearance,
    showDialog: (DetailDialog) -> Unit,
    apply: (Set<StoreGroup>) -> Unit,
) {
    val hasGroups = appearance.hasGroups
    ButtonRow(listOf(
        DialogButton(stringResource(R.string.theme_store_customize), { showDialog(DetailDialog.Customize) }, enabled = hasGroups),
        DialogButton(stringResource(R.string.common_action_apply), { apply(appearance.parsed?.groups?.keys.orEmpty()) }, primary = true, enabled = hasGroups),
    ))
}

@Composable
private fun DownloadThemeButton(
    theme: StoreTheme,
    downloadQueue: ThemeStoreDownloadQueue?,
    isUpdate: Boolean,
    downloading: Boolean,
    offline: Boolean,
) {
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
}

@Composable
internal fun revisionLabel(theme: StoreTheme): String =
    theme.publishedOn?.let { stringResource(R.string.theme_store_revision_dated, theme.revision, it) }
        ?: stringResource(R.string.theme_store_revision, theme.revision)

@Composable
private fun compatibilityLabel(support: StoreSupport): String = when (support) {
    StoreSupport.Pending -> stringResource(R.string.theme_store_support_pending)
    StoreSupport.RequiresUpdate -> stringResource(R.string.theme_store_support_requires_update)
    StoreSupport.Legacy -> stringResource(R.string.theme_store_support_legacy, ThemeLegacyMaxVersionCode)
    StoreSupport.Supported -> stringResource(R.string.theme_store_support_minimum)
}
