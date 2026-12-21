package app.n_zik.android.feature.library.albums.screen.community

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.design.glass.controls.GlassDescriptionTranslate
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.app.navigation.tabs.toolbar.Descriptive
import app.n_zik.android.app.navigation.tabs.toolbar.DynamicColor

class Translate private constructor(
    activeState: MutableState<Boolean>,
    private val onLongClickAction: () -> Unit
): DynamicColor, Descriptive {

    companion object {
        @JvmStatic
        @Composable
        fun init(onLongClick: () -> Unit) = Translate(
            rememberSaveable { mutableStateOf(false) },
            onLongClick
        )
    }

    var isActive by activeState

    override val iconId: Int = R.drawable.translate
    override val messageId: Int = R.string.common_translation_title

    override var isFirstColor by activeState

    @Composable
    override fun ToolBarButton() {
        GlassDescriptionTranslate(color, ::onShortClick, ::onLongClick) {
            TabToolBar.Icon(
                icon = icon,
                tint = color,
                onClick = ::onShortClick,
                onLongClick = ::onLongClick,
                contentDescription = stringResource(R.string.common_action_translate),
                onLongClickLabel = stringResource(R.string.library_action_choose_translation_language),
            )
        }
    }

    override fun onShortClick() { isFirstColor = !isFirstColor }
    override fun onLongClick() { onLongClickAction() }
}
