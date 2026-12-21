package app.n_zik.android.data.images

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Bounds the output via sampled decode and exact scaling. Returns null for invalid images. */
internal fun decodeLimitedBitmap(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return null
    val longest = maxOf(width, height)
    var sampleSize = 1
    while (longest / (sampleSize * 2) >= maxSide) sampleSize *= 2
    val decoded = BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply { inSampleSize = sampleSize }
    ) ?: return null
    if (decoded.width <= maxSide && decoded.height <= maxSide) return decoded
    val scale = maxSide.toFloat() / maxOf(decoded.width, decoded.height)
    val scaled = Bitmap.createScaledBitmap(
        decoded,
        (decoded.width * scale).toInt().coerceAtLeast(1),
        (decoded.height * scale).toInt().coerceAtLeast(1),
        true
    ) ?: return decoded
    decoded.recycle()
    return scaled
}
