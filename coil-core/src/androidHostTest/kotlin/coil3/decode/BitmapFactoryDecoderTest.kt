package coil3.decode

import coil3.request.Options
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.ForwardingFileSystem
import okio.Path
import okio.Path.Companion.toPath
import okio.Source
import okio.fakefilesystem.FakeFileSystem
import org.junit.Test

/** Regression tests: https://github.com/coil-kt/coil/issues/3725 */
class BitmapFactoryDecoderTest : RobolectricTest() {

    @Test
    fun `file image source reopens stream for bounds probing without peek buffering`() = runTest {
        val fakeFileSystem = FakeFileSystem()
        val path = "/large_unrecognized.tiff".toPath()
        fakeFileSystem.write(path) {
            write(ByteArray(256 * 1024) { 0x49 })
        }

        var openCount = 0
        val trackingFileSystem = object : ForwardingFileSystem(fakeFileSystem) {
            override fun source(file: Path): Source {
                openCount++
                return super.source(file)
            }
        }

        val imageSource = ImageSource(file = path, fileSystem = trackingFileSystem)
        val decoder = BitmapFactoryDecoder(
            source = imageSource,
            options = Options(context),
        )

        imageSource.use {
            val result = decoder.decode()
            assertNotNull(result.image)
            assertEquals(2, openCount)
            assertEquals(0L, imageSource.sourceOrNull()?.buffer?.size ?: 0L)
        }
    }

    @Test
    fun `buffered source image source still uses peek path`() = runTest {
        val fakeFileSystem = FakeFileSystem()
        val payload = ByteArray(16 * 1024) { 0x42 }
        val buffer = Buffer().apply { write(payload) }
        val imageSource = ImageSource(source = buffer, fileSystem = fakeFileSystem)
        val decoder = BitmapFactoryDecoder(
            source = imageSource,
            options = Options(context),
        )

        imageSource.use {
            val result = decoder.decode()
            assertNotNull(result.image)
        }
    }
}
