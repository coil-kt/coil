package coil3.compose

import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.InternalResourceApi
import org.jetbrains.compose.resources.ResourceItem

class DrawableResourceRequestTest {
    private val context = PlatformContext.INSTANCE
    private val imageLoader = SingletonImageLoader.get(context)

    @Test
    fun failedRequestUsesDrawableErrorImage() = runTest {
        val request = ImageRequest.Builder(context)
            .data(Any())
            .error(testDrawable())
            .build()

        val image = assertNotNull(assertIs<ErrorResult>(imageLoader.execute(request)).image)
        assertEquals(2, image.width)
        assertEquals(3, image.height)
    }

    @Test
    fun nullDataUsesDrawableFallbackImage() = runTest {
        val request = ImageRequest.Builder(context)
            .data(null)
            .fallback(testDrawable())
            .build()

        assertNull(request.error())
        val image = assertNotNull(assertIs<ErrorResult>(imageLoader.execute(request)).image)
        assertEquals(2, image.width)
        assertEquals(3, image.height)
    }

    @OptIn(InternalResourceApi::class)
    private fun testDrawable() = DrawableResource(
        "drawable:request_test_image",
        setOf(ResourceItem(emptySet(), "request_test_image.png", -1, -1)),
    )
}
