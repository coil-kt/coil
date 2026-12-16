package coil3.decode

import coil3.request.Options
import coil3.size.Size
import coil3.test.utils.context
import coil3.toBitmap
import coil3.util.IntPair
import kotlin.test.Test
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
        ).decodeBase64Image()
    private val png = (
        "iVBORw0KGgoAAAANSUhEUgAAAAoAAAAKCAIAAAACUFjqAAAAAXNSR0IB2cksfwAAAARnQU1BAACxjwv8" +
            "YQUAAAAgY0hSTQAAeiYAAICEAAD6AAAAgOgAAHUwAADqYAAAOpgAABdwnLpRPAAAAAlwSFlzAAAuIwAA" +
            "LiMBeKU/dgAAAAd0SU1FB+oCCwkxF5yV/98AAABdSURBVBjTtc6xDcIwFATQ58iFC6QwhSX2iJiBnuUy" +
            "ARWTZAhkOpcpEihsRJfX/K+75gJudrNWwJORN1NXD9u5+C3ixcMRQh+d7lKGuoh9nbLzFcp3uT/LG3VR" +
            "Ps8KSNENWM+pI9YAAAAASUVORK5CYII="
        ).decodeBase64Image()
    private val webp = (
        "UklGRqIAAABXRUJQVlA4IJYAAADwAgCdASoKAAoAAMASJbACdLoAkQDpAPRJB8C1GwNIEAD+/6IdbkpT" +
            "r3YsZ4X/1vOP/VLJh8T8lz82YxIyGV47BcfOmEaVCS1fRi4yFYwxUOO1HZ89ljeH9gTrmUf/FaTKevz1" +
            "/G/8YFv+Dfdfb0/Jwsv/hyn3h7/R9ttfrBnO/3I985yfjf+MC2qOZeXV+Tcq/+CCAAA="
        ).decodeBase64Image()
    private val webp_VP8L = (
        "UklGRswAAABXRUJQVlA4TL8AAAAvCAACAE/BNpIkJ/NaWwIN+QeIy5EG20aSFPUxPpP9+uw++/OJUSRJ" +
            "iqqXQcL697e/4+v5DyAICAJgYAiAIIAwJcAIqAamgCTRn/zZtAuUCGT6pJG41LBDeCgnb7+oUvV3sr35" +
            "nodOn+ffzvqK0+T4beXQjyKC/CzNRlkCDCRJMpzttfds7vki+h/FNNY2+hirZe0QfQjlvA0iUMi87RtN" +
            "CVeZgXQEhDIIjv04E4UUON7vjkFKnN//xCAVSfdzAQA="
        ).decodeBase64Image()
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
        ).decodeBase64Image()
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
        ).decodeBase64Image()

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
            assertEquals(expected, EncodedImage(bytes).getOriginalSize(), "Orientation $orientation")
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
        assertEquals(IntPair(8, 16), EncodedImage(bytes).getJpegSize())
    }

    @Test
    fun jpegInvalidExifKeepsEncodedDimensions() {
        for (index in listOf(10, 12, 14, 19, 24, 26)) {
            // Corrupt the prefix, byte order, magic, IFD offset, tag type, or value count.
            val bytes = rotatedJpeg.copyOf().apply { this[index] = -1 }
            assertEquals(IntPair(16, 8), EncodedImage(bytes).getJpegSize(), "Byte $index")
        }
    }

    @Test
    fun jpegOrientationEntryCannotExtendIntoNextSegment() {
        // End APP1 after the orientation value but before the end of its 12-byte entry.
        val bytes = rotatedJpeg.copyOf(32) + rotatedJpeg.copyOfRange(38, rotatedJpeg.size)
        bytes[5] = 28
        assertEquals(IntPair(16, 8), EncodedImage(bytes).getJpegSize())
    }

    @Test
    fun jpegExifAfterFrameHeader() {
        // Move the APP1 segment after SOF and add a fill byte before the marker.
        val frameEnd = rotatedJpeg.indexOf(0xC0.toByte()) + 12
        val bytes = rotatedJpeg.copyOf(2) + rotatedJpeg.copyOfRange(38, frameEnd) +
            0xFF.toByte() + rotatedJpeg.copyOfRange(2, 38) +
            rotatedJpeg.copyOfRange(frameEnd, rotatedJpeg.size)
        assertEquals(IntPair(8, 16), EncodedImage(bytes).getJpegSize())
    }

    @Test
    fun resizedImagesMatchBrowserOrientation() = runTest {
        val options = Options(context, size = Size(8, 8))
        for (bytes in listOf(rotatedJpeg, rotatedPng, rotatedWebp, prefixedWebp)) {
            val result = decodeBitmap(options, bytes)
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
            assertEquals(UnspecifiedSize, EncodedImage(rotatedJpeg.copyOf(length)).getJpegSize())
        }
        // The frame header is complete, but the browser cannot load the truncated image.
        assertEquals(IntPair(16, 8), EncodedImage(rotatedJpeg.copyOf(sof + 13)).getJpegSize())
    }

    @Test
    fun testPngSizeExtraction() = runTest {
        assertEquals(UnspecifiedSize, jpeg.getPngSize())
        assertEquals(UnspecifiedSize, webp.getPngSize())
        assertEquals(UnspecifiedSize, webp_VP8X.getPngSize())
        assertEquals(UnspecifiedSize, webp_VP8L.getPngSize())
        assertEquals(UnspecifiedSize, bmp.getPngSize())
        assertEquals(IntPair(10, 10), png.getPngSize())
    }

    @Test
    fun testJpegSizeExtraction() {
        assertEquals(UnspecifiedSize, png.getJpegSize())
        assertEquals(UnspecifiedSize, webp.getJpegSize())
        assertEquals(UnspecifiedSize, webp_VP8X.getJpegSize())
        assertEquals(UnspecifiedSize, webp_VP8L.getJpegSize())
        assertEquals(UnspecifiedSize, bmp.getJpegSize())
        assertEquals(IntPair(10, 10), jpeg.getJpegSize())
    }

    @Test
    fun testWebpSizeExtraction() = runTest {
        assertEquals(UnspecifiedSize, png.getWebpSize())
        assertEquals(UnspecifiedSize, jpeg.getWebpSize())
        assertEquals(UnspecifiedSize, bmp.getWebpSize())
        assertEquals(IntPair(10, 10), webp.getWebpSize())
        assertEquals(IntPair(9, 9), webp_VP8L.getWebpSize())
        assertEquals(IntPair(8, 8), webp_VP8X.getWebpSize())
    }

    @Test
    fun testShortHeaders() = runTest {
        assertEquals(UnspecifiedSize, EncodedImage(png.bytes.copyOf(23)).getPngSize())
        assertEquals(IntPair(16, 8), EncodedImage(rotatedPng.copyOf(48)).getPngSize())
        assertEquals(UnspecifiedSize, EncodedImage(jpeg.bytes.copyOf(9)).getJpegSize())
        assertEquals(UnspecifiedSize, EncodedImage(webp.bytes.copyOf(29)).getWebpSize())
        val empty = EncodedImage(byteArrayOf())
        assertEquals(UnspecifiedSize, empty.getPngSize())
        assertEquals(UnspecifiedSize, empty.getJpegSize())
        assertEquals(UnspecifiedSize, empty.getWebpSize())
    }

    @Test
    fun testInvalidWebpHeaders() = runTest {
        val invalidLossy = webp.bytes.copyOf().apply { this[23] = 0 }
        val invalidLossless = webp_VP8L.bytes.copyOf().apply { this[20] = 0 }
        val unknownChunk = webp.bytes.copyOf().apply { this[12] = 0 }
        assertEquals(UnspecifiedSize, EncodedImage(invalidLossy).getWebpSize())
        assertEquals(UnspecifiedSize, EncodedImage(invalidLossless).getWebpSize())
        assertEquals(UnspecifiedSize, EncodedImage(unknownChunk).getWebpSize())
    }

    @Test
    fun testSizeExtraction() = runTest {
        assertEquals(IntPair(10, 10), jpeg.getOriginalSize())
        assertEquals(IntPair(10, 10), png.getOriginalSize())
        assertEquals(IntPair(10, 10), webp.getOriginalSize())
        assertEquals(IntPair(9, 9), webp_VP8L.getOriginalSize())
        assertEquals(IntPair(8, 8), webp_VP8X.getOriginalSize())
    }

    @Test
    fun testDecodeImageAsync() = runTest {
        decodeImageAsync(bmp.blob, 11, 11).use { bitmap ->
            assertEquals(11, bitmap.width)
            assertEquals(11, bitmap.height)
        }
        assertEquals(IntPair(11, 11), bmp.getOriginalSize())
    }
}

private fun String.decodeBase64Image() = EncodedImage(decodeBase64()!!.toByteArray())
