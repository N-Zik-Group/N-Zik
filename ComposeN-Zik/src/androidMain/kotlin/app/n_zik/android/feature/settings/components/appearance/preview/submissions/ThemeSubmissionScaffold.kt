package app.n_zik.android.feature.settings.components.appearance.preview.submissions

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.n_zik.android.R
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassRenderer
import app.n_zik.android.design.glass.policy.glassRenderer
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.settings.components.accounts.github.GitHubAccount
import app.n_zik.android.feature.settings.components.common.controls.SettingsDescription

private val ThemeSubmissionPreviewState.withinPreviewLimit: Boolean
    get() = previewLimit?.let { packagedSlots.size <= it } == true

internal fun themeSubmissionCanContinue(
    step: Int,
    informationValid: Boolean,
    localOnly: Boolean,
    busy: Boolean,
    importing: Boolean,
    complete: Boolean,
    withinLimit: Boolean,
    canSubmit: Boolean,
): Boolean = when (step) {
    0 -> informationValid
    1 -> !importing && (localOnly || complete) && withinLimit
    else -> informationValid && !busy && withinLimit && (localOnly || canSubmit)
}

@Composable
private fun submissionReady(
    step: Int,
    informationValid: Boolean,
    localOnly: Boolean,
    busy: Boolean,
    rights: Boolean,
    canPublish: Boolean,
    preview: ThemeSubmissionPreviewState,
): Boolean {
    val awaiting by GitHubAccount.awaiting.collectAsStateWithLifecycle()
    return themeSubmissionCanContinue(
        step, informationValid, localOnly, busy, preview.importingPreview.value,
        complete = step == 1 && !localOnly && preview.readyPreviews.containsAll(preview.requiredSlots),
        withinLimit = preview.withinPreviewLimit,
        canSubmit = !awaiting && rights && canPublish,
    )
}

private fun submissionContinueLabel(step: Int, localOnly: Boolean): Int = when {
    step < 2 -> R.string.theme_submission_continue
    localOnly -> R.string.theme_store_local_save
    else -> R.string.theme_submission_submit_for_review
}

@Composable
internal fun ThemeSubmissionScaffold(
    padding: PaddingValues,
    localOnly: Boolean,
    canPublish: Boolean,
    preview: ThemeSubmissionPreviewState,
    step: Int,
    busy: Boolean,
    rights: Boolean,
    informationValid: Boolean,
    navigateBack: () -> Unit,
    nextStep: () -> Unit,
    saveLocal: () -> Unit,
    publish: () -> Unit,
    content: @Composable () -> Unit,
) {
    val importingPreview by preview.importingPreview
    val footerGlass = rememberGlassSettings()
    val footerBackdrop = rememberLayerBackdrop()
    val captureFooter = footerGlass.usesGlassMaterial(GlassArea.SettingsCards) &&
        glassRenderer(footerGlass) != GlassRenderer.Tint
    BackHandler { if (!busy && !importingPreview) navigateBack() }
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = colorPalette().background0,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            SubmissionFooter(
                backdrop = footerBackdrop.takeIf { captureFooter },
                backLabel = if (step == 0) R.string.common_action_cancel else R.string.theme_submission_back,
                continueLabel = submissionContinueLabel(step, localOnly),
                onBack = navigateBack,
                onContinue = {
                    when {
                        step < 2 -> nextStep()
                        localOnly -> saveLocal()
                        else -> publish()
                    }
                },
                backEnabled = !busy && !importingPreview,
                continueEnabled = submissionReady(step, informationValid, localOnly, busy, rights, canPublish, preview),
            )
        },
    ) { footerPadding ->
        Column(
            Modifier.fillMaxSize()
                .background(colorPalette().background0)
                .then(if (captureFooter) Modifier.layerBackdrop(footerBackdrop) else Modifier)
                .padding(top = padding.calculateTopPadding()),
        ) {
            if (!localOnly && !canPublish) {
                SettingsDescription(stringResource(R.string.theme_store_published_creator_required))
            }
            SubmissionStepper(step)
            key(step) {
                Column(
                    Modifier.weight(1f).fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = footerPadding.calculateBottomPadding() + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    content()
                }
            }
        }
    }
}
