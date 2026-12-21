package app.n_zik.android.feature.settings.components.appearance.preview.creators

import java.util.concurrent.ConcurrentHashMap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.ViewModel
import androidx.navigation.NavController
import kotlinx.coroutines.launch
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.app.navigation.scaffold.Skeleton
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.components.settings.appearance.preview.catalog.themeStoreCatalog
import app.n_zik.android.feature.settings.components.appearance.preview.store.StoreLastSync
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSectionHeading
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.core.network.offline.OfflineMode
import app.n_zik.android.R
import app.n_zik.android.design.header.HeaderWithIcon
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.components.settings.appearance.preview.creators.CreatorProfile

@Composable
internal fun signedInCreatorId(): Long? {
    val context = LocalContext.current
    val login by GitHubAccount.login.collectAsStateWithLifecycle()
    LaunchedEffect(context) { GitHubAccount.read(context) }
    return remember(context, login) { GitHubAccount.userId(context) }
}

internal fun hasCreatorPublicationChanges(
    published: CreatorProfile?,
    login: String,
    displayName: String,
    description: String,
    avatar: String?,
    banner: String?,
): Boolean = published == null || published.login != login ||
    displayName.trim() != published.displayName || description != published.bio ||
    (avatar != null && (avatar.isNotEmpty() || published.avatar.source != "github")) ||
    (banner != null && (banner.isNotEmpty() || published.banner.source != "generated"))

@Composable
internal fun CreatorProfileSettingsEntry(
    onClick: () -> Unit,
    shimmer: Boolean = false,
    modifier: Modifier = Modifier,
    themeEntries: @Composable () -> Unit,
) {
    val login by GitHubAccount.login.collectAsStateWithLifecycle()
    SettingsSectionCard(
        title = stringResource(R.string.theme_store_creator_profile),
        icon = R.drawable.person,
        horizontalPadding = 0.dp,
        groupTitleRes = R.string.theme_store_creator_identity,
        content = {
            OtherSettingsEntry(
                modifier = modifier,
                title = stringResource(R.string.theme_store_edit_creator),
                text = stringResource(if (login == null) R.string.theme_store_creator_sign_in else R.string.theme_store_creator_draft),
                icon = R.drawable.person,
                isEnabled = login != null,
                shimmer = shimmer,
                onClick = onClick,
            )
            if (login != null) {
                SettingsCardSectionHeading(R.string.theme_store_group_theme_publication)
                themeEntries()
            }
        },
    )
}

@Composable
internal fun CreatorProfileSettings(
    navController: NavController,
    miniPlayer: @Composable () -> Unit,
    target: ThemeStoreCreatorTarget? = null,
) {
    val context = LocalContext.current
    val login by GitHubAccount.login.collectAsStateWithLifecycle()
    val id = remember(login) { GitHubAccount.userId(context) }
    val title = stringResource(R.string.theme_store_edit_creator)
    val offline by OfflineMode.rememberEnabled()
    val catalog = remember(context, offline) { themeStoreCatalog(context, offline) }
    val lastSync by produceState<Long?>(null, catalog) { value = catalog.cachedState()?.syncedAt }
    Skeleton(
        navController = navController,
        topInsetHandledByContent = true,
        miniPlayer = miniPlayer,
        navBarContent = { item -> item(0, title, R.drawable.person) },
    ) {
        val padding = rememberPageChromeContentPadding(PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp))
        Column(Modifier.verticalScroll(rememberScrollState()).padding(padding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column {
                HeaderWithIcon(title = title, iconId = R.drawable.color_palette, enabled = false, modifier = Modifier, onClick = {})
                lastSync?.let { StoreLastSync(it) }
            }
            val handle = login
            if (id == null || handle == null) {
                SettingsDescription(stringResource(R.string.theme_store_creator_sign_in))
            } else {
                key(id) { CreatorProfileEditor(id, handle, target) { navController.popBackStack() } }
            }
        }
    }
}

internal class CreatorDraftImageCleanup : ViewModel() {
    val candidates = ConcurrentHashMap.newKeySet<String>()
    var onExit: ((Set<String>) -> Unit)? = null

    override fun onCleared() {
        val cleanup = onExit ?: return
        NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch { cleanup(candidates) }
    }
}
