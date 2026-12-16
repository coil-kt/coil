package coil3

import coil3.annotation.InternalCoilApi
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.rawValue
import kotlinx.cinterop.usePinned
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.create

/** Copy premultiplied RGBA pixels into storage owned by Core Graphics. */
@InternalCoilApi
@Throws(Throwable::class)
@OptIn(BetaInteropApi::class, ExperimentalForeignApi::class)
fun Image.rgbaPixels(): NSData {
    val info = ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL)
    val data = checkNotNull(NSMutableData.create(length = info.computeMinByteSize().toULong()))
    // The pixmap borrows the bitmap's storage. Keep it alive until Core Graphics has its own copy.
    toBitmap().usePinned { bitmap ->
        checkNotNull(bitmap.get().peekPixels()).use { pixels ->
            check(pixels.readPixels(info, data.mutableBytes.rawValue, info.minRowBytes))
        }
    }
    return data
}
