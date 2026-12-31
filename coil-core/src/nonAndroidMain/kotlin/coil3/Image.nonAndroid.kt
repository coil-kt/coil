package coil3

import coil3.annotation.Poko
import kotlin.jvm.JvmOverloads
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorSpace
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.impl.use

actual typealias Bitmap = org.jetbrains.skia.Bitmap

actual typealias Canvas = org.jetbrains.skia.Canvas

@JvmOverloads
actual fun Bitmap.asImage(shareable: Boolean): BitmapImage {
    return BitmapImage(this, shareable)
}

@JvmOverloads
actual fun Image.toBitmap(
    width: Int,
    height: Int,
): Bitmap {
    val colorType: ColorType
    val colorAlphaType: ColorAlphaType
    val colorSpace: ColorSpace?

    if (this is BitmapImage) {
        colorType = bitmap.colorType
        colorAlphaType = bitmap.imageInfo.colorAlphaType
        colorSpace = bitmap.colorSpace
    } else {
        colorType = ColorType.N32
        colorAlphaType = ColorAlphaType.PREMUL
        colorSpace = null
    }

    return toBitmap(width, height, colorType, colorAlphaType, colorSpace)
}

fun Image.toBitmap(
    width: Int,
    height: Int,
    colorType: ColorType,
    colorAlphaType: ColorAlphaType,
    colorSpace: ColorSpace?,
): Bitmap {
    if (this is BitmapImage &&
        bitmap.width == width &&
        bitmap.height == height &&
        bitmap.colorType == colorType &&
        bitmap.imageInfo.colorAlphaType == colorAlphaType &&
        bitmap.colorSpace == colorSpace
    ) {
        return bitmap
    }

    val imageInfo = ImageInfo(ColorInfo(colorType, colorAlphaType, colorSpace), width, height)
    val bitmap = Bitmap()
    try {
        check(bitmap.allocPixels(imageInfo)) { "allocPixels($imageInfo) failed" }
        Canvas(bitmap).use { canvas ->
            draw(canvas)
            check(canvas.readPixels(bitmap, 0, 0)) { "readPixels($bitmap) failed" }
        }
        return bitmap
    } catch (throwable: Throwable) {
        bitmap.close()
        throw throwable
    }
}

@Poko
actual class BitmapImage internal constructor(
    actual val bitmap: Bitmap,
    actual override val shareable: Boolean,
) : Image {

    actual override val size: Long
        get() {
            var size = bitmap.imageInfo.computeMinByteSize().toLong()
            if (size <= 0L) {
                // Estimate 4 bytes per pixel.
                size = 4L * bitmap.width * bitmap.height
            }
            return size.coerceAtLeast(0)
        }

    actual override val width: Int
        get() = bitmap.width

    actual override val height: Int
        get() = bitmap.height

    actual override fun draw(canvas: Canvas) {
        canvas.writePixels(bitmap, 0, 0)
    }
}
