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

internal suspend fun EncodedImage.getJpegSize(): IntPair {
    if (bytes.size < 2 || int16(bytes[0], bytes[1]) != 0xFFD8u) return UnspecifiedSize

    var offset = 2
    var size = UnspecifiedSize
    var hasExif = false
    while (offset <= bytes.size - 4) {
        val marker = int16(bytes[offset], bytes[offset + 1])
        if (marker == 0xFFFFu) { // Fill byte.
            offset++
            continue
        }
        if (marker == 0xFFDAu || marker == 0xFFD9u) break // Start of scan or end of image.

        offset += 2
        val length = int16(bytes[offset], bytes[offset + 1]).toInt()
        if (length !in 2..bytes.size - offset) break

        when (marker) {
            0xFFE1u -> if (length >= 8 && bytes.int32(offset + 2) == 0x4578_6966u) { // Exif
                hasExif = true
            }
            0xFFC4u, 0xFFC8u, 0xFFCCu -> Unit
            in 0xFFC0u..0xFFCFu -> { // Start of frame.
                if (length < 7) break
                val height = int16(bytes[offset + 3], bytes[offset + 4])
                val width = int16(bytes[offset + 5], bytes[offset + 6])
                size = IntPair(width.toInt(), height.toInt())
            }
        }
        if (hasExif && size != UnspecifiedSize) return getExifSize(size)
        offset += length
    }
    return size
}

internal suspend fun EncodedImage.getWebpSize(): IntPair {
    if (bytes.size < 30) return UnspecifiedSize

    // Check "RIFF" and "WEBP" signatures.
    if (bytes.int32(0) != 0x5249_4646u || bytes.int32(8) != 0x5745_4250u) {
        return UnspecifiedSize
    }

    return when (bytes.int32(12)) {
        0x5650_3858u -> { // "VP8X" (Extended WebP)
            val w = int24LE(bytes[24], bytes[25], bytes[26]).toInt() + 1
            val h = int24LE(bytes[27], bytes[28], bytes[29]).toInt() + 1
            val size = IntPair(w, h)
            if (bytes[20].asInt() and 0x08u != 0u) getExifSize(size) else size
        }
        0x5650_3820u -> { // "VP8" (Lossy WebP)
            // Check Sync Code "0x9D 0x01 0x2A"
            if (bytes[23].asInt() != 0x9Du || bytes[24].asInt() != 0x01u || bytes[25].asInt() != 0x2Au) return UnspecifiedSize
            val w = (int16LE(bytes[26], bytes[27]) and 0x3FFFu).toInt()
            val h = (int16LE(bytes[28], bytes[29]) and 0x3FFFu).toInt()
            IntPair(w, h)
        }
        0x5650_384Cu -> { // "VP8L" (Lossless WebP)
            // Check Lossless
            if (bytes[20].asInt() != 0x2Fu) return UnspecifiedSize
            val bits = int32LE(bytes[21], bytes[22], bytes[23], bytes[24])
            val w = (bits and 0x3FFFu).toInt() + 1
            val h = ((bits shr 14) and 0x3FFFu).toInt() + 1
            IntPair(w, h)
        }
        else -> UnspecifiedSize
    }
}

// Browsers differ in which formats they auto-orient. Use the browser's intrinsic size
// for images with EXIF so our resize dimensions match createImageBitmap.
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

private fun ByteArray.int32(offset: Int) =
    int32(this[offset], this[offset + 1], this[offset + 2], this[offset + 3])

private fun int16(b1: Byte, b2: Byte): UInt =
    (b1.asInt() shl 8) or b2.asInt()

private fun int24(b1: Byte, b2: Byte, b3: Byte): UInt =
    (b1.asInt() shl 16) or (b2.asInt() shl 8) or b3.asInt()

private fun int32(b1: Byte, b2: Byte, b3: Byte, b4: Byte): UInt =
    (int16(b1, b2) shl 16) or int16(b3, b4)

private fun int16LE(b1: Byte, b2: Byte): UInt =
    int16(b2, b1)

private fun int24LE(b1: Byte, b2: Byte, b3: Byte): UInt =
    int24(b3, b2, b1)

private fun int32LE(b1: Byte, b2: Byte, b3: Byte, b4: Byte): UInt =
    int32(b4, b3, b2, b1)

private fun Byte.asInt() = this.toUInt() and 0xFFu
