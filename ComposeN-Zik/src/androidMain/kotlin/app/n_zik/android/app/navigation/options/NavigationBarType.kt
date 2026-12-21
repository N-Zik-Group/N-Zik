package app.n_zik.android.app.navigation.options

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import app.n_zik.android.R
import app.n_zik.android.data.settings.navigationBarTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.core.resources.TextView

enum class NavigationBarType(
    @field:StringRes override val textId: Int
): TextView {

    IconAndText( R.string.navigation_style_icon_and_text_label ),
    IconOnly( R.string.navigation_style_icon_only_label );

    companion object {

        @Composable
        fun current(): NavigationBarType = rememberPreference( navigationBarTypeKey, NavigationBarType.IconOnly ).value

    }

    @Composable
    fun isCurrent(): Boolean = current() == this
}
