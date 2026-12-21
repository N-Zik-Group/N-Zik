package app.n_zik.android.feature.settings.components.common.navigation

import android.content.Context
import android.net.Uri
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.registry.SETTINGS_GLASS_ROUTE
import app.n_zik.android.feature.settings.components.common.registry.SettingsCardRegistryEntry
import app.n_zik.android.feature.settings.components.common.registry.SettingsCards
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.registry.isGlassSettingsLink
import app.n_zik.android.feature.settings.components.common.search.AllSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.search.destinationRoute

internal fun SettingsCardRegistryEntry.categoryRoute(context: Context): String {
    val target = Uri.encode(settingsCardTargetId(context, tab, titleRes))
    return "settingsCategory/${categoryId()}?target=$target"
}

internal fun settingsShortcutRoute(context: Context, tab: Int, focus: String): String? {
    if (isGlassSettingsLink(tab, focus)) return SETTINGS_GLASS_ROUTE
    if (focus.isEmpty()) return null
    if (tab == 7 && focus == "debug") {
        return AllSettingsEntryTargets.firstOrNull { it.id == "embedded.maintenance.enable_log_debug" }
            ?.destinationRoute(context)
    }
    return SettingsCards.firstOrNull { it.tab == tab && it.focusId == focus }?.categoryRoute(context)
}
