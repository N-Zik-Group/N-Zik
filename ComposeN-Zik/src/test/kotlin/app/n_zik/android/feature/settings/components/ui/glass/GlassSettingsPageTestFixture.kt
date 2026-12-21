package app.n_zik.android.feature.settings.components.ui.glass

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.mockk.every
import io.mockk.mockk

import app.n_zik.android.Dependencies
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.MainApplication
import app.n_zik.android.app.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.app.navigation.header.LocalAppHeaderOverlayInset
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.LocalGlassArtworkColor
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.onboarding.components.OnboardingGlassScreen
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage

internal fun glassSettingsPageTestAppearance() = Appearance(
    colorPalette = DefaultDarkColorPalette,
    typography = typographyOf(Color.White, true, false, FontType.Rubik),
    thumbnailShape = RoundedCornerShape(12.dp), uiRoundnessShape = RoundedCornerShape(16.dp),
    artistThumbnailShape = RoundedCornerShape(12.dp),
)

internal fun resetGlassSettingsPageTestPreferences(context: Context, store: GlassStore) {
    setActiveProfile("default", context)
    context.preferences.edit().clear().putBoolean(glassEnabledKey, false).commit()
    context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE).edit().clear().commit()
    val application = mockk<MainApplication>()
    every { application.applicationContext } returns context
    Dependencies.init(application)
    store.setProfile(GlassQuality.Performance)
}

internal fun showGlassSettingsTestPage(
    composeRule: ComposeContentTestRule,
    appearance: Appearance,
    onboarding: Boolean = false,
    headerInset: Dp = 0.dp,
    target: String = "",
    onSearchMessage: ((String) -> Unit)? = null,
    restoration: StateRestorationTester? = null,
) {
    val content: @Composable () -> Unit = {
        CompositionLocalProvider(
            LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
            LocalAppearance provides appearance,
            LocalGlassArtworkColor provides Color.Magenta,
            LocalAppHeaderContentInset provides { headerInset },
            LocalAppHeaderOverlayInset provides { headerInset },
            LocalSettingsSearchMessage provides (onSearchMessage ?: LocalSettingsSearchMessage.current),
        ) {
            if (onboarding) OnboardingGlassScreen(onComplete = {}) else GlassSettingsPage(target = target)
        }
    }
    if (restoration != null) restoration.setContent(content) else composeRule.setContent(content)
}
