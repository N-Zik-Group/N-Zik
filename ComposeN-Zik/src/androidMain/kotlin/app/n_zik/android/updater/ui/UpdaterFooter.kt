@file:kotlin.OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.n_zik.android.updater.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.app.navigation.chrome.rememberPageChromeContentPadding
import app.n_zik.android.feature.settings.components.common.navigation.SettingsBottomPanel
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.models.UpdateEndpoints
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.design.helpers.ui.bold
import app.n_zik.android.core.formatting.percentLabel
import app.n_zik.android.design.helpers.ui.semiBold

@Composable
internal fun UpdaterFooter(
    backdrop: Backdrop?,
    singleDownloadSurface: Boolean,
    downloadState: UpdateDownloadManager.DownloadState,
    autoUpdateEnabled: Boolean,
    release: GithubRelease?,
    hasUpdate: Boolean,
    currentVersion: String,
    currentBuildTypeLabel: String,
    fileSize: String,
    effectiveCheckBeta: Boolean,
    onDownloadFailed: (UpdateDownloadManager.DownloadState.Failed) -> Unit,
    onInstall: (String) -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    SettingsBottomPanel(
        backdrop = backdrop,
        modifier = Modifier
            .fillMaxWidth()
            .padding(rememberPageChromeContentPadding(topInsetProvider = { 0.dp }))
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        when (val state = downloadState) {
            is UpdateDownloadManager.DownloadState.Starting,
            is UpdateDownloadManager.DownloadState.Downloading,
            is UpdateDownloadManager.DownloadState.Completed -> {
                UpdaterCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = colorPalette().background1),
                    shape = uiRoundnessShape(),
                    elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                    drawSurface = !singleDownloadSurface,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    ) {
                        if (state is UpdateDownloadManager.DownloadState.Downloading) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val downloadStr = if (hasUpdate) {
                                    stringResource(R.string.updates_downloading_status)
                                } else {
                                    val extraInfo = if (fileSize.isNotEmpty()) "$currentBuildTypeLabel - $fileSize" else currentBuildTypeLabel
                                    stringResource(R.string.updates_reinstalling_version_progress, currentVersion, extraInfo)
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        text = downloadStr,
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                        maxLines = 1,
                                        style = typography().s.bold.copy(color = colorPalette().text)
                                    )
                                }
                                BasicText(
                                    text = percentLabel((state.progress * 100).toInt()),
                                    modifier = Modifier.padding(start = 8.dp).width(40.dp),
                                    style = typography().s.copy(
                                        color = colorPalette().accent,
                                        textAlign = TextAlign.End
                                    )
                                )
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearWavyProgressIndicator(
                                progress = { state.progress },
                                modifier = Modifier.fillMaxWidth().height(8.dp).clip(uiRoundnessShape()),
                                color = colorPalette().accent,
                                trackColor = colorPalette().background2
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End
                            ) {
                                UpdaterIconAction(
                                    onClick = {
                                        Toaster.i(R.string.downloads_cancelled)
                                        UpdateDownloadManager.cancelDownload(context)
                                    },
                                ) {
                                    Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                        BasicText(
                                            text = stringResource(R.string.common_action_cancel),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().s.semiBold.copy(color = colorPalette().red)
                                        )
                                    }
                                }
                            }
                        } else if (state is UpdateDownloadManager.DownloadState.Starting) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(modifier = Modifier.weight(1f)) {
                                    BasicText(
                                        text = stringResource(R.string.updates_starting_status),
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                        maxLines = 1,
                                        style = typography().s.bold.copy(color = colorPalette().text)
                                    )
                                }
                                CircularWavyProgressIndicator(
                                    modifier = Modifier.padding(start = 8.dp).size(20.dp),
                                    color = colorPalette().accent,
                                )
                            }
                        } else if (state is UpdateDownloadManager.DownloadState.Completed) {
                            UpdaterActionCard(
                                onClick = { onInstall(state.filePath) },
                                modifier = Modifier
                                    .fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = colorPalette().accent),
                                shape = uiRoundnessShape()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.checkmark),
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    BasicText(
                                        text = stringResource(R.string.updates_action_install) +
                                            UpdateDownloadManager.downloadedVersion(state)?.let { " ($it)" }.orEmpty(),
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                        maxLines = 1,
                                        style = typography().s.bold.copy(color = Color.White)
                                    )
                                }
                            }
                        }
                    }
                }
            }
            else -> {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (state is UpdateDownloadManager.DownloadState.Failed) {
                        LaunchedEffect(state) { onDownloadFailed(state) }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (autoUpdateEnabled && release != null && hasUpdate) {
                            UpdaterActionCard(
                                onClick = {
                                    Updater.downloadForRelease(release)?.let { (url, version) ->
                                        UpdateDownloadManager.startDownload(context, url, version)
                                    }
                                },
                                modifier = Modifier
                                    .weight(1f),
                                colors = CardDefaults.cardColors(containerColor = colorPalette().accent),
                                shape = uiRoundnessShape()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            painter = painterResource(R.drawable.download),
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        BasicText(
                                            text = if (state is UpdateDownloadManager.DownloadState.Failed)
                                                stringResource(R.string.common_action_retry)
                                            else
                                                stringResource(R.string.downloads_title),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().s.bold.copy(color = Color.White)
                                        )
                                    }
                                }
                            }
                        } else if (autoUpdateEnabled) {
                            UpdaterActionCard(
                                onClick = {
                                    Toaster.i(R.string.updates_checking_status)
                                    Updater.checkForUpdate(true, effectiveCheckBeta, showDialog = false)
                                },
                                modifier = Modifier
                                    .weight(1f),
                                colors = CardDefaults.cardColors(containerColor = colorPalette().background1),
                                shape = uiRoundnessShape(),
                                border = BorderStroke(1.dp, colorPalette().accent.copy(alpha = 0.5f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            painter = painterResource(R.drawable.update),
                                            contentDescription = null,
                                            tint = colorPalette().accent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        BasicText(
                                            text = stringResource(R.string.updates_action_check),
                                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                            maxLines = 1,
                                            style = typography().s.semiBold.copy(color = colorPalette().accent)
                                        )
                                    }
                                }
                            }
                        }

                        UpdaterActionCard(
                            onClick = {
                                // Use the actual tag because dev builds append a date.
                                val tag = (if (hasUpdate) release?.tagName else null)
                                    ?: Updater.releaseTag(currentVersion)
                                uriHandler.openUri("${UpdateEndpoints.REPO_URL}/releases/tag/$tag")
                            },
                            modifier = Modifier
                                .weight(1f),
                            colors = CardDefaults.cardColors(containerColor = colorPalette().background1),
                            shape = uiRoundnessShape(),
                            border = BorderStroke(1.dp, colorPalette().textSecondary.copy(alpha = 0.5f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        painter = painterResource(R.drawable.github_icon),
                                        contentDescription = null,
                                        tint = colorPalette().text,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    BasicText(
                                        text = stringResource(R.string.common_brand_github),
                                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                        maxLines = 1,
                                        style = typography().s.semiBold.copy(color = colorPalette().text)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
