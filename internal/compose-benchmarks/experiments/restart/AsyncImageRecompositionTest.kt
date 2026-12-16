package coil3.test.composeuimultiplatform

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.use
import coil3.ColorImage
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.test.utils.context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AsyncImageRecompositionTest {

    @Test
    fun unchangedPlaceholderAndCallbackDoNotRedraw() {
        val imageLoader = ImageLoader(context)
        val requests = List(2) { index ->
            val key = "image$index"
            imageLoader.memoryCache!![MemoryCache.Key(key)] = MemoryCache.Value(ColorImage())
            ImageRequest.Builder(context).data(key).memoryCacheKey(key).build()
        }
        val placeholder = ColorPainter(Color.Gray)
        var draws = 0
        val modifier = Modifier.graphicsLayer().drawWithContent {
            draws++
            drawContent()
        }
        val successes = mutableListOf<Int>()
        val imageIndex = mutableIntStateOf(0)
        val unrelatedState = mutableIntStateOf(0)
        var observedValue = -1

        try {
            ImageComposeScene(48, 48).use { scene ->
                scene.setContent {
                    observedValue = unrelatedState.intValue
                    val index = imageIndex.intValue
                    AsyncImage(
                        model = requests[index],
                        contentDescription = null,
                        imageLoader = imageLoader,
                        modifier = modifier,
                        placeholder = placeholder,
                        onSuccess = { successes += index },
                    )
                }
                scene.render().close()
                assertTrue(draws > 0)
                assertEquals(listOf(0), successes)

                val initialDraws = draws
                unrelatedState.intValue = 1
                Snapshot.sendApplyNotifications()
                scene.render().close()
                assertEquals(1, observedValue)
                assertEquals(initialDraws, draws)

                imageIndex.intValue = 1
                Snapshot.sendApplyNotifications()
                scene.render().close()
                assertTrue(draws > initialDraws)
                assertEquals(listOf(0, 1), successes)
            }
        } finally {
            imageLoader.shutdown()
        }
    }
}
