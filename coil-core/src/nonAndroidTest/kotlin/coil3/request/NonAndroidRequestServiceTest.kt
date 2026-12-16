package coil3.request

import coil3.ImageLoader
import coil3.size.Size
import coil3.test.utils.context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class NonAndroidRequestServiceTest {

    @Test
    fun optionsRespectImageLoaderDefaultsAndRequestOverrides() {
        val imageLoader = ImageLoader.Builder(context)
            .maxBitmapSize(Size(100, 100))
            .allowConversionToBitmap(false)
            .build()
        try {
            val service = NonAndroidRequestService(imageLoader)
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
