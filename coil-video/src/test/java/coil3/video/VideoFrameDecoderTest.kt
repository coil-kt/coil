package coil3.video

import android.media.MediaDataSource
import android.media.MediaMetadataRetriever
import coil3.decode.ImageSource
import coil3.request.Options
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import okio.fakefilesystem.FakeFileSystem
import org.junit.Test
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

class VideoFrameDecoderTest : RobolectricTest() {

    @Test
    @Config(shadows = [RejectingRetriever::class])
    fun setDataSourceFailureClosesFileHandle() = runTest {
        val fileSystem = FakeFileSystem()
        val file = fileSystem.workingDirectory / "invalid.mp4"
        fileSystem.write(file) { writeUtf8("invalid") }

        ImageSource(file, fileSystem).use { source ->
            assertFailsWith<IllegalArgumentException> {
                VideoFrameDecoder(source, Options(context)).decode()
            }
        }
        fileSystem.checkNoOpenFiles()
    }

    @Implements(MediaMetadataRetriever::class)
    class RejectingRetriever {
        @Implementation
        fun setDataSource(@Suppress("UNUSED_PARAMETER") source: MediaDataSource) {
            throw IllegalArgumentException("Unsupported media")
        }
    }
}
