package app.n_zik.android.feature.library.albums.menu

import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon

internal class AlbumMenuSections(
    private val buttons: List<Button>,
    private val device: Boolean,
    trailingManagementActions: Int,
) {
    private val tail = if (device) buttons.size else buttons.size - trailingManagementActions
    val playback = 0..2
    val management = 3..5
    val additionalManagement = tail until buttons.size
    val navigation = 6 until tail

    fun include(button: Button): Boolean = !device || button is MenuIcon

    val hasNavigation: Boolean
        get() = if (device) navigation.any { buttons[it] is MenuIcon } else !navigation.isEmpty()
}
