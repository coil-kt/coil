package coil3.decode

import coil3.Bitmap
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.size.Size
import coil3.test.utils.context
import coil3.transform.Transformation
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import okio.ByteString.Companion.decodeBase64
import org.jetbrains.skia.Color
import org.jetbrains.skia.impl.use

class SkiaImageDecoderTest {
    private val png = (
        "iVBORw0KGgoAAAANSUhEUgAAAAIAAAADCAYAAAC56t6BAAAAEUlEQVR4nGOQ8O74D8IMGAwA" +
            "kk8LfWL57IIAAAAASUVORK5CYII="
        ).decodeBase64()!!.toByteArray()

    @Test
    fun decodedBitmapIsImmutableWithoutTransformations() = runTest {
        val result = decodeBitmap(Options(context), png)
        assertIs<BitmapImage>(result.image).bitmap.use { bitmap ->
            assertTrue(bitmap.isImmutable)
        }
    }

    @Test
    fun transformationCanModifyDecodedBitmap() = runTest {
        val imageLoader = ImageLoader.Builder(context)
            .mainCoroutineContext(Dispatchers.Unconfined)
            .build()
        try {
            val request = ImageRequest.Builder(context)
                .data(png)
                .transformations(object : Transformation() {
                    override val cacheKey = "eraseRed"

                    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
                        assertFalse(input.isImmutable)
                        return input.erase(Color.RED)
                    }
                })
                .build()

            val result = imageLoader.execute(request)
            assertIs<SuccessResult>(result)
            assertIs<BitmapImage>(result.image).bitmap.use { bitmap ->
                assertEquals(Color.RED, bitmap.getColor(0, 0))
            }
        } finally {
            imageLoader.shutdown()
        }
    }
}
