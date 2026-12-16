package coil3.request

import coil3.ImageLoader
import coil3.RealImageLoader
import coil3.size.Precision
import coil3.size.Size
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import coil3.util.SystemCallbacks
import coil3.util.createRequest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class RequestServiceTest : RobolectricTest() {

    private lateinit var service: RequestService

    @BeforeTest
    fun before() {
        val imageLoader = ImageLoader(context) as RealImageLoader
        service = RequestService(imageLoader, SystemCallbacks(imageLoader), null)
    }

    @Test
    fun allowInexactSizeInexactPrecision() {
        val request = createRequest(context) {
            precision(Precision.INEXACT)
        }
        val options = service.options(service.updateRequest(request), Size(100, 100))
        assertEquals(Precision.INEXACT, options.precision)
    }

    @Test
    fun allowInexactSizeCustomTarget() {
        val request = createRequest(context) {
            target { /* Empty. */ }
            size(100, 100)
        }
        val options = service.options(service.updateRequest(request), Size(100, 100))
        assertEquals(Precision.EXACT, options.precision)
    }

    @Test
    fun allowInexactSizeExplicitSizeResolver() {
        val request = createRequest(context) {
            size(100, 100)
        }
        val options = service.options(service.updateRequest(request), Size(100, 100))
        assertEquals(Precision.EXACT, options.precision)
    }

    @Test
    fun optionsRespectImageLoaderDefaultsAndRequestOverrides() {
        val imageLoader = ImageLoader.Builder(context)
            .maxBitmapSize(Size(100, 100))
            .allowConversionToBitmap(false)
            .build() as RealImageLoader
        try {
            val service = RequestService(imageLoader, SystemCallbacks(imageLoader), null)
            val request = ImageRequest.Builder(context).build()
            val options = service.options(service.updateRequest(request), Size.ORIGINAL)
            assertEquals(Size(100, 100), options.maxBitmapSize)
            assertFalse(options.allowConversionToBitmap)

            val overrideRequest = request.newBuilder().maxBitmapSize(Size(50, 50)).build()
            val overridden = service.options(service.updateRequest(overrideRequest), Size.ORIGINAL)
            assertEquals(Size(50, 50), overridden.maxBitmapSize)
            assertFalse(overridden.allowConversionToBitmap)
        } finally {
            imageLoader.shutdown()
        }
    }
}
