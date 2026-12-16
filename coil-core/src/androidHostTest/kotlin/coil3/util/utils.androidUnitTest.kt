package coil3.util

import android.graphics.Bitmap
import androidx.core.graphics.createBitmap
import org.robolectric.Shadows

fun createBitmap(
    width: Int = 100,
    height: Int = 100,
    config: Bitmap.Config = Bitmap.Config.ARGB_8888,
    isMutable: Boolean = !config.isHardware,
): Bitmap {
    val bitmap = createBitmap(width, height, config)
    Shadows.shadowOf(bitmap).setMutable(isMutable)
    return bitmap
}
