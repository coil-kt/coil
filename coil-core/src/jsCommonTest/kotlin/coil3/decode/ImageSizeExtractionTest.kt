package coil3.decode

import coil3.request.Options
import coil3.size.Size
import coil3.test.utils.context
import coil3.toBitmap
import coil3.util.IntPair
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.decodeHex
import org.jetbrains.skia.Color
import org.jetbrains.skia.impl.use

class ImageSizeExtractionTest {
    private val jpeg = (
        "/9j/4AAQSkZJRgABAQEBLAEsAAD/2wBDABoSExcTEBoXFRcdGxofJ0AqJyMjJ084PC9AXVJiYVxSWlln" +
            "dJR+Z22Mb1laga+CjJmepqemZHy2w7ShwZSjpp//2wBDARsdHSciJ0wqKkyfalpqn5+fn5+fn5+fn5+f" +
            "n5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5+fn5//wgARCAAKAAoDAREAAhEBAxEB/8QA" +
            "FwAAAwEAAAAAAAAAAAAAAAAAAAEEBf/EABYBAQEBAAAAAAAAAAAAAAAAAAADAv/aAAwDAQACEAMQAAAB" +
            "zc6aYUTn/8QAGRAAAQUAAAAAAAAAAAAAAAAAAAECEjEy/9oACAEBAAEFArIqN0f/xAAaEQACAgMAAAAA" +
            "AAAAAAAAAAAAAgEQEiEx/9oACAEDAQE/AWbRlA3K/8QAGREAAgMBAAAAAAAAAAAAAAAAADEBAhAS/9oA" +
            "CAECAQE/AUdQWWf/xAAXEAADAQAAAAAAAAAAAAAAAAAAEBEx/9oACAEBAAY/AoY//8QAGhABAAEFAAAA" +
            "AAAAAAAAAAAAAQAQESExQf/aAAgBAQABPyHkGabXFbz/2gAMAwEAAgADAAAAEN+//8QAGREAAwADAAAA" +
            "AAAAAAAAAAAAAAERITFh/9oACAEDAQE/EEtMSHQ2CR//xAAZEQEBAAMBAAAAAAAAAAAAAAABABExQWH/" +
            "2gAIAQIBAT8Q6VvS2QGL/8QAGhAAAwEAAwAAAAAAAAAAAAAAAAEhETFBUf/aAAgBAQABPxCvLSdjW8bD" +
            "41SmhXz6f//Z"
        ).decodeBase64()!!.toByteArray()
    private val png = (
        "iVBORw0KGgoAAAANSUhEUgAAAAoAAAAKCAIAAAACUFjqAAAAAXNSR0IB2cksfwAAAARnQU1BAACxjwv8" +
            "YQUAAAAgY0hSTQAAeiYAAICEAAD6AAAAgOgAAHUwAADqYAAAOpgAABdwnLpRPAAAAAlwSFlzAAAuIwAA" +
            "LiMBeKU/dgAAAAd0SU1FB+oCCwkxF5yV/98AAABdSURBVBjTtc6xDcIwFATQ58iFC6QwhSX2iJiBnuUy" +
            "ARWTZAhkOpcpEihsRJfX/K+75gJudrNWwJORN1NXD9u5+C3ixcMRQh+d7lKGuoh9nbLzFcp3uT/LG3VR" +
            "Ps8KSNENWM+pI9YAAAAASUVORK5CYII="
        ).decodeBase64()!!.toByteArray()
    private val webp = (
        "UklGRqIAAABXRUJQVlA4IJYAAADwAgCdASoKAAoAAMASJbACdLoAkQDpAPRJB8C1GwNIEAD+/6IdbkpT" +
            "r3YsZ4X/1vOP/VLJh8T8lz82YxIyGV47BcfOmEaVCS1fRi4yFYwxUOO1HZ89ljeH9gTrmUf/FaTKevz1" +
            "/G/8YFv+Dfdfb0/Jwsv/hyn3h7/R9ttfrBnO/3I985yfjf+MC2qOZeXV+Tcq/+CCAAA="
        ).decodeBase64()!!.toByteArray()
    private val webp_VP8L = (
        "UklGRswAAABXRUJQVlA4TL8AAAAvCAACAE/BNpIkJ/NaWwIN+QeIy5EG20aSFPUxPpP9+uw++/OJUSRJ" +
            "iqqXQcL697e/4+v5DyAICAJgYAiAIIAwJcAIqAamgCTRn/zZtAuUCGT6pJG41LBDeCgnb7+oUvV3sr35" +
            "nodOn+ffzvqK0+T4beXQjyKC/CzNRlkCDCRJMpzttfds7vki+h/FNNY2+hirZe0QfQjlvA0iUMi87RtN" +
            "CVeZgXQEhDIIjv04E4UUON7vjkFKnN//xCAVSfdzAQA="
        ).decodeBase64()!!.toByteArray()
    private val webp_VP8X = (
        "UklGRiQDAABXRUJQVlA4WAoAAAAgAAAABwAABwAASUNDUKACAAAAAAKgbGNtcwRAAABtbnRyUkdCIFhZ" +
            "WiAH6gADAAMAFQA7ACBhY3NwQVBQTAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA9tYAAQAAAADTLWxj" +
            "bXMAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA1kZXNjAAABIAAA" +
            "AEBjcHJ0AAABYAAAADZ3dHB0AAABmAAAABRjaGFkAAABrAAAACxyWFlaAAAB2AAAABRiWFlaAAAB7AAA" +
            "ABRnWFlaAAACAAAAABRyVFJDAAACFAAAACBnVFJDAAACFAAAACBiVFJDAAACFAAAACBjaHJtAAACNAAA" +
            "ACRkbW5kAAACWAAAACRkbWRkAAACfAAAACRtbHVjAAAAAAAAAAEAAAAMZW5VUwAAACQAAAAcAEcASQBN" +
            "AFAAIABiAHUAaQBsAHQALQBpAG4AIABzAFIARwBCbWx1YwAAAAAAAAABAAAADGVuVVMAAAAaAAAAHABQ" +
            "AHUAYgBsAGkAYwAgAEQAbwBtAGEAaQBuAABYWVogAAAAAAAA9tYAAQAAAADTLXNmMzIAAAAAAAEMQgAA" +
            "Bd7///MlAAAHkwAA/ZD///uh///9ogAAA9wAAMBuWFlaIAAAAAAAAG+gAAA49QAAA5BYWVogAAAAAAAA" +
            "JJ8AAA+EAAC2xFhZWiAAAAAAAABilwAAt4cAABjZcGFyYQAAAAAAAwAAAAJmZgAA8qcAAA1ZAAAT0AAA" +
            "CltjaHJtAAAAAAADAAAAAKPXAABUfAAATM0AAJmaAAAmZwAAD1xtbHVjAAAAAAAAAAEAAAAMZW5VUwAA" +
            "AAgAAAAcAEcASQBNAFBtbHVjAAAAAAAAAAEAAAAMZW5VUwAAAAgAAAAcAHMAUgBHAEJWUDggXgAAADAC" +
            "AJ0BKggACAAAwBIlsAJ0ugH4AALPcx3gAP7/uxe17up9/+aTPv/y6r/41ak0v5gXaD6ln/ZB83KC/1/p" +
            "vpt+76Zy/Bl2/uXv+ZqHfL4BJ6v8lOMxG+DLt/bsAAA="
        ).decodeBase64()!!.toByteArray()
    private val bmp = (
        "Qk1uAgAAAAAAAIoAAAB8AAAACwAAAAsAAAABACAAAwAAAOQBAAATCwAAEwsAAAAAAAAAAAAAAAD/AAD/" +
            "AAD/AAAAAAAA/0JHUnMAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA" +
            "AAACAAAAAAAAAAAAAAAAAAAAAAIA/wABAP8AAAL/AAAC/wIAAf8BAAD/AEQF/wJ5Ev8Fkhn/A4wT/wB0" +
            "A/8AAgD/AAEA/wAAAv8AAAL/AQAB/wAAAP8FTQ3/GY8o/yWxN/8cqC7/A4wT/wEAAP8AAAD/AAAC/wAA" +
            "Av8AAAH/AAAA/whQEP8ekyv/K7g8/yWxN/8Fkhn/AgAA/wAAAP8AAAL/AAAC/wAAAf8AAAD/B0MO/xZ4" +
            "Iv8ekyv/GY8o/wJ5Ef8CAAH/AAAB/wAAAP8AAQD/AQAB/wEAAf8CJQX/B0MO/whQEP8FTQ3/AEMF/wEA" +
            "C/8AAAX/AAAB/wAAAP8BAAP/AgEE/wEAAf8AAAD/AAAA/wEAAP8CAAD/AQEl/wkKQv8HCVf/BgtW/wMF" +
            "Nv8BAAT/AgAB/wEAAP8BAAD/AgAB/wIAAf8CAjn/ExVq/xMXkP8RF4z/BwxZ/wAAAv8BAAD/AgAA/wIA" +
            "AP8AAAH/AAAC/wICPv8VFXX/GRyi/xUYm/8ICmH/AAAB/wACAP8BAQD/AgAA/wAAAP8AAAH/AwI8/xoX" +
            "bv8YFoz/FBWG/wkKVf8AAAH/AAIA/wECAP8CAQD/AAEA/wABAP8BADf/CAJV/wQCbf8CAmj/AQFB/wAB" +
            "Bv8AAgD/AQIA/wIBAP8AAgD/AAIA/w=="
        ).decodeBase64()!!.toByteArray()

    // 16x8 images with a black left half, a white right half, and EXIF orientation 6.
    private val rotatedJpeg = (
        "/9j/4QAiRXhpZgAASUkqAAgAAAABABIBAwABAAAABgAAAAAAAAD/4AAQSkZJRgABAQAAAQABAAD/2wBD" +
            "AAIBAQEBAQIBAQECAgICAgQDAgICAgUEBAMEBgUGBgYFBgYGBwkIBgcJBwYGCAsICQoKCgoKBggLDAsK" +
            "DAkKCgr/wAALCAAIABABAREA/8QAFAABAAAAAAAAAAAAAAAAAAAACv/EABQQAQAAAAAAAAAAAAAAAAAA" +
            "AAD/2gAIAQEAAD8AP+f4/9k="
        ).decodeBase64()!!.toByteArray()
    private val rotatedPng = (
        "iVBORw0KGgoAAAANSUhEUgAAABAAAAAIAQAAAADYDUI6AAAAGmVYSWZJSSoACAAAAAEAEgEDAAEAAAAG" +
            "AAAAAAAAALdIESkAAAAOSURBVAjXY2D4z4ANAQBbvAf5ocdF6gAAAABJRU5ErkJggg=="
        ).decodeBase64()!!.toByteArray()
    private val rotatedWebp = (
        "UklGRl4AAABXRUJQVlA4WAoAAAAIAAAADwAABwAAVlA4IB4AAABQAQCdASoQAAgAAIAIJaQABHQAAP60" +
            "///+GmAAAABFWElGGgAAAElJKgAIAAAAAQASAQMAAQAAAAYAAAAAAAAA"
        ).decodeBase64()!!.toByteArray()
    private val prefixedWebp = (
        "UklGRmQAAABXRUJQVlA4WAoAAAAIAAAADwAABwAAVlA4IB4AAABQAQCdASoQAAgAAIAIJaQABHQAAP60" +
            "///+GmAAAABFWElGIAAAAEV4aWYAAElJKgAIAAAAAQASAQMAAQAAAAYAAAAAAAAA"
        ).decodeBase64()!!.toByteArray()

    @Test
    fun jpegOrientationIncludesMirroredAndInvalidValues() = runTest {
        for (orientation in 0..9) {
            val bytes = rotatedJpeg.copyOf()
            bytes[30] = orientation.toByte() // TIFF orientation value, little endian.
            val expected = if (orientation in 5..8) IntPair(8, 16) else IntPair(16, 8)
            assertEquals(expected, getOriginalSize(bytes), "Orientation $orientation")
        }
    }

    @Test
    fun jpegBigEndianOrientationAfterAnotherTag() {
        // IFD0 starts at offset 12 and contains ImageWidth followed by Orientation.
        val tiff = (
            "4d4d002a0000000c000000000002" +
                "010000040000000100000010" +
                "011200030000000100070000" +
                "00000000"
            ).decodeHex().toByteArray()
        val bytes = rotatedJpeg.copyOf(12) + tiff + rotatedJpeg.copyOfRange(38, rotatedJpeg.size)
        bytes[5] = (8 + tiff.size).toByte()
        assertEquals(IntPair(8, 16), getJpegSize(bytes))
    }

    @Test
    fun jpegInvalidExifKeepsEncodedDimensions() {
        for (index in listOf(10, 12, 14, 19, 24, 26)) {
            // Corrupt the prefix, byte order, magic, IFD offset, tag type, or value count.
            val bytes = rotatedJpeg.copyOf().apply { this[index] = -1 }
            assertEquals(IntPair(16, 8), getJpegSize(bytes), "Byte $index")
        }
    }

    @Test
    fun jpegOrientationEntryCannotExtendIntoNextSegment() {
        // End APP1 after the orientation value but before the end of its 12-byte entry.
        val bytes = rotatedJpeg.copyOf(32) + rotatedJpeg.copyOfRange(38, rotatedJpeg.size)
        bytes[5] = 28
        assertEquals(IntPair(16, 8), getJpegSize(bytes))
    }

    @Test
    fun jpegUsesOnlyTheFirstExifSegment() {
        // Prepend an EXIF segment with ImageWidth but no Orientation.
        val first = rotatedJpeg.copyOfRange(2, 38).apply {
            this[20] = 0 // Change the tag from 0x0112 to 0x0100.
            this[28] = 16
        }
        val bytes = rotatedJpeg.copyOf(2) + first + rotatedJpeg.copyOfRange(2, rotatedJpeg.size)
        assertEquals(IntPair(16, 8), getJpegSize(bytes))
    }

    @Test
    fun jpegSkipsNonExifApp1Segments() {
        val app1 = "ffe1000674657374".decodeHex().toByteArray()
        val bytes = rotatedJpeg.copyOf(2) + app1 + rotatedJpeg.copyOfRange(2, rotatedJpeg.size)
        assertEquals(IntPair(8, 16), getJpegSize(bytes))
    }

    @Test
    fun jpegExifAfterFrameHeader() {
        // Move the APP1 segment after SOF and add a fill byte before the marker.
        val frameEnd = rotatedJpeg.indexOf(0xC0.toByte()) + 12
        val bytes = rotatedJpeg.copyOf(2) + rotatedJpeg.copyOfRange(38, frameEnd) +
            0xFF.toByte() + rotatedJpeg.copyOfRange(2, 38) +
            rotatedJpeg.copyOfRange(frameEnd, rotatedJpeg.size)
        assertEquals(IntPair(8, 16), getJpegSize(bytes))
    }

    @Test
    fun jpegKeepsOrientationAcrossPaddingAfterFrameHeader() {
        val frameEnd = rotatedJpeg.indexOf(0xC0.toByte()) + 12
        val bytes = rotatedJpeg.copyOf(frameEnd) + byteArrayOf(0) +
            rotatedJpeg.copyOfRange(frameEnd, rotatedJpeg.size)
        assertEquals(IntPair(8, 16), getJpegSize(bytes))
    }

    private fun jpegWithDeferredHeight(tail: String): ByteArray {
        // Clear the SOF height and replace EOI with the supplied end of the first scan.
        val bytes = rotatedJpeg.copyOf(rotatedJpeg.size - 2)
        bytes[bytes.indexOf(0xC0.toByte()) + 5] = 0
        return bytes + tail.decodeHex().toByteArray()
    }

    @Test
    fun jpegDecodesDeferredHeightWithOrientation() = runTest {
        val bytes = jpegWithDeferredHeight("ffdc00040008ffd9")
        val result = decodeBitmap(Options(context, size = Size(8, 8)), bytes)
        result.image.toBitmap().use { bitmap ->
            assertEquals(4, bitmap.width)
            assertEquals(8, bitmap.height)
        }
    }

    @Test
    fun jpegDeferredHeightSkipsStuffedBytesRestartsAndFill() {
        val bytes = jpegWithDeferredHeight("ff00dcffd0ffd7ffffdc00040123ffd9")
        bytes[30] = 1 // No rotation.
        val heightOffset = bytes.indexOf(0xC0.toByte()) + 4
        assertEquals(IntPair(16, 0x123), getJpegSize(bytes))
        assertEquals(1, bytes[heightOffset].toInt())
        assertEquals(0x23, bytes[heightOffset + 1].toInt())
    }

    @Test
    fun jpegInvalidDeferredHeightLeavesBytesUnchanged() {
        val tails = listOf(
            "ffd9", // Missing DNL.
            "ffdc000400", // Truncated line count.
            "ffdc00030008", // Short segment.
            "ffdc00050008", // Truncated segment.
            "ffdc00040000", // Zero lines.
            "ffd9ffdc00040008", // DNL after the end of the image.
        )
        for (tail in tails) {
            val bytes = jpegWithDeferredHeight(tail)
            val original = bytes.copyOf()
            assertEquals(UnspecifiedSize, getJpegSize(bytes), tail)
            assertContentEquals(original, bytes, tail)
        }
    }

    @Test
    fun pngIgnoresExifWithInvalidCrc() = runTest {
        val bytes = rotatedPng.copyOf().apply { this[67] = 0 } // Corrupt only the eXIf CRC.
        assertEquals(IntPair(16, 8), getPngSize(bytes))
    }

    @Test
    fun pngReadsValidExifAfterCorruptChunk() = runTest {
        val prefix = rotatedPng.copyOf(71).apply { this[67] = 0 } // Corrupt the first eXIf CRC.
        val bytes = prefix + rotatedPng.copyOfRange(33, rotatedPng.size)
        assertEquals(getPngSize(rotatedPng), getPngSize(bytes))
        bytes[59] = 1 // The corrupt chunk's orientation must not affect the result.
        assertEquals(getPngSize(rotatedPng), getPngSize(bytes))
    }

    @Test
    fun pngIgnoresExifAfterImageData() = runTest {
        // Move eXIf from immediately after IHDR to immediately before IEND.
        val end = rotatedPng.size - 12
        val bytes = rotatedPng.copyOf(33) + rotatedPng.copyOfRange(71, end) +
            rotatedPng.copyOfRange(33, 71) + rotatedPng.copyOfRange(end, rotatedPng.size)
        assertEquals(IntPair(16, 8), getPngSize(bytes))
    }

    @Test
    fun webpSkipsPaddedChunksBeforeExif() = runTest {
        // Insert an odd-length unknown chunk and its padding after VP8X.
        val chunk = "4a554e4b010000000100".decodeHex().toByteArray()
        val bytes = rotatedWebp.copyOf(30) + chunk + rotatedWebp.copyOfRange(30, rotatedWebp.size)
        bytes[4] = (bytes.size - 8).toByte()
        assertEquals(getWebpSize(rotatedWebp), getWebpSize(bytes))
    }

    @Test
    fun malformedExifChunksKeepEncodedSize() = runTest {
        val png = rotatedPng.copyOf().apply { this[33] = -1 } // Oversized eXIf.
        val webp = rotatedWebp.copyOf().apply { this[75] = -1 } // Oversized EXIF.
        assertEquals(IntPair(16, 8), getPngSize(png))
        assertEquals(IntPair(16, 8), getWebpSize(webp))
        assertEquals(IntPair(16, 8), getWebpSize(rotatedWebp.copyOf(80)))
    }

    @Test
    fun resizedImagesMatchBrowserOrientation() = runTest {
        val options = Options(context, size = Size(8, 8))
        for (bytes in listOf(rotatedJpeg, rotatedPng, rotatedWebp, prefixedWebp)) {
            val result = decodeBitmap(options, bytes.copyOf())
            assertTrue(result.isSampled)
            result.image.toBitmap().use { bitmap ->
                // Browsers can ignore EXIF in some formats. The white half should always
                // be at the far end of the longer axis.
                val topRight = Color.getR(bitmap.getColor(bitmap.width - 1, 0))
                val bottomLeft = Color.getR(bitmap.getColor(0, bitmap.height - 1))
                assertTrue(maxOf(topRight, bottomLeft) > 240)
                assertTrue(minOf(topRight, bottomLeft) < 15)
                assertEquals(if (topRight > bottomLeft) 8 else 4, bitmap.width)
                assertEquals(if (topRight > bottomLeft) 4 else 8, bitmap.height)
            }
        }
    }

    @Test
    fun truncatedJpegSegments() {
        val sof = rotatedJpeg.indexOf(0xC0.toByte()) - 1
        for (length in 0 until sof + 13) {
            assertEquals(UnspecifiedSize, getJpegSize(rotatedJpeg.copyOf(length)))
        }
        // The frame header is complete, but the browser cannot load the truncated image.
        assertEquals(IntPair(16, 8), getJpegSize(rotatedJpeg.copyOf(sof + 13)))
    }

    @Test
    fun testPngSizeExtraction() = runTest {
        assertEquals(UnspecifiedSize, getPngSize(jpeg))
        assertEquals(UnspecifiedSize, getPngSize(webp))
        assertEquals(UnspecifiedSize, getPngSize(webp_VP8X))
        assertEquals(UnspecifiedSize, getPngSize(webp_VP8L))
        assertEquals(UnspecifiedSize, getPngSize(bmp))
        assertEquals(IntPair(10, 10), getPngSize(png))
    }

    @Test
    fun testJpegSizeExtraction() {
        assertEquals(UnspecifiedSize, getJpegSize(png))
        assertEquals(UnspecifiedSize, getJpegSize(webp))
        assertEquals(UnspecifiedSize, getJpegSize(webp_VP8X))
        assertEquals(UnspecifiedSize, getJpegSize(webp_VP8L))
        assertEquals(UnspecifiedSize, getJpegSize(bmp))
        assertEquals(IntPair(10, 10), getJpegSize(jpeg))
    }

    @Test
    fun testWebpSizeExtraction() = runTest {
        assertEquals(UnspecifiedSize, getWebpSize(png))
        assertEquals(UnspecifiedSize, getWebpSize(jpeg))
        assertEquals(UnspecifiedSize, getWebpSize(bmp))
        assertEquals(IntPair(10, 10), getWebpSize(webp))
        assertEquals(IntPair(9, 9), getWebpSize(webp_VP8L))
        assertEquals(IntPair(8, 8), getWebpSize(webp_VP8X))
    }

    @Test
    fun testShortHeaders() = runTest {
        assertEquals(UnspecifiedSize, getPngSize(png.copyOf(23)))
        assertEquals(IntPair(16, 8), getPngSize(rotatedPng.copyOf(48)))
        assertEquals(UnspecifiedSize, getJpegSize(jpeg.copyOf(9)))
        assertEquals(UnspecifiedSize, getWebpSize(webp.copyOf(29)))
        assertEquals(UnspecifiedSize, getPngSize(byteArrayOf()))
        assertEquals(UnspecifiedSize, getJpegSize(byteArrayOf()))
        assertEquals(UnspecifiedSize, getWebpSize(byteArrayOf()))
    }

    @Test
    fun testInvalidWebpHeaders() = runTest {
        val invalidLossy = webp.copyOf().apply { this[23] = 0 }
        val invalidLossless = webp_VP8L.copyOf().apply { this[20] = 0 }
        val unknownChunk = webp.copyOf().apply { this[12] = 0 }
        assertEquals(UnspecifiedSize, getWebpSize(invalidLossy))
        assertEquals(UnspecifiedSize, getWebpSize(invalidLossless))
        assertEquals(UnspecifiedSize, getWebpSize(unknownChunk))
    }

    @Test
    fun testSizeExtraction() = runTest {
        assertEquals(IntPair(10, 10), getOriginalSize(jpeg))
        assertEquals(IntPair(10, 10), getOriginalSize(png))
        assertEquals(IntPair(10, 10), getOriginalSize(webp))
        assertEquals(IntPair(9, 9), getOriginalSize(webp_VP8L))
        assertEquals(IntPair(8, 8), getOriginalSize(webp_VP8X))
    }

    @Test
    fun testDecodeImageAsync() = runTest {
        decodeImageAsync(bmp.copyOf(), 11, 11).use { bitmap ->
            assertEquals(11, bitmap.width)
            assertEquals(11, bitmap.height)
        }
        assertEquals(IntPair(11, 11), getOriginalSize(bmp))
    }
}
