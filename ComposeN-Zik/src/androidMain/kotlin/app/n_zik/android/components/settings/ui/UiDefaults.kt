package app.n_zik.android.components.settings.ui

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import app.n_zik.android.components.dialog.settings.collection.HistorySortSettingsDialog
import app.n_zik.android.components.dialog.settings.collection.LocalPlaylistSortSettingsDialog
import app.n_zik.android.components.dialog.settings.collection.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeLibrarySortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomePlaylistsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSectionsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsSortSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.components.dialog.settings.home.HomeTabsSettingsDialog
import app.n_zik.android.components.dialog.settings.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.components.dialog.settings.toolbar.resetInterfaceToolbarSettings
import app.n_zik.android.components.settings.common.reset.resetInterfaceReaderDefaults
import app.n_zik.android.components.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.components.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.core.settings.albumSwipeLeftActionKey
import app.n_zik.android.core.settings.albumSwipeRightActionKey
import app.n_zik.android.core.settings.applyFontPaddingKey
import app.n_zik.android.core.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.core.settings.colorPaletteModeKey
import app.n_zik.android.core.settings.colorPaletteNameKey
import app.n_zik.android.core.settings.customColorKey
import app.n_zik.android.core.settings.customThemeDark_Background0Key
import app.n_zik.android.core.settings.customThemeDark_Background1Key
import app.n_zik.android.core.settings.customThemeDark_Background2Key
import app.n_zik.android.core.settings.customThemeDark_Background3Key
import app.n_zik.android.core.settings.customThemeDark_Background4Key
import app.n_zik.android.core.settings.customThemeDark_TextKey
import app.n_zik.android.core.settings.customThemeDark_accentKey
import app.n_zik.android.core.settings.customThemeDark_iconButtonPlayerKey
import app.n_zik.android.core.settings.customThemeDark_textDisabledKey
import app.n_zik.android.core.settings.customThemeDark_textSecondaryKey
import app.n_zik.android.core.settings.customThemeLight_Background0Key
import app.n_zik.android.core.settings.customThemeLight_Background1Key
import app.n_zik.android.core.settings.customThemeLight_Background2Key
import app.n_zik.android.core.settings.customThemeLight_Background3Key
import app.n_zik.android.core.settings.customThemeLight_Background4Key
import app.n_zik.android.core.settings.customThemeLight_TextKey
import app.n_zik.android.core.settings.customThemeLight_accentKey
import app.n_zik.android.core.settings.customThemeLight_iconButtonPlayerKey
import app.n_zik.android.core.settings.customThemeLight_textDisabledKey
import app.n_zik.android.core.settings.customThemeLight_textSecondaryKey
import app.n_zik.android.core.settings.disableIconButtonOnTopKey
import app.n_zik.android.core.settings.disableNavigationBackStackKey
import app.n_zik.android.core.settings.fontTypeKey
import app.n_zik.android.core.settings.hideStatusBarKey
import app.n_zik.android.core.settings.indexNavigationTabKey
import app.n_zik.android.core.settings.isSwipeToActionEnabledKey
import app.n_zik.android.core.settings.menuStyleKey
import app.n_zik.android.core.settings.navigationBarPositionKey
import app.n_zik.android.core.settings.navigationBarTypeKey
import app.n_zik.android.core.settings.nowPlayingIndicatorKey
import app.n_zik.android.core.settings.playerPositionKey
import app.n_zik.android.core.settings.playlistSwipeLeftActionKey
import app.n_zik.android.core.settings.playlistSwipeRightActionKey
import app.n_zik.android.core.settings.playlistindicatorKey
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.putEnum
import app.n_zik.android.core.settings.queueSwipeLeftActionKey
import app.n_zik.android.core.settings.queueSwipeRightActionKey
import app.n_zik.android.core.settings.rightToLeftInterfaceKey
import app.n_zik.android.core.settings.searchDisplayOrderKey
import app.n_zik.android.core.settings.showCachedPlaylistKey
import app.n_zik.android.core.settings.showDownloadedPlaylistKey
import app.n_zik.android.core.settings.showFavoritesPlaylistKey
import app.n_zik.android.core.settings.showFloatingIconKey
import app.n_zik.android.core.settings.showHistoryAlbumsKey
import app.n_zik.android.core.settings.showHistoryArtistsKey
import app.n_zik.android.core.settings.showHistoryPlaylistKey
import app.n_zik.android.core.settings.showHistoryPlaylistsKey
import app.n_zik.android.core.settings.showOnDevicePlaylistKey
import app.n_zik.android.core.settings.showPinnedPlaylistsKey
import app.n_zik.android.core.settings.showSearchTabKey
import app.n_zik.android.core.settings.showStatsInNavbarKey
import app.n_zik.android.core.settings.thumbnailRoundnessDpKey
import app.n_zik.android.core.settings.transitionEffectKey
import app.n_zik.android.core.settings.uiRoundnessDpKey
import app.n_zik.android.core.settings.useSystemFontKey
import app.n_zik.android.enums.library.AlbumSwipeAction
import app.n_zik.android.enums.appearance.ColorPaletteMode
import app.n_zik.android.enums.appearance.ColorPaletteName
import app.n_zik.android.enums.appearance.FontType
import app.n_zik.android.enums.navigation.HomeScreenTabs
import app.n_zik.android.enums.appearance.MenuStyle
import app.n_zik.android.enums.appearance.MusicAnimationType
import app.n_zik.android.enums.navigation.NavigationBarPosition
import app.n_zik.android.enums.navigation.NavigationBarType
import app.n_zik.android.enums.player.PlayerPosition
import app.n_zik.android.enums.library.PlaylistSwipeAction
import app.n_zik.android.enums.player.QueueSwipeAction
import app.n_zik.android.enums.navigation.SearchDisplayOrder
import app.n_zik.android.enums.appearance.TransitionEffect
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.DefaultLightColorPalette

/** Restores theme and interface defaults for the active profile and dialog stores. */
internal fun applyUiDefaults(context: Context) {
    resetInterfaceReaderDefaults(context.preferences)
    context.preferences.edit().remove(app.n_zik.android.components.navigation.dock.DockToolbarPreferences.orderKey).apply()
    context.preferences.edit {
        putBoolean(hideStatusBarKey, false)
        putFloat(uiRoundnessDpKey, 25f)
        putFloat(thumbnailRoundnessDpKey, 12f)
        putFloat(artistThumbnailRoundnessDpKey, 48f)
        putBoolean(rightToLeftInterfaceKey, false)
        putBoolean(disableIconButtonOnTopKey, false)
        putEnum(colorPaletteNameKey, ColorPaletteName.Dynamic)
        putBoolean(dynamicThemeRespectBrightnessKey, DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT)
        putEnum(colorPaletteModeKey, ColorPaletteMode.System)
        putEnum(indexNavigationTabKey, HomeScreenTabs.Default)
        putEnum(fontTypeKey, FontType.Rubik)
        putBoolean(useSystemFontKey, false)
        putBoolean(applyFontPaddingKey, false)
        putBoolean(isSwipeToActionEnabledKey, true)
        putBoolean(showSearchTabKey, false)
        putBoolean(showStatsInNavbarKey, false)
        putEnum(navigationBarPositionKey, NavigationBarPosition.BottomFloating)
        putEnum(navigationBarTypeKey, NavigationBarType.IconOnly)
        putBoolean(showFavoritesPlaylistKey, true)
        putBoolean(showDownloadedPlaylistKey, true)
        putBoolean(showHistoryAlbumsKey, true)
        putBoolean(showHistoryArtistsKey, true)
        putBoolean(showHistoryPlaylistsKey, true)
        putBoolean(showHistoryPlaylistKey, true)
        putBoolean(showOnDevicePlaylistKey, true)
        putBoolean(showFloatingIconKey, false)
        putEnum(menuStyleKey, MenuStyle.List)
        putEnum(transitionEffectKey, TransitionEffect.Fade)
        putBoolean(showPinnedPlaylistsKey, true)
        putInt(customThemeLight_Background0Key, DefaultLightColorPalette.background0.hashCode())
        putInt(customThemeLight_Background1Key, DefaultLightColorPalette.background1.hashCode())
        putInt(customThemeLight_Background2Key, DefaultLightColorPalette.background2.hashCode())
        putInt(customThemeLight_Background3Key, DefaultLightColorPalette.background3.hashCode())
        putInt(customThemeLight_Background4Key, DefaultLightColorPalette.background4.hashCode())
        putInt(customThemeLight_TextKey, DefaultLightColorPalette.text.hashCode())
        putInt(customThemeLight_textSecondaryKey, DefaultLightColorPalette.textSecondary.hashCode())
        putInt(customThemeLight_textDisabledKey, DefaultLightColorPalette.textDisabled.hashCode())
        putInt(customThemeLight_iconButtonPlayerKey, DefaultLightColorPalette.iconButtonPlayer.hashCode())
        putInt(customThemeLight_accentKey, DefaultLightColorPalette.accent.hashCode())
        putInt(customThemeDark_Background0Key, DefaultDarkColorPalette.background0.hashCode())
        putInt(customThemeDark_Background1Key, DefaultDarkColorPalette.background1.hashCode())
        putInt(customThemeDark_Background2Key, DefaultDarkColorPalette.background2.hashCode())
        putInt(customThemeDark_Background3Key, DefaultDarkColorPalette.background3.hashCode())
        putInt(customThemeDark_Background4Key, DefaultDarkColorPalette.background4.hashCode())
        putInt(customThemeDark_TextKey, DefaultDarkColorPalette.text.hashCode())
        putInt(customThemeDark_textSecondaryKey, DefaultDarkColorPalette.textSecondary.hashCode())
        putInt(customThemeDark_textDisabledKey, DefaultDarkColorPalette.textDisabled.hashCode())
        putInt(customThemeDark_iconButtonPlayerKey, DefaultDarkColorPalette.iconButtonPlayer.hashCode())
        putInt(customThemeDark_accentKey, DefaultDarkColorPalette.accent.hashCode())
        putEnum(playerPositionKey, PlayerPosition.Bottom)
        putEnum(queueSwipeLeftActionKey, QueueSwipeAction.RemoveFromQueue)
        putEnum(queueSwipeRightActionKey, QueueSwipeAction.PlayNext)
        putEnum(playlistSwipeLeftActionKey, PlaylistSwipeAction.Favourite)
        putEnum(playlistSwipeRightActionKey, PlaylistSwipeAction.PlayNext)
        putEnum(albumSwipeLeftActionKey, AlbumSwipeAction.PlayNext)
        putEnum(albumSwipeRightActionKey, AlbumSwipeAction.Bookmark)
        putEnum(searchDisplayOrderKey, SearchDisplayOrder.SuggestionsFirst)
        putBoolean(playlistindicatorKey, false)
        putEnum(nowPlayingIndicatorKey, MusicAnimationType.Bubbles)
        putInt(customColorKey, Color.Green.hashCode())
        putBoolean(disableNavigationBackStackKey, false)
        putBoolean(showCachedPlaylistKey, true)
    }
    HomeTabsSettingsDialog.reset(context)
    HomeSongsSettingsDialog.reset(context)
    HomeArtistsSettingsDialog.reset(context)
    HomeAlbumsSettingsDialog.reset(context)
    HomePlaylistsSettingsDialog.reset(context)
    HomeSectionsSettingsDialog.reset(context)
    HomeSongsToolbarSettingsDialog.reset(context)
    HomeArtistsToolbarSettingsDialog.reset(context)
    HomeAlbumsToolbarSettingsDialog.reset(context)
    HomeLibraryToolbarSettingsDialog.reset(context)
    LocalPlaylistToolbarSettingsDialog.reset(context)
    resetInterfaceToolbarSettings(context)
    BurgerMenuSettingsDialog.reset(context)
    HomeSongsSortSettingsDialog.reset(context)
    HomeAlbumsSortSettingsDialog.reset(context)
    HomeArtistsSortSettingsDialog.reset(context)
    HomeLibrarySortSettingsDialog.reset(context)
    LocalPlaylistSortSettingsDialog.reset(context)
    HistorySortSettingsDialog.reset(context)
}

/** Restores only the selected custom palette in the active profile. */
internal fun resetUiPalette(context: Context, dark: Boolean) {
    context.preferences.edit {
        if (dark) {
            putInt(customThemeDark_Background0Key, DefaultDarkColorPalette.background0.hashCode())
            putInt(customThemeDark_Background1Key, DefaultDarkColorPalette.background1.hashCode())
            putInt(customThemeDark_Background2Key, DefaultDarkColorPalette.background2.hashCode())
            putInt(customThemeDark_Background3Key, DefaultDarkColorPalette.background3.hashCode())
            putInt(customThemeDark_Background4Key, DefaultDarkColorPalette.background4.hashCode())
            putInt(customThemeDark_TextKey, DefaultDarkColorPalette.text.hashCode())
            putInt(customThemeDark_textSecondaryKey, DefaultDarkColorPalette.textSecondary.hashCode())
            putInt(customThemeDark_textDisabledKey, DefaultDarkColorPalette.textDisabled.hashCode())
            putInt(customThemeDark_iconButtonPlayerKey, DefaultDarkColorPalette.iconButtonPlayer.hashCode())
            putInt(customThemeDark_accentKey, DefaultDarkColorPalette.accent.hashCode())
        } else {
            putInt(customThemeLight_Background0Key, DefaultLightColorPalette.background0.hashCode())
            putInt(customThemeLight_Background1Key, DefaultLightColorPalette.background1.hashCode())
            putInt(customThemeLight_Background2Key, DefaultLightColorPalette.background2.hashCode())
            putInt(customThemeLight_Background3Key, DefaultLightColorPalette.background3.hashCode())
            putInt(customThemeLight_Background4Key, DefaultLightColorPalette.background4.hashCode())
            putInt(customThemeLight_TextKey, DefaultLightColorPalette.text.hashCode())
            putInt(customThemeLight_textSecondaryKey, DefaultLightColorPalette.textSecondary.hashCode())
            putInt(customThemeLight_textDisabledKey, DefaultLightColorPalette.textDisabled.hashCode())
            putInt(customThemeLight_iconButtonPlayerKey, DefaultLightColorPalette.iconButtonPlayer.hashCode())
            putInt(customThemeLight_accentKey, DefaultLightColorPalette.accent.hashCode())
        }
    }
}
