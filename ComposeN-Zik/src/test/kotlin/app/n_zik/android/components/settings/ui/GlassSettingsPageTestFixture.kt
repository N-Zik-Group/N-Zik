package app.n_zik.android.components.settings.ui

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
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.LocalGlassArtworkColor
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.components.navigation.header.LocalAppHeaderOverlayInset
import app.n_zik.android.components.onboarding.OnboardingGlassScreen
import app.n_zik.android.components.settings.common.search.LocalSettingsSearchMessage
import app.n_zik.android.enums.appearance.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.profiles.setActiveProfile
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
