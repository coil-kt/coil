package coil3.compose.internal

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.currentComposer
import androidx.compose.runtime.tooling.CompositionData
import androidx.compose.ui.layout.ContentScale
import coil3.request.ImageRequest
import coil3.test.utils.context
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Checks how many Compose groups each code path creates at runtime. A refactor or Compose
 * compiler update could introduce extra groups and increase composition overhead without
 * changing the rendered image.
 */
class ComposeGroupTest {

    @Test
    fun requestOf() {
        val request = ImageRequest.Builder(context).data("image").build()
        assertMaxGroups(1) { requestOf(request) }
        assertMaxGroups(1) { requestOf("image") }
    }

    @Test
    fun requestOfWithSizeResolver() {
        val request = ImageRequest.Builder(context).data("image").build()
        val sizedRequest = request.newBuilder().size(100).build()
        assertMaxGroups(1) { requestOfWithSizeResolver(sizedRequest, ContentScale.Fit) }
        assertMaxGroups(2) { requestOfWithSizeResolver(request, ContentScale.Fit) }
        assertMaxGroups(2) { requestOfWithSizeResolver("image", ContentScale.Fit) }
    }

    @Test
    fun previewHandler() {
        assertMaxGroups(0) { coil3.compose.internal.previewHandler() }
    }

    private fun assertMaxGroups(max: Int, content: @Composable () -> Unit) {
        // Subtract the groups created by the composition and the content lambda itself.
        val actual = groupCount(content) - groupCount {}
        assertTrue(actual in 0..max, "Expected at most $max Compose groups, found $actual.")
    }

    private fun groupCount(content: @Composable () -> Unit): Int {
        val recomposer = Recomposer(EmptyCoroutineContext)
        val composition = Composition(UnitApplier(), recomposer)
        try {
            lateinit var data: CompositionData
            composition.setContent {
                data = currentComposer.compositionData
                content()
            }
            val size = data.compositionGroups.single().groupSize
            check(size > 0) { "Compose didn't report the root group size." }
            return size
        } finally {
            composition.dispose()
            recomposer.cancel()
        }
    }

    private class UnitApplier : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}
