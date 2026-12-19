package coil3.svg

import coil3.decode.DecodeUtils
import okio.BufferedSource
import okio.ByteString.Companion.encodeUtf8

private const val SVG_SEARCH_LIMIT_BYTES = 1024L
private val SVG_TAG = "<svg".encodeUtf8()
private val UTF_8_BYTE_ORDER_MARK = "\uFEFF".encodeUtf8()

/**
 * Return 'true' if the [source] contains an SVG image. The [source] is not consumed.
 *
 * NOTE: There's no guaranteed method to determine if a byte stream is an SVG without attempting
 * to decode it. This method uses heuristics.
 */
fun DecodeUtils.isSvg(source: BufferedSource): Boolean {
    // In a UTF-8 SVG, only an optional leading BOM and XML whitespace can precede the first '<'.
    // https://www.w3.org/TR/xml/#charencoding
    var offset = if (source.rangeEquals(0, UTF_8_BYTE_ORDER_MARK)) {
        UTF_8_BYTE_ORDER_MARK.size.toLong()
    } else {
        0L
    }

    while (offset < SVG_SEARCH_LIMIT_BYTES && source.request(offset + 1)) {
        when (source.buffer[offset].toInt().toChar()) {
            '<' -> return source.indexOf(SVG_TAG, offset, SVG_SEARCH_LIMIT_BYTES) != -1L
            ' ', '\t', '\r', '\n' -> offset++
            else -> return false
        }
    }
    return false
}
