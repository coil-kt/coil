package coil3.svg

import coil3.decode.DecodeUtils
import coil3.util.ServiceLoaderComponentRegistry
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okio.Buffer

class SvgDecoderTest {

    /** Regression test: https://github.com/coil-kt/coil/issues/1154 */
    @Test
    fun isSvg_newLine() {
        val text = """
            <svg
            xmlns:dc="http://purl.org/dc/elements/1.1/"
            xmlns:cc="http://creativecommons.org/ns#"
            xmlns:rdf="http://www.w3.org/1999/02/22-rdf-syntax-ns#"
            xmlns:svg="http://www.w3.org/2000/svg"
            xmlns="http://www.w3.org/2000/svg"
            xmlns:inkscape="http://www.inkscape.org/namespaces/inkscape"/>
            """.trimIndent()
        val buffer = Buffer().apply { writeUtf8(text) }

        assertTrue(DecodeUtils.isSvg(buffer))
    }

    /** Regression test: https://github.com/coil-kt/coil/issues/3731 */
    @Test
    fun isSvg_leadingWhitespace() {
        val buffer = Buffer().apply {
            writeUtf8("  \t\r\n<svg xmlns=\"http://www.w3.org/2000/svg\"/>")
        }

        assertTrue(DecodeUtils.isSvg(buffer))
    }

    /** Regression test: https://github.com/coil-kt/coil/issues/3731 */
    @Test
    fun isSvg_utf8Bom() {
        val buffer = Buffer().apply {
            write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            writeUtf8("<svg xmlns=\"http://www.w3.org/2000/svg\"/>")
        }

        assertTrue(DecodeUtils.isSvg(buffer))
    }

    @Test
    fun isSvg_leadingWhitespaceAndBomNonSvg() {
        val whitespace = Buffer().apply { writeUtf8("  <html></html>") }
        val bom = Buffer().apply {
            write(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()))
            writeUtf8("<html></html>")
        }

        assertFalse(DecodeUtils.isSvg(whitespace))
        assertFalse(DecodeUtils.isSvg(bom))
    }

    @Test
    fun serviceLoaderFindsSvgDecoder() {
        val decoders = ServiceLoaderComponentRegistry.decoders
        assertTrue(decoders.any { it.factory() is SvgDecoder.Factory })
    }
}
