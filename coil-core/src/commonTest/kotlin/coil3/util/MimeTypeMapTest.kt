package coil3.util

import coil3.annotation.InternalCoilApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(InternalCoilApi::class)
class MimeTypeMapTest {

    @Test
    fun getMimeTypeFromUrl() {
        assertEquals("image/png", MimeTypeMap.getMimeTypeFromUrl("https://example.com/image.png"))
        assertEquals(
            "image/png",
            MimeTypeMap.getMimeTypeFromUrl("https://example.com/image.png?redirect=/x.jpg?a=1"),
        )
        assertEquals(
            "image/png",
            MimeTypeMap.getMimeTypeFromUrl("https://example.com/image.png#frag#x.jpg"),
        )
        assertNull(MimeTypeMap.getMimeTypeFromUrl("https://example.com/image?file=x.png"))
    }
}
