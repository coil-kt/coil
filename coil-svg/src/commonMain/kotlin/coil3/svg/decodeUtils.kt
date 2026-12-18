package coil3.svg

import coil3.decode.DecodeUtils
import okio.BufferedSource
import okio.ByteString.Companion.decodeHex
import okio.ByteString.Companion.encodeUtf8

private val SVG_TAG = "<svg".encodeUtf8()
private val LEFT_ANGLE_BRACKET = "<".encodeUtf8()
private val UTF_8_BOM = "efbbbf".decodeHex()
private val XML_WHITESPACE = listOf(" ", "\t", "\r", "\n").map { it.encodeUtf8() }

/**
 * Return 'true' if the [source] contains an SVG image. The [source] is not consumed.
 *
 * NOTE: There's no guaranteed method to determine if a byte stream is an SVG without attempting
 * to decode it. This method uses heuristics.
 */
fun DecodeUtils.isSvg(source: BufferedSource): Boolean {
    // Skip an optional UTF-8 BOM and any leading XML whitespace.
    var offset = 0L
    if (source.rangeEquals(0, UTF_8_BOM)) {
        offset = UTF_8_BOM.size.toLong()
    }
    while (offset < 1024 && XML_WHITESPACE.any { source.rangeEquals(offset, it) }) {
        offset++
    }
    return source.rangeEquals(offset, LEFT_ANGLE_BRACKET) &&
        source.indexOf(SVG_TAG, offset, offset + 1024) != -1L
}
