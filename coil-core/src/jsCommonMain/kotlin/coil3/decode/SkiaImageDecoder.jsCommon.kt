@file:OptIn(ExperimentalWasmJsInterop::class)

package coil3.decode

import coil3.asImage
import coil3.request.Options
import coil3.request.maxBitmapSize
import coil3.size.Precision
import coil3.util.IntPair
import coil3.util.component1
import coil3.util.component2
import kotlin.io.encoding.Base64
import kotlin.js.ExperimentalWasmJsInterop
import kotlin.js.JsAny
import kotlin.js.JsArray
import kotlin.js.Promise
import kotlin.js.set
import kotlinx.coroutines.CompletableDeferred
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.impl.use
import org.khronos.webgl.toInt8Array
import org.w3c.dom.ImageBitmap
import org.w3c.files.Blob

internal actual suspend fun decodeBitmap(
    options: Options,
    bytes: ByteArray,
): DecodeResult {
    val (srcWidth, srcHeight) = getOriginalSize(bytes)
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

    val bitmap: Bitmap = decodeImageAsync(bytes, outWidth, outHeight)

    return DecodeResult(
        image = bitmap.asImage(),
        isSampled = bitmap.width < srcWidth || bitmap.height < srcHeight,
    )
}

// Reading PNG, JPEG, and WebP headers is faster than Image.makeFromEncoded(bytes).
internal suspend fun getOriginalSize(bytes: ByteArray): IntPair {
    val pngSize = getPngSize(bytes)
    if (pngSize != UnspecifiedSize) return pngSize

    val jpegSize = getJpegSize(bytes)
    if (jpegSize != UnspecifiedSize) return jpegSize

    val webpSize = getWebpSize(bytes)
    if (webpSize != UnspecifiedSize) return webpSize

    // Fallback for others
    return Image.makeFromEncoded(bytes).use { image ->
        IntPair(image.width, image.height)
    }
}

internal suspend fun getPngSize(bytes: ByteArray): IntPair {
    if (bytes.size < 24 || bytes.int32(0) != 0x8950_4E47u || bytes.int32(4) != 0x0D0A_1A0Au) {
        return UnspecifiedSize
    }

    val size = IntPair(bytes.int32(16).toInt(), bytes.int32(20).toInt())
    var offset = 33 // Skip the signature and IHDR.
    while (offset <= bytes.size - 12) {
        val length = bytes.int32(offset).toInt()
        if (length !in 0..bytes.size - offset - 12) break
        when (bytes.int32(offset + 4)) {
            0x6558_4966u -> { // eXIf
                val end = offset + 8 + length
                if (bytes.crc32(offset + 4, end) == bytes.int32(end)) {
                    val orientation = bytes.tiffOrientation(offset + 8, end)
                    return if (orientation in 5..8 && rotatesPng.await()) size.swapped() else size
                }
            }
            0x4944_4154u, 0x4945_4E44u -> break // IDAT or IEND
        }
        offset += length + 12
    }
    return size
}

private val crc32Table by lazy {
    IntArray(256) { value ->
        var crc = value.toUInt()
        repeat(8) {
            crc = if (crc and 1u != 0u) (crc shr 1) xor 0xEDB8_8320u else crc shr 1
        }
        crc.toInt()
    }
}

// PNG checksums cover the chunk type and data, excluding the length.
private fun ByteArray.crc32(start: Int, end: Int): UInt {
    val table = crc32Table
    var crc = -1
    for (i in start until end) {
        crc = (crc ushr 8) xor table[(crc xor this[i].toInt()) and 0xFF]
    }
    return crc.inv().toUInt()
}

internal fun getJpegSize(bytes: ByteArray): IntPair {
    if (bytes.size < 2 || bytes.int16(0) != 0xFFD8u) return UnspecifiedSize

    var offset = 2
    var size = UnspecifiedSize
    var deferredHeightOffset = -1
    var swapDimensions: Boolean? = null
    while (offset <= bytes.size - 4) {
        val marker = bytes.int16(offset)
        if (marker !in 0xFF01u..0xFFFEu) { // Skip padding and repeated 0xFF fill bytes.
            offset++
            continue
        }
        if (marker == 0xFFD9u) break // End of image.
        if (marker == 0xFFDAu) { // Start of scan. EXIF can appear after the frame header.
            if (deferredHeightOffset >= 0) {
                val height = bytes.jpegLineCount(offset + 2) ?: return UnspecifiedSize
                // Browsers require the height in the frame header. We own the encoded bytes.
                bytes[deferredHeightOffset] = (height shr 8).toByte()
                bytes[deferredHeightOffset + 1] = height.toByte()
                size = IntPair(bytes.int16(deferredHeightOffset + 2).toInt(), height)
            }
            return if (swapDimensions == true) size.swapped() else size
        }

        offset += 2
        val length = bytes.int16(offset).toInt()
        if (length !in 2..bytes.size - offset) break

        when (marker) {
            // Browsers use only the first EXIF segment, even if it has no orientation tag.
            0xFFE1u -> if (swapDimensions == null && bytes.hasExifPrefix(offset + 2, length - 2)) {
                swapDimensions = bytes.tiffOrientation(offset + 8, offset + length) in 5..8
            }
            0xFFC4u, 0xFFC8u, 0xFFCCu -> Unit
            in 0xFFC0u..0xFFCFu -> { // Start of frame.
                if (length < 7) break
                val height = bytes.int16(offset + 3)
                if (height == 0u) {
                    deferredHeightOffset = offset + 3
                } else {
                    val width = bytes.int16(offset + 5)
                    size = IntPair(width.toInt(), height.toInt())
                }
            }
        }
        offset += length
    }
    return size
}

// A zero frame height defers the line count to the DNL marker after the first scan.
private fun ByteArray.jpegLineCount(scan: Int): Int? {
    val length = int16(scan).toInt()
    if (length !in 8..size - scan) return null

    var offset = scan + length
    while (offset <= size - 6) {
        if (this[offset++] != 0xFF.toByte()) continue
        when (this[offset].asInt()) {
            0xFFu -> continue // Fill byte.
            0x00u, in 0xD0u..0xD7u -> offset++ // Stuffed byte or restart marker.
            0xDCu -> {
                if (int16(offset + 1).toInt() !in 4..size - offset - 1) return null
                return int16(offset + 3).toInt().takeIf { it > 0 }
            }
            else -> return null
        }
    }
    return null
}

private fun IntPair.swapped() = IntPair(second, first)

private fun ByteArray.hasExifPrefix(start: Int, length: Int) =
    length >= 6 && int32(start) == 0x4578_6966u && int16(start + 4) == 0u // Exif\0\0

// Read the orientation from IFD0 without crossing the segment or chunk boundary.
private fun ByteArray.tiffOrientation(tiff: Int, end: Int): Int {
    if (end - tiff < 10) return 0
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

/** Assumes the current 10-byte VP8X header when locating subsequent WebP chunks. */
internal suspend fun getWebpSize(bytes: ByteArray): IntPair {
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
            if (bytes[20].asInt() and 0x08u != 0u && bytes.isWebpRotated()) size.swapped() else size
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

private suspend fun ByteArray.isWebpRotated(): Boolean {
    val length = int32(4, littleEndian = true).toInt()
    if (length !in 22..size - 8) return false
    val end = 8 + length
    var offset = 30 // Skip RIFF, WEBP, and VP8X.
    while (offset <= end - 8) {
        val start = offset + 8
        val chunkSize = int32(offset + 4, littleEndian = true).toInt()
        if (chunkSize !in 0..end - start) break
        if (int32(offset) == 0x4558_4946u) { // EXIF
            val prefixed = hasExifPrefix(start, chunkSize)
            val tiff = if (prefixed) start + 6 else start
            if (tiffOrientation(tiff, start + chunkSize) !in 5..8) return false
            return if (prefixed) rotatesPrefixedWebp.await() else rotatesWebp.await()
        }
        offset = start + chunkSize + (chunkSize and 1) // RIFF chunks are even-padded.
    }
    return false
}

// Browsers differ in which images they auto-orient. Check once per encoding using a
// 16x8 image with orientation 6, only when the first rotated image needs it.
private fun detectsRotation(base64: String) = lazy {
    val result = CompletableDeferred<Boolean>()
    val blob = Blob(JsArray<JsAny?>().apply { set(0, Base64.decode(base64).toInt8Array()) })
    val _ = createImageBitmap(blob).then(
        onFulfilled = { bitmap ->
            result.complete(bitmap.width < bitmap.height)
            bitmap.close()
            null
        },
        onRejected = { result.complete(false); null },
    )
    result
}

private external fun createImageBitmap(blob: Blob): Promise<ImageBitmap>

private val rotatesPng by detectsRotation(
    "iVBORw0KGgoAAAANSUhEUgAAABAAAAAIAQAAAADYDUI6AAAAGmVYSWZJSSoACAAAAAEAEgEDAAEAAAAG" +
        "AAAAAAAAALdIESkAAAAOSURBVAjXY2D4z4ANAQBbvAf5ocdF6gAAAABJRU5ErkJggg==",
)

private val rotatesWebp by detectsRotation(
    "UklGRl4AAABXRUJQVlA4WAoAAAAIAAAADwAABwAAVlA4IB4AAABQAQCdASoQAAgAAIAIJaQABHQAAP60" +
        "///+GmAAAABFWElGGgAAAElJKgAIAAAAAQASAQMAAQAAAAYAAAAAAAAA",
)

private val rotatesPrefixedWebp by detectsRotation(
    "UklGRmQAAABXRUJQVlA4WAoAAAAIAAAADwAABwAAVlA4IB4AAABQAQCdASoQAAgAAIAIJaQABHQAAP60" +
        "///+GmAAAABFWElGIAAAAEV4aWYAAElJKgAIAAAAAQASAQMAAQAAAAYAAAAAAAAA",
)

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

internal actual fun tryMakeData(source: ImageSource): Data? = null
