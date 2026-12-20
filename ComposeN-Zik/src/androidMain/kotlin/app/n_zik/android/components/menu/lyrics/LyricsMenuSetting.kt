package app.n_zik.android.components.menu.lyrics

import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import app.n_zik.android.components.menu.entries.AnimatedMenuContent
import app.n_zik.android.components.menu.entries.MenuSectionTitle
import app.n_zik.android.components.menu.entries.animatedMenuItem

internal class LyricsMenuSetting(
    val key: Int,
    val fullWidth: Boolean = false,
    val gridVisible: Boolean = true,
    val listContent: @Composable () -> Unit,
    val gridContent: @Composable () -> Unit = listContent,
)

internal fun lyricsMenuSetting(
    key: Int,
    visible: Boolean? = null,
    fullWidth: Boolean = false,
    content: @Composable () -> Unit,
): LyricsMenuSetting = LyricsMenuSetting(
    key = key,
    fullWidth = fullWidth,
    gridVisible = visible != false,
    listContent = {
        if (visible == null) content()
        else AnimatedMenuContent(visible = visible, content = content)
    },
    gridContent = content,
)

internal fun lyricsMenuSection(title: Int): LyricsMenuSetting =
    lyricsMenuSetting(title, fullWidth = true) { MenuSectionTitle(stringResource(title)) }

@Composable
internal fun LyricsMenuListSettings(settings: List<LyricsMenuSetting>) {
    settings.forEach { setting -> key(setting.key) { setting.listContent() } }
}

internal fun LazyGridScope.lyricsMenuGridSettings(settings: List<LyricsMenuSetting>) {
    settings.forEach { setting ->
        if (setting.gridVisible) {
            animatedMenuItem(setting.key, fullWidth = setting.fullWidth, content = setting.gridContent)
        }
    }
}
