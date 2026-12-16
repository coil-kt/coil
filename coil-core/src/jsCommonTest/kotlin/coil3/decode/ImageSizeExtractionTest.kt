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
    fun jpegExifAfterFrameHeader() = runTest {
        // Move the APP1 segment after SOF and add a fill byte before the marker.
        val frameEnd = rotatedJpeg.indexOf(0xC0.toByte()) + 12
        val bytes = rotatedJpeg.copyOf(2) + rotatedJpeg.copyOfRange(38, frameEnd) +
            0xFF.toByte() + rotatedJpeg.copyOfRange(2, 38) +
            rotatedJpeg.copyOfRange(frameEnd, rotatedJpeg.size)
        assertEquals(IntPair(8, 16), getJpegSize(bytes))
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
    fun truncatedJpegSegments() = runTest {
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
    fun testJpegSizeExtraction() = runTest {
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
