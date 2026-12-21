package app.n_zik.android.feature.settings.components.about

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.helpers.ui.bold
import app.n_zik.android.design.helpers.ui.secondary
import app.n_zik.android.design.icons.APP_ICON_IMAGE_BITMAP
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.settings.components.common.controls.SettingsCardSurface
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.updater.models.UpdateEndpoints
import app.n_zik.android.feature.settings.components.common.index.AboutAuthorSettingsTarget
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** Preserves the original About App content. */
@Composable
internal fun AboutAppCard() {
    val uriHandler = LocalUriHandler.current
    val containerColor = surfaceColor(colorPalette().background1)
    AnimatedVisibility(visible = true, enter = settingsCardEnter, exit = settingsCardExit) {
                         Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
             ) {
                 Row(
                     modifier = Modifier
                         .fillMaxWidth()
                         .height(IntrinsicSize.Max),
                     horizontalArrangement = Arrangement.spacedBy(12.dp)
                 ) {

                     SettingsCardSurface(
                         modifier = Modifier
                             .weight(1f)
                             .fillMaxHeight(),
                shape = uiRoundnessShape(),
                containerColor = containerColor,
                backgroundColor = colorPalette().background0,
                shadowColor = colorPalette().accent.copy(alpha = 0.3f),
                shadowElevation = 8.dp
            ) {
                Column(
                         modifier = Modifier
                             .fillMaxHeight()
                             .padding(20.dp),
                         horizontalAlignment = Alignment.CenterHorizontally,
                         verticalArrangement = Arrangement.Top
                     ) {

                         Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {

                     Box(
                         modifier = Modifier
                                     .size(60.dp)
                             .background(
                                 brush = Brush.radialGradient(
                                     colors = listOf(
                                         colorPalette().accent.copy(alpha = 0.1f),
                                         colorPalette().accent.copy(alpha = 0.05f)
                                     )
                                 ),
                        shape = CircleShape
                             ),
                         contentAlignment = Alignment.Center
                     ) {
                         Image(
                             bitmap = APP_ICON_IMAGE_BITMAP,
                    contentDescription = null,
                                     modifier = Modifier.size(28.dp)
                )
            }

                             Spacer(modifier = Modifier.height(12.dp))

            val pkgManager = appContext().packageManager
                     val appInfo = pkgManager.getApplicationInfo(appContext().packageName, 0)
            BasicText(
                         text = pkgManager.getApplicationLabel(appInfo).toString(),
                style = TextStyle(
                                     fontSize = typography().l.bold.fontSize,
                                     fontWeight = typography().l.bold.fontWeight,
                    color = colorPalette().text,
                             textAlign = TextAlign.Center
                         ),
                         modifier = Modifier.fillMaxWidth()
                     )



                        }

                        Spacer(modifier = Modifier.weight(1f))                                                 // Bottom content - Author & Changelog
                         Column(
                             horizontalAlignment = Alignment.CenterHorizontally,
                             verticalArrangement = Arrangement.spacedBy(8.dp)
                         ) {

                         Row(
                             horizontalArrangement = Arrangement.Center,
                             verticalAlignment = Alignment.CenterVertically,
                             modifier = Modifier
                                 .fillMaxWidth()
                                 .settingsSearchTarget(AboutAuthorSettingsTarget)
                                 .clip(uiRoundnessShape()).clickable {
                                     val url = "${UpdateEndpoints.GITHUB}/${UpdateEndpoints.REAL_OWNER}"
                                     uriHandler.openUri(url)
                                 }
                         ) {
                             BasicText(
                                 text = stringResource(R.string.about_authorship_preposition),
                                     style = typography().xs.secondary.copy(
                                     textAlign = TextAlign.Center
                                 ),
                             )
                             Spacer(modifier = Modifier.width(5.dp))
                             Icon(
                                 painter = painterResource(R.drawable.github_icon),
                                 tint = colorPalette().accent,
                                 contentDescription = null,
                                     modifier = Modifier.size(14.dp)
                             )
                                 Spacer(modifier = Modifier.width(3.dp))
                             BasicText(
                                 text = UpdateEndpoints.REAL_OWNER,
                                     style = typography().xs.secondary.copy(
                                     textDecoration = TextDecoration.Underline,
                                     color = colorPalette().accent,
                                     textAlign = TextAlign.Center
                                 )
                             )
                          }
                     }
                }
            }

             }
        }
    }
}
