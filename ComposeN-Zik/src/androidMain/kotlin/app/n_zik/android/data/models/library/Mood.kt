package app.n_zik.android.data.models.library

import android.os.Parcel
import android.os.Parcelable
import androidx.compose.ui.graphics.Color
import app.n_zik.innertube.Innertube
import kotlin.random.Random

data class Mood(
    val name: String,
    val color: Color,
    val browseId: String?,
    val params: String?
) : Parcelable {
    constructor(parcel: Parcel) : this(
        name = requireNotNull(parcel.readString()) { "Missing mood name in parcel" },
        color = Color(parcel.readLong()),
        browseId = requireNotNull(parcel.readString()) { "Missing mood browseId in parcel" },
        params = requireNotNull(parcel.readString()) { "Missing mood params in parcel" }
    )

    override fun writeToParcel(parcel: Parcel, flags: Int) = with(parcel) {
        writeString(name)
        writeLong(color.value.toLong())
        writeString(browseId)
        writeString(params)
    }

    override fun describeContents(): Int = 0

    companion object CREATOR : Parcelable.Creator<Mood> {
        override fun createFromParcel(parcel: Parcel) = Mood(parcel)
        override fun newArray(size: Int) = arrayOfNulls<Mood>(size)
    }
}

fun Innertube.Mood.Item.toUiMood() = Mood(
    name = title,
    color = Color(stripeColor),
    browseId = endpoint.browseId,
    params = endpoint.params
)

fun Innertube.Chip.toUiMood() = Mood(
    name = title,
    color = Color(255, Random.nextInt(256), Random.nextInt(256), Random.nextInt(256)),
    browseId = endpoint?.browseId,
    params = endpoint?.params
)
