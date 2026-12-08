package coil3.network.httpengine.internal

import android.os.Build.VERSION.SDK_INT
import android.os.Build.VERSION_CODES
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import coil3.network.NetworkRequestBody
import okio.Buffer

internal suspend fun NetworkRequestBody.readBuffer(): Buffer = Buffer().also { writeTo(it) }
