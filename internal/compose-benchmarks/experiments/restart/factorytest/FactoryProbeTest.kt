package coil3.test.composeuimultiplatform

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.use
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.compose.setSingletonImageLoaderFactory
import coil3.test.utils.context
import kotlin.test.*

class FactoryProbeTest {
    @Test fun lazyFactoryStillCreatesOnce() {
        val loader = ImageLoader(context)
        val tick = mutableIntStateOf(0)
        var calls = 0
        var observed = -1
        SingletonImageLoader.reset()
        try {
            ImageComposeScene(48,48).use { scene ->
                scene.setContent {
                    observed = tick.intValue
                    setSingletonImageLoaderFactory { calls++; loader }
                }
                repeat(5) {
                    tick.intValue = it
                    Snapshot.sendApplyNotifications()
                    scene.render().close()
                    assertEquals(it, observed)
                    if (it < 2) assertEquals(0, calls) else {
                        assertSame(loader, SingletonImageLoader.get(context))
                        assertEquals(1, calls)
                    }
                }
            }
        } finally {
            SingletonImageLoader.reset()
            loader.shutdown()
        }
    }
}
