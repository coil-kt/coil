@file:OptIn(ExperimentalWasmJsInterop::class)

package coil3.decode

import coil3.asImage
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.util.IntPair
import coil3.util.component1
import coil3.util.component2
import kotlin.coroutines.resume
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsArray
import kotlin.js.js
import kotlin.js.set
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import org.khronos.webgl.toInt8Array
import org.w3c.dom.HTMLImageElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob

internal actual suspend fun decodeBitmap(
    options: Options,
    bytes: ByteArray,
): DecodeResult {
    val encoded = EncodedImage(bytes)
    val (srcWidth, srcHeight) = encoded.getOriginalSize()
    val (dstWidth, dstHeight) = DecodeUtils.computeDstSize(
        srcWidth = srcWidth,
        srcHeight = srcHeight,
        targetSize = options.size,
        scale = options.scale,
        maxSize = options.maxBitmapSize,
    )
    var multiplier = DecodeUtils.computeSizeMultiplier(
        srcWidth = srcWidth,
        srcHeight = srcHeight,
        dstWidth = dstWidth,
        dstHeight = dstHeight,
        scale = options.scale,
        maxSize = options.maxBitmapSize,
    )

    // Only upscale the image if the options require an exact size.
    if (options.precision == Precision.INEXACT) {
        multiplier = multiplier.coerceAtMost(1.0)
    }

    val outWidth = (multiplier * srcWidth).toInt()
    val outHeight = (multiplier * srcHeight).toInt()

    val bitmap: Bitmap = decodeImageAsync(encoded.blob, outWidth, outHeight)

    return DecodeResult(
        image = bitmap.asImage(),
        isSampled = bitmap.width < srcWidth || bitmap.height < srcHeight,
    )
}

internal class EncodedImage(val bytes: ByteArray) {
    // Share the encoded data between EXIF sizing and the worker. On Wasm, toInt8Array copies it.
    val blob = Blob(JsArray<JsAny?>().apply { set(0, bytes.toInt8Array()) })
}

// Reading PNG, JPEG, and WebP headers is faster than Image.makeFromEncoded(bytes).
internal suspend fun EncodedImage.getOriginalSize(): IntPair {
    val pngSize = getPngSize()
    if (pngSize != UnspecifiedSize) return pngSize

    val jpegSize = getJpegSize()
    if (jpegSize != UnspecifiedSize) return jpegSize

    val webpSize = getWebpSize()
    if (webpSize != UnspecifiedSize) return webpSize

    // Fallback for others
    return Image.makeFromEncoded(bytes).use { image ->
        IntPair(image.width, image.height)
    }
}

internal suspend fun EncodedImage.getPngSize(): IntPair {
    if (bytes.size < 24 || bytes.int32(0) != 0x8950_4E47u || bytes.int32(4) != 0x0D0A_1A0Au) {
        return UnspecifiedSize
    }

    val size = IntPair(bytes.int32(16).toInt(), bytes.int32(20).toInt())
    var offset = 33 // Skip the signature and IHDR.
    while (offset <= bytes.size - 12) {
        val length = bytes.int32(offset).toInt()
        if (length !in 0..bytes.size - offset - 12) break
        when (bytes.int32(offset + 4)) {
            0x6558_4966u -> return getExifSize(size) // eXIf
            0x4945_4E44u -> break // IEND
        }
        offset += length + 12
    }
    return size
}

internal fun EncodedImage.getJpegSize(): IntPair {
    if (bytes.size < 2 || bytes.int16(0) != 0xFFD8u) return UnspecifiedSize

    var offset = 2
    var size = UnspecifiedSize
    var orientation = 0
    while (offset <= bytes.size - 4) {
        val marker = bytes.int16(offset)
        if (marker == 0xFFFFu) { // Fill byte.
            offset++
            continue
        }
        if (marker == 0xFFD9u) break // End of image.
        if (marker == 0xFFDAu) { // Start of scan. EXIF can appear after the frame header.
            return if (orientation in 5..8) IntPair(size.second, size.first) else size
        }

        offset += 2
        val length = bytes.int16(offset).toInt()
        if (length !in 2..bytes.size - offset) break

        when (marker) {
            0xFFE1u -> if (orientation == 0) {
                orientation = bytes.jpegOrientation(offset + 2, offset + length)
            }
            0xFFC4u, 0xFFC8u, 0xFFCCu -> Unit
            in 0xFFC0u..0xFFCFu -> { // Start of frame.
                if (length < 7) break
                val height = bytes.int16(offset + 3)
                val width = bytes.int16(offset + 5)
                size = IntPair(width.toInt(), height.toInt())
            }
        }
        offset += length
    }
    return size
}

// Read the orientation from IFD0 so the worker can start without waiting for an image load.
private fun ByteArray.jpegOrientation(start: Int, end: Int): Int {
    // APP1 must contain "Exif", two zero bytes, a TIFF header, and the entry count.
    if (end - start < 16 || int32(start) != 0x4578_6966u || int16(start + 4) != 0u) return 0

    val tiff = start + 6
    val littleEndian = when (int32(tiff)) {
        0x4949_2A00u -> true
        0x4D4D_002Au -> false
        else -> return 0
    }
    val offset = int32(tiff + 4, littleEndian).toInt()
    if (offset !in 8..end - tiff - 2) return 0

    val count = int16(tiff + offset, littleEndian).toInt()
    var entry = tiff + offset + 2
    repeat(count) {
        if (entry > end - 12) return 0
        // Orientation is a single SHORT stored inline.
        if (int16(entry, littleEndian) == 0x0112u &&
            int16(entry + 2, littleEndian) == 3u &&
            int32(entry + 4, littleEndian) == 1u
        ) {
            return int16(entry + 8, littleEndian).toInt()
        }
        entry += 12
    }
    return 0
}

internal suspend fun EncodedImage.getWebpSize(): IntPair {
    if (bytes.size < 30) return UnspecifiedSize

    // Check "RIFF" and "WEBP" signatures.
    if (bytes.int32(0) != 0x5249_4646u || bytes.int32(8) != 0x5745_4250u) {
        return UnspecifiedSize
    }

    return when (bytes.int32(12)) {
        0x5650_3858u -> { // "VP8X" (Extended WebP)
            val w = bytes.int24LE(24).toInt() + 1
            val h = bytes.int24LE(27).toInt() + 1
            val size = IntPair(w, h)
            if (bytes[20].asInt() and 0x08u != 0u) getExifSize(size) else size
        }
        0x5650_3820u -> { // "VP8" (Lossy WebP)
            // Check Sync Code "0x9D 0x01 0x2A"
            if (bytes[23].asInt() != 0x9Du || bytes[24].asInt() != 0x01u || bytes[25].asInt() != 0x2Au) return UnspecifiedSize
            val w = (bytes.int16(26, littleEndian = true) and 0x3FFFu).toInt()
            val h = (bytes.int16(28, littleEndian = true) and 0x3FFFu).toInt()
            IntPair(w, h)
        }
        0x5650_384Cu -> { // "VP8L" (Lossless WebP)
            // Check Lossless
            if (bytes[20].asInt() != 0x2Fu) return UnspecifiedSize
            val bits = bytes.int32(21, littleEndian = true)
            val w = (bits and 0x3FFFu).toInt() + 1
            val h = ((bits shr 14) and 0x3FFFu).toInt() + 1
            IntPair(w, h)
        }
        else -> UnspecifiedSize
    }
}

// Browsers differ in how they handle PNG and WebP EXIF. Use the browser's intrinsic size
// for these formats so our resize dimensions match createImageBitmap.
private suspend fun EncodedImage.getExifSize(fallback: IntPair): IntPair {
    if (fallback.first == fallback.second) return fallback

    val image = newImage() ?: return fallback
    val url = URL.createObjectURL(blob)
    try {
        return suspendCancellableCoroutine { continuation ->
            image.onload = { continuation.resume(IntPair(image.naturalWidth, image.naturalHeight)) }
            image.onerror = { _, _, _, _, _ -> continuation.resume(fallback); null }
            image.src = url
        }
    } finally {
        image.onload = null
        image.onerror = null
        image.removeAttribute("src")
        URL.revokeObjectURL(url)
    }
}

// Image is unavailable in web workers.
private fun newImage(): HTMLImageElement? = js("typeof Image === 'function' ? new Image() : null")

internal val UnspecifiedSize = IntPair(-1, -1)

private fun ByteArray.int16(offset: Int, littleEndian: Boolean = false): UInt {
    val a = this[offset].asInt()
    val b = this[offset + 1].asInt()
    return if (littleEndian) (b shl 8) or a else (a shl 8) or b
}

private fun ByteArray.int24LE(offset: Int): UInt =
    int16(offset, littleEndian = true) or (this[offset + 2].asInt() shl 16)

private fun ByteArray.int32(offset: Int, littleEndian: Boolean = false): UInt {
    val a = int16(offset, littleEndian)
    val b = int16(offset + 2, littleEndian)
    return if (littleEndian) (b shl 16) or a else (a shl 16) or b
}

private fun Byte.asInt() = this.toUInt() and 0xFFu
