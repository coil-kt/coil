package coil3.compose.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import coil3.compose.AsyncImagePreviewHandler

@Composable
fun measurePreviewHandler(expected: AsyncImagePreviewHandler?, count: Int): Long {
    val start = System.nanoTime()
    repeat(count) { check(previewHandler() === expected) }
    return System.nanoTime() - start
}

@Composable
fun verifyPreviewHandler(expected: AsyncImagePreviewHandler?, marker: Any) {
    check(previewHandler() === expected)
    check(remember { marker } === marker)
}
