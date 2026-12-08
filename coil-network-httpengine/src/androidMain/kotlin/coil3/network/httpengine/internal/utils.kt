package coil3.network.httpengine.internal

import android.os.Build.VERSION_CODES
import android.os.Build.VERSION.SDK_INT
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import coil3.network.NetworkRequestBody
import okio.Buffer

@ChecksSdkIntAtLeast(api = 7, extension = 31)
internal fun isHttpEngineAvailable(): Boolean {
    return SDK_INT >= 34 || (SDK_INT >= 31 && SdkExtensions.getExtensionVersion(VERSION_CODES.S) >= 7)
}

internal suspend fun NetworkRequestBody.readBuffer(): Buffer = Buffer().also { writeTo(it) }
