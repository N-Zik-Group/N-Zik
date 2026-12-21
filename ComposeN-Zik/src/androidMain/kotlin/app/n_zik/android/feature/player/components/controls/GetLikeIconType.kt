package app.n_zik.android.feature.player.components.controls

import app.n_zik.android.data.settings.iconLikeTypeKey
import app.n_zik.android.data.settings.rememberPreference

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import app.n_zik.android.R
import app.n_zik.android.design.theme.options.IconLikeType

@Composable
fun getLikedIcon(): Int {
    val iconLikeType by rememberPreference(iconLikeTypeKey, IconLikeType.Essential)

    return likedIconResource(iconLikeType)
}

internal fun likedIconResource(iconLikeType: IconLikeType): Int = when (iconLikeType) {
    IconLikeType.Essential -> R.drawable.heart
    IconLikeType.Gift -> R.drawable.heart_gift
    IconLikeType.Apple -> R.drawable.heart_apple
    IconLikeType.Brilliant -> R.drawable.heart_brilliant
    IconLikeType.Shape -> R.drawable.heart_shape
    IconLikeType.Breaked -> R.drawable.heart_breaked_no
    IconLikeType.Striped -> R.drawable.heart_striped
}

@Composable
fun getUnlikedIcon(): Int {
    val iconLikeType by rememberPreference(iconLikeTypeKey, IconLikeType.Essential)

    return when (iconLikeType) {
        IconLikeType.Essential -> R.drawable.heart_outline
        IconLikeType.Gift -> R.drawable.heart_gift_outline
        IconLikeType.Apple -> R.drawable.heart_apple_outline
        IconLikeType.Brilliant -> R.drawable.heart_brilliant_outline
        IconLikeType.Shape -> R.drawable.heart_shape_outline
        IconLikeType.Breaked -> R.drawable.heart_breaked_yes
        IconLikeType.Striped -> R.drawable.heart_striped_outline
    }
}

@Composable
fun getDislikedIcon(): Int {
    return R.drawable.heart_dislike
}
