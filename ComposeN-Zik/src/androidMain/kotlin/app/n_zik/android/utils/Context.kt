package app.n_zik.android.utils

import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.getSystemService

val Context.isIgnoringBatteryOptimizations: Boolean
    get() = getSystemService<PowerManager>()?.isIgnoringBatteryOptimizations(packageName) ?: true

fun Context.toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

fun Context.hasPermission(permission: String) = ContextCompat.checkSelfPermission(
    applicationContext,
    permission
) == PackageManager.PERMISSION_GRANTED
