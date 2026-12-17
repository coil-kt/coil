package coil3.svg

import coil3.ImageLoader
import coil3.request.Options
import coil3.size.Size
import coil3.test.utils.AbstractSvgDecoderTest
import coil3.test.utils.context
import coil3.toBitmap
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.test.runTest
import okio.Buffer

class SvgDecoderTestJvm : AbstractSvgDecoderTest(SvgDecoder.Factory()) {

    @Test
    fun noViewBoxScaledByDensity() = runTest {
        val svgXml =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"10\" height=\"10\">" +
                "<rect width=\"10\" height=\"10\" fill=\"#ff0000\"/></svg>"
        val source = Buffer().writeUtf8(svgXml).asSourceResult(mimeType = "image/svg+xml")
        val result = assertNotNull(
            SvgDecoder.Factory(density = { 2f }).create(
                result = source,
                options = Options(context, size = Size.ORIGINAL),
                imageLoader = ImageLoader(context),
            )?.decode(),
        )

        val bitmap = result.image.toBitmap()
        assertEquals(20, bitmap.width)
        assertEquals(20, bitmap.height)
        assertEquals(0xffff0000.toInt(), bitmap.getColor(2, 2))
        assertEquals(0xffff0000.toInt(), bitmap.getColor(15, 15))
    }
}
