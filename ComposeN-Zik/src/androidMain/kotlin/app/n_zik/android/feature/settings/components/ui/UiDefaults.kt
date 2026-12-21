package app.n_zik.android.feature.settings.components.ui

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import app.n_zik.android.feature.settings.dialog.collection.HistorySortSettingsDialog
import app.n_zik.android.feature.settings.dialog.collection.LocalPlaylistSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.collection.LocalPlaylistToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeLibrarySortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeLibraryToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomePlaylistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSectionsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeTabsSettingsDialog
import app.n_zik.android.feature.settings.dialog.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.feature.settings.dialog.toolbar.resetInterfaceToolbarSettings
import app.n_zik.android.feature.settings.components.common.reset.resetInterfaceReaderDefaults
import app.n_zik.android.design.theme.DYNAMIC_THEME_RESPECT_BRIGHTNESS_DEFAULT
import app.n_zik.android.design.theme.dynamicThemeRespectBrightnessKey
import app.n_zik.android.data.settings.albumSwipeLeftActionKey
import app.n_zik.android.data.settings.albumSwipeRightActionKey
import app.n_zik.android.data.settings.applyFontPaddingKey
import app.n_zik.android.data.settings.artistThumbnailRoundnessDpKey
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.colorPaletteNameKey
import app.n_zik.android.data.settings.customColorKey
import app.n_zik.android.data.settings.customThemeDark_Background0Key
import app.n_zik.android.data.settings.customThemeDark_Background1Key
import app.n_zik.android.data.settings.customThemeDark_Background2Key
import app.n_zik.android.data.settings.customThemeDark_Background3Key
import app.n_zik.android.data.settings.customThemeDark_Background4Key
import app.n_zik.android.data.settings.customThemeDark_TextKey
import app.n_zik.android.data.settings.customThemeDark_accentKey
import app.n_zik.android.data.settings.customThemeDark_iconButtonPlayerKey
import app.n_zik.android.data.settings.customThemeDark_textDisabledKey
import app.n_zik.android.data.settings.customThemeDark_textSecondaryKey
import app.n_zik.android.data.settings.customThemeLight_Background0Key
import app.n_zik.android.data.settings.customThemeLight_Background1Key
import app.n_zik.android.data.settings.customThemeLight_Background2Key
import app.n_zik.android.data.settings.customThemeLight_Background3Key
import app.n_zik.android.data.settings.customThemeLight_Background4Key
import app.n_zik.android.data.settings.customThemeLight_TextKey
import app.n_zik.android.data.settings.customThemeLight_accentKey
import app.n_zik.android.data.settings.customThemeLight_iconButtonPlayerKey
import app.n_zik.android.data.settings.customThemeLight_textDisabledKey
import app.n_zik.android.data.settings.customThemeLight_textSecondaryKey
import app.n_zik.android.data.settings.disableIconButtonOnTopKey
import app.n_zik.android.data.settings.disableNavigationBackStackKey
import app.n_zik.android.data.settings.fontTypeKey
import app.n_zik.android.data.settings.hideStatusBarKey
import app.n_zik.android.data.settings.indexNavigationTabKey
import app.n_zik.android.data.settings.isSwipeToActionEnabledKey
import app.n_zik.android.data.settings.menuStyleKey
import app.n_zik.android.data.settings.navigationBarPositionKey
import app.n_zik.android.data.settings.navigationBarTypeKey
import app.n_zik.android.data.settings.nowPlayingIndicatorKey
import app.n_zik.android.data.settings.playerPositionKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.playlistindicatorKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.data.settings.queueSwipeLeftActionKey
import app.n_zik.android.data.settings.queueSwipeRightActionKey
import app.n_zik.android.data.settings.rightToLeftInterfaceKey
import app.n_zik.android.data.settings.searchDisplayOrderKey
import app.n_zik.android.data.settings.showCachedPlaylistKey
import app.n_zik.android.data.settings.showDownloadedPlaylistKey
import app.n_zik.android.data.settings.showFavoritesPlaylistKey
import app.n_zik.android.data.settings.showFloatingIconKey
import app.n_zik.android.data.settings.showHistoryAlbumsKey
import app.n_zik.android.data.settings.showHistoryArtistsKey
import app.n_zik.android.data.settings.showHistoryPlaylistKey
import app.n_zik.android.data.settings.showHistoryPlaylistsKey
import app.n_zik.android.data.settings.showOnDevicePlaylistKey
import app.n_zik.android.data.settings.showPinnedPlaylistsKey
import app.n_zik.android.data.settings.showSearchTabKey
import app.n_zik.android.data.settings.showStatsInNavbarKey
import app.n_zik.android.data.settings.thumbnailRoundnessDpKey
import app.n_zik.android.data.settings.transitionEffectKey
import app.n_zik.android.data.settings.uiRoundnessDpKey
import app.n_zik.android.data.settings.useSystemFontKey
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.theme.options.ColorPaletteName
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.app.navigation.options.HomeScreenTabs
import app.n_zik.android.design.theme.options.MenuStyle
import app.n_zik.android.design.theme.options.MusicAnimationType
import app.n_zik.android.app.navigation.options.NavigationBarPosition
import app.n_zik.android.app.navigation.options.NavigationBarType
import app.n_zik.android.feature.player.options.PlayerPosition
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.app.navigation.options.SearchDisplayOrder
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.DefaultLightColorPalette

/** Restores theme and interface defaults for the active profile and dialog stores. */
internal fun applyUiDefaults(context: Context) {
    resetInterfaceReaderDefaults(context.preferences)
    context.preferences.edit().remove(app.n_zik.android.app.navigation.dock.DockToolbarPreferences.orderKey).apply()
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
