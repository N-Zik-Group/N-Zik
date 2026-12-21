package app.n_zik.android.integration.contributors.models

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.glassImageBorder
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.coil.painter.imageLoadingViewport
import app.n_zik.android.core.coil.painter.rememberImageLoadingViewportPainter
import app.n_zik.android.design.styling.uiRoundnessShape

import com.google.gson.annotations.SerializedName
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.favoritesIcon

data class Developer(
    val id: Int,
    @SerializedName( "login" ) val username: String,
    @SerializedName( "name" ) val displayName: String?,
    @SerializedName( "html_url" )val url: String,
    @SerializedName( "avatar_url") val avatar: String,
    val contributions: Int?
) {
    private val handle: String
        get() = url.split( "/" ).last()

    @Composable
    fun Draw() {
        val uriHandler = LocalUriHandler.current
        val avatarPainter = ImageCacheFactory.Painter( this.avatar )
        val backgroundColor = if (id == 1484476) colorPalette().background1 else Color.Transparent


        Card(
            modifier = Modifier
                .padding(bottom = 10.dp)
                .fillMaxWidth(),
            colors = CardColors(
                containerColor = Color.Transparent,
                contentColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = Color.Transparent
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp, horizontal = 15.dp)
                    .background(backgroundColor, uiRoundnessShape()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val viewportPainter = rememberImageLoadingViewportPainter(avatarPainter)
                Image(
                    painter = viewportPainter,
                    contentDescription = null,
                    modifier = Modifier
                        .size(40.dp)
                        .clip( uiRoundnessShape() )
                        .glassImageBorder(uiRoundnessShape(), BorderStroke(1.dp, Color.White))
                        .imageLoadingViewport(viewportPainter),
                    contentScale = ContentScale.Fit
                )

                Spacer(modifier = Modifier.width( 16.dp ) )

                Column( Modifier.fillMaxWidth().padding(end = 10.dp) ) {
                    Text(
                        text = displayName ?: username,
                        style = TextStyle(
                            color = colorPalette().text,
                            fontSize = typography().xs.fontSize,
                            fontWeight = FontWeight.Bold
                        ),
                        textAlign = TextAlign.Start
                    )

                    Row( Modifier.fillMaxWidth() ) {
                        Text(
                            text = "@$handle",
                            style = TextStyle(
                                color = colorPalette().textSecondary,
                                fontSize = typography().xs.fontSize,
                                fontStyle = FontStyle.Italic,
                            ),
                            modifier = Modifier
                                .wrapContentSize()
                                .clip(uiRoundnessShape()).clickable { uriHandler.openUri(url) },
                        )

                        if( contributions == null )
                            return@Column

                        val color = colorPalette().favoritesIcon.copy( alpha = .8f )

                        Text(
                            text = contributions.toString(),
                            style = TextStyle(
                                color = color,
                                fontSize = typography().xs.fontSize,
                            ),
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight( 1f )
                        )

                        Spacer( Modifier.width(5.dp ) )

                        Icon(
                            painter = painterResource( R.drawable.git_pull_request_outline ),
                            contentDescription = null,
                            tint = color,
                            modifier = Modifier.size( typography().xs.fontSize.value.dp )
                        )
                    }
                }
            }
        }
    }
}
