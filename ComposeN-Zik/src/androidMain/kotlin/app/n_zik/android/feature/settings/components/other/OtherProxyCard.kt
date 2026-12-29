package app.n_zik.android.feature.settings.components.other

import java.net.Proxy
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.core.network.client.applyProfileProxy
import app.n_zik.android.core.network.client.profileProxyEndpoint
import app.n_zik.android.data.settings.defaultProxyPort
import app.n_zik.android.data.settings.isProxyEnabledKey
import app.n_zik.android.data.settings.parseProxyPort
import app.n_zik.android.data.settings.proxyHostnameKey
import app.n_zik.android.data.settings.proxyModeKey
import app.n_zik.android.data.settings.proxyPasswordEncryptedKey
import app.n_zik.android.data.settings.proxyPortKey
import app.n_zik.android.data.settings.proxyUsernameKey
import app.n_zik.android.data.settings.regionOverrideKey
import app.n_zik.android.data.settings.rememberEncryptedPreference
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.validProxyPorts
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.matchesSetting
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.dialog.shared.SettingsInputDialog
import app.n_zik.innertube.Innertube

@UnstableApi
@Composable
internal fun OtherProxyCard(search: Search) {
    val context = LocalContext.current
    var isProxyEnabled by rememberPreference(isProxyEnabledKey, false)
    val proxyHostState = rememberPreference(proxyHostnameKey, "")
    val proxyPortState = rememberPreference(proxyPortKey, defaultProxyPort)
    val proxyModeState = rememberPreference(proxyModeKey, Proxy.Type.HTTP)
    val proxyUsernameState = rememberPreference(proxyUsernameKey, "")
    val proxyMode by proxyModeState
    val usesEndpoint = proxyMode != Proxy.Type.DIRECT
    val supportsAuthentication = proxyMode == Proxy.Type.HTTP

    val proxyPasswordState = rememberEncryptedPreference(proxyPasswordEncryptedKey, "")

    val regionOverrideState = rememberPreference(regionOverrideKey, "")
    val usernameTitle = stringResource(R.string.settings_proxy_username)
    val passwordTitle = stringResource(R.string.settings_proxy_password)
    val regionTitle = stringResource(R.string.settings_region_override)
    val noneLabel = stringResource(R.string.common_option_none)

    SettingsSectionCard(
        title = stringResource(R.string.settings_section_proxy_title),
        icon = R.drawable.link,
        content = {
            if (search.matchesSetting(R.string.settings_proxy_enabled_label)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("other.proxy.enable_proxy"),
                    title = stringResource(R.string.settings_proxy_enabled_label),
                    text = stringResource(R.string.network_proxy_enabled_description),
                    isChecked = isProxyEnabled,
                    onCheckedChange = {
                        isProxyEnabled = it

                        if (!it) {
                            regionOverrideState.value = ""
                            Innertube.regionOverride = ""
                            Innertube.regionOverrideActive = false
                        }
                    },
                    icon = R.drawable.server
                )
            }

            SettingsEntryVisibility(visible = isProxyEnabled) {
                Column {

                    ProxyModeEntry(search, proxyModeState)

                    ProxyHostEntry(search, usesEndpoint, proxyHostState, proxyModeState)

                    ProxyPortEntry(search, usesEndpoint, proxyPortState)

                    ProxyUserEntry(
                        search = search,
                        supportsAuthentication = supportsAuthentication,
                        usernameTitle = usernameTitle,
                        noneLabel = noneLabel,
                        proxyUsernameState = proxyUsernameState,
                    )

                    ProxyPasswordEntry(
                        search = search,
                        context = context,
                        supportsAuthentication = supportsAuthentication,
                        passwordTitle = passwordTitle,
                        noneLabel = noneLabel,
                        proxyPasswordState = proxyPasswordState,
                    )

                    ProxyRegionEntry(search, regionTitle, regionOverrideState)
                }
            }
        }
    )
}

@Composable
private fun Proxy.Type.displayLabel(): String =
    proxyModeLabel(this, LocalResources.current::getString)

internal fun proxyModeLabel(mode: Proxy.Type, resolveString: (Int) -> String): String =
    if (mode == Proxy.Type.DIRECT) resolveString(R.string.network_proxy_mode_direct) else mode.name

@UnstableApi
@Composable
private fun ProxyModeEntry(search: Search, proxyModeState: MutableState<Proxy.Type>) {
    var proxyMode by proxyModeState

    var showProxyModeDialog by remember { mutableStateOf(false) }
    if (search.matchesSetting(R.string.settings_proxy_mode_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.proxy.proxy_mode"),
            title = stringResource(R.string.settings_proxy_mode_label),
            text = stringResource(R.string.network_proxy_mode_description),
            selectedValueText = proxyMode.displayLabel(),
            icon = R.drawable.server,
            onClick = { showProxyModeDialog = true }
        )
    }

    DialogPresence(visible = showProxyModeDialog) {
        ValueSelectorDialog(
            title = stringResource(R.string.settings_proxy_mode_label),
            selectedValue = proxyMode,
            values = Proxy.Type.values().toList(),
            onValueSelected = { proxyMode = it },
            valueText = { it.displayLabel() },
            onDismiss = { showProxyModeDialog = false }
        )
    }
}

@UnstableApi
@Composable
private fun ProxyHostEntry(
    search: Search,
    usesEndpoint: Boolean,
    proxyHostState: MutableState<String>,
    proxyModeState: MutableState<Proxy.Type>,
) {
    var proxyHost by proxyHostState
    val proxyMode by proxyModeState

    var showProxyHostDialog by remember { mutableStateOf(false) }
    if (usesEndpoint && search.matchesSetting(R.string.settings_proxy_host_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.proxy.proxy_host"),
            title = stringResource(R.string.settings_proxy_host_label),
            text = stringResource(if (profileProxyEndpoint(proxyMode, proxyHost, 8080) != null)
                R.string.network_proxy_host_description else R.string.network_proxy_invalid_hostname),
            selectedValueText = proxyHost,
            icon = R.drawable.server,
            onClick = { showProxyHostDialog = true }
        )
    }

    DialogPresence(visible = usesEndpoint && showProxyHostDialog) {
        SettingsInputDialog(
            title = stringResource(R.string.settings_proxy_host_label),
            initialValue = proxyHost,
            placeholder = stringResource(R.string.settings_proxy_host_label),
            onDismiss = { showProxyHostDialog = false },
            isValid = { profileProxyEndpoint(proxyMode, it, 8080) != null },
            onSetValue = { proxyHost = it.trim() }
        ).apply {
            showDialog()
            Render()
        }
    }
}

@UnstableApi
@Composable
private fun ProxyPortEntry(
    search: Search,
    usesEndpoint: Boolean,
    proxyPortState: MutableState<Int>,
) {
    var proxyPort by proxyPortState

    var showProxyPortDialog by remember { mutableStateOf(false) }
    if (usesEndpoint && search.matchesSetting(R.string.settings_proxy_port_label)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.proxy.proxy_port"),
            title = stringResource(R.string.settings_proxy_port_label),
            text = stringResource(
                if (proxyPort in validProxyPorts) R.string.network_proxy_port_description
                else R.string.common_validation_invalid_input
            ),
            selectedValueText = proxyPort.toString(),
            icon = R.drawable.server,
            onClick = { showProxyPortDialog = true }
        )
    }

    DialogPresence(visible = usesEndpoint && showProxyPortDialog) {
        SettingsInputDialog(
            title = stringResource(R.string.settings_proxy_port_label),
            initialValue = proxyPort.toString(),
            placeholder = stringResource(R.string.settings_proxy_port_label),
            keyboardType = KeyboardType.Number,
            isValid = { parseProxyPort(it) != null },
            onDismiss = { showProxyPortDialog = false },
            onSetValue = { parseProxyPort(it)?.let { port -> proxyPort = port } }
        ).apply {
            showDialog()
            Render()
        }
    }
}

@UnstableApi
@Composable
private fun ProxyUserEntry(
    search: Search,
    supportsAuthentication: Boolean,
    usernameTitle: String,
    noneLabel: String,
    proxyUsernameState: MutableState<String>,
) {
    var proxyUsername by proxyUsernameState

    var showProxyUsernameDialog by remember { mutableStateOf(false) }
    if (supportsAuthentication && (search.inputValue.isBlank() || usernameTitle.contains(search.inputValue, true))) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.proxy.settings_proxy_username"),
            title = stringResource(R.string.settings_proxy_username),
            text = stringResource(R.string.network_proxy_username_description),
            selectedValueText = if (proxyUsername.isBlank()) noneLabel else proxyUsername,
            icon = R.drawable.server,
            onClick = { showProxyUsernameDialog = true }
        )
    }
    DialogPresence(visible = supportsAuthentication && showProxyUsernameDialog) {
        SettingsInputDialog(
            title = usernameTitle,
            initialValue = proxyUsername,
            placeholder = stringResource(R.string.network_proxy_username_placeholder),
            allowEmpty = true,
            onDismiss = { showProxyUsernameDialog = false },
            onSetValue = { proxyUsername = it }
        ).apply {
            showDialog()
            Render()
        }
    }
}

@UnstableApi
@Composable
private fun ProxyPasswordEntry(
    search: Search,
    context: Context,
    supportsAuthentication: Boolean,
    passwordTitle: String,
    noneLabel: String,
    proxyPasswordState: MutableState<String>,
) {
    var proxyPassword by proxyPasswordState

    var showProxyPasswordDialog by remember { mutableStateOf(false) }
    if (supportsAuthentication && (search.inputValue.isBlank() || passwordTitle.contains(search.inputValue, true))) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.proxy.settings_proxy_password"),
            title = stringResource(R.string.settings_proxy_password),
            text = stringResource(R.string.network_proxy_password_description),
            selectedValueText = if (proxyPassword.isBlank()) noneLabel else "••••••",
            icon = R.drawable.server,
            onClick = { showProxyPasswordDialog = true }
        )
    }
    DialogPresence(visible = supportsAuthentication && showProxyPasswordDialog) {
        SettingsInputDialog(
            title = passwordTitle,
            initialValue = proxyPassword,
            placeholder = stringResource(R.string.network_proxy_password_placeholder),
            allowEmpty = true,
            isPassword = true,
            onDismiss = { showProxyPasswordDialog = false },
            onSetValue = {
                proxyPassword = it
                applyProfileProxy(context)
            }
        ).apply {
            showDialog()
            Render()
        }
    }
}

@UnstableApi
@Composable
private fun ProxyRegionEntry(
    search: Search,
    regionTitle: String,
    regionOverrideState: MutableState<String>,
) {
    var regionOverride by regionOverrideState

    var showRegionOverrideDialog by remember { mutableStateOf(false) }
    if (search.inputValue.isBlank() || regionTitle.contains(search.inputValue, true)) {
        OtherSettingsEntry(
            modifier = Modifier.settingsSearchTarget("other.proxy.settings_region_override"),
            title = stringResource(R.string.settings_region_override),
            text = stringResource(R.string.network_region_override_description),
            selectedValueText = if (regionOverride.isBlank()) stringResource(R.string.network_proxy_region_auto) else regionOverride,
            icon = R.drawable.server,
            onClick = { showRegionOverrideDialog = true }
        )
    }
    DialogPresence(visible = showRegionOverrideDialog) {
        SettingsInputDialog(
            title = regionTitle,
            initialValue = regionOverride,
            placeholder = stringResource(R.string.network_proxy_region_placeholder),
            allowEmpty = true,
            onDismiss = { showRegionOverrideDialog = false },
            onSetValue = {
                regionOverride = it
                Innertube.regionOverride = it
                Innertube.regionOverrideActive = it.isNotBlank()
            }
        ).apply {
            showDialog()
            Render()
        }
    }
}
