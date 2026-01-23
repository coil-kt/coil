package coil3.gif

import coil3.decode.ImageSource
import coil3.request.Options
import coil3.test.utils.FakeTimeSource
import coil3.test.utils.context
import coil3.toBitmap
import coil3.util.ServiceLoaderComponentRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.ByteString.Companion.decodeHex
import okio.fakefilesystem.FakeFileSystem
import org.jetbrains.skia.Color
import org.jetbrains.skia.impl.use

class AnimatedSkiaImageTest {

    @Test
    fun serviceLoaderFindsDecoder() {
        val decoders = ServiceLoaderComponentRegistry.decoders
        assertTrue(decoders.any { it.factory() is AnimatedSkiaImageDecoder.Factory })
    }

    @Test
    fun restorePreviousDisposalCompositesFramesCorrectly() = runTest {
        val timeSource = FakeTimeSource()
        val decoder = AnimatedSkiaImageDecoder(
            source = ImageSource(Buffer().write(DISPOSAL_GIF), FakeFileSystem()),
            options = Options(context),
            bufferedFramesCount = 1,
            timeSource = timeSource,
        )
        assertIs<AnimatedSkiaImage>(decoder.decode().image).use { image ->
            image.toBitmap().use { frame ->
                assertEquals(Color.RED, frame.getColor(0, 0))
                assertEquals(Color.RED, frame.getColor(3, 3))
            }

            timeSource.advanceBy(100.milliseconds)
            image.toBitmap().use { frame ->
                assertEquals(Color.GREEN, frame.getColor(0, 0))
                assertEquals(Color.RED, frame.getColor(3, 3))
            }

            timeSource.advanceBy(100.milliseconds)
            image.toBitmap().use { frame ->
                assertEquals(Color.RED, frame.getColor(0, 0))
                assertEquals(Color.BLUE, frame.getColor(3, 3))
            }
        }
    }

    companion object {
        private val DISPOSAL_GIF = """
            47494638396104000400f00000ff000000000021ff0b4e45545343415045322e300301000000
            21f904040a0000002c0000000004000400000204848f09050021f9040c0a0000002c00000000
            010001008000ff00000000020244010021f904040a0000002c0300030001000100800000ff0000
            0002024401003b
        """.trimIndent().replace("\n", "").decodeHex()
    }
}
