package app.n_zik.android.feature.settings.components.about

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.ModernSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.updater.models.UpdateEndpoints

/** Preserves the original About Support content. */
@Composable
internal fun AboutSupportCard() {
    val uriHandler = LocalUriHandler.current
    AnimatedVisibility(visible = true, enter = settingsCardEnter, exit = settingsCardExit) {
            SettingsSectionCard(
                title = stringResource(R.string.settings_section_troubleshooting_title),
                icon = R.drawable.bugs,
                content = {

                    ModernSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("about.troubleshooting.view_the_source_code"),
                        title = stringResource(R.string.about_action_view_source),
                        text = stringResource(R.string.about_source_code_description),
                        icon = R.drawable.github_icon,
                        onClick = { uriHandler.openUri(UpdateEndpoints.REPO_URL) }
                    )

                    ModernSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("about.troubleshooting.report_an_issue"),
                        title = stringResource(R.string.about_action_report_issue),
                        text = stringResource(R.string.about_report_issue_description),
                        icon = R.drawable.trending,
                        onClick = {
                            val issuePath = "/issues/new?assignees=&labels=bug&template=bug_report.yaml"
                            uriHandler.openUri(UpdateEndpoints.REPO_URL + issuePath)
                        }
                    )

                    ModernSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("about.troubleshooting.request_a_feature_or_suggest_an_idea"),
                        title = stringResource(R.string.about_action_request_feature),
                        text = stringResource(R.string.about_request_feature_description),
                        icon = R.drawable.star_brilliant,
                        onClick = {
                            val issuePath = "/issues/new?assignees=&labels=feature_request&template=feature_request.yaml"
                            uriHandler.openUri(UpdateEndpoints.REPO_URL + issuePath)
                        }
                    )
                }
            )
        }
}
