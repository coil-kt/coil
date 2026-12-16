package coil3.util

import android.app.Activity
import android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
import androidx.lifecycle.Lifecycle
import coil3.ImageLoader
import coil3.RealImageLoader
import coil3.lifecycle.FakeLifecycleRegistry
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.memoryCacheMaxSizeScreens
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.RuntimeEnvironment

class MemoryCacheMaxSizeScreensTest : RobolectricTest() {

    private lateinit var processLifecycle: FakeLifecycleRegistry
    private lateinit var imageLoader: RealImageLoader

    @Before
    fun before() {
        processLifecycle = FakeLifecycleRegistry()
        processLifecycle.currentState = Lifecycle.State.RESUMED
    }

    @Test
    fun `max size is limited to screens of the display size`() {
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(memoryCache, screens = 2.0)
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals(LARGE_MAX_SIZE, memoryCache.initialMaxSize)
        assertEquals(screensToBytes(2.0), memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `max size does not exceed the initial max size`() {
        val memoryCache = newMemoryCache(SMALL_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(memoryCache, screens = 2.0)
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals(SMALL_MAX_SIZE, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `max size is recomputed when the configuration changes`() {
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(memoryCache, screens = 2.0)
        systemCallbacks.registerMemoryPressureCallbacks()
        val initialBytes = screensToBytes(2.0)

        // Simulate a larger display (e.g. a foldable device being unfolded).
        RuntimeEnvironment.setQualifiers("w800dp-h1280dp")
        systemCallbacks.onConfigurationChanged(context.resources.configuration)

        assertNotEquals(initialBytes, screensToBytes(2.0))
        assertEquals(screensToBytes(2.0), memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `background percent is applied to the screens limit`() {
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(
            memoryCache = memoryCache,
            screens = 2.0,
            backgroundPercent = 0.5,
        )
        systemCallbacks.registerMemoryPressureCallbacks()

        @Suppress("DEPRECATION")
        systemCallbacks.onTrimMemory(TRIM_MEMORY_UI_HIDDEN)

        assertEquals((0.5 * screensToBytes(2.0)).toLong(), memoryCache.maxSize)

        // Configuration changes don't restore the max size while the app is in the background.
        systemCallbacks.onConfigurationChanged(context.resources.configuration)

        assertEquals((0.5 * screensToBytes(2.0)).toLong(), memoryCache.maxSize)

        val activity = Robolectric.buildActivity(Activity::class.java).get()
        systemCallbacks.onActivityStarted(activity)

        assertEquals(screensToBytes(2.0), memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `process lifecycle stop applies background percent to the screens limit and start restores it`() {
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(
            memoryCache = memoryCache,
            screens = 2.0,
            backgroundPercent = 0.5,
        )
        systemCallbacks.registerMemoryPressureCallbacks()
        val initialBytes = screensToBytes(2.0)
        assertEquals(initialBytes, memoryCache.maxSize)

        processLifecycle.currentState = Lifecycle.State.CREATED
        assertEquals((0.5 * initialBytes).toLong(), memoryCache.maxSize)

        // Configuration changes while stopped do not restore the max size,
        // and returning to the foreground restores using the updated display size.
        RuntimeEnvironment.setQualifiers("w800dp-h1280dp")
        systemCallbacks.onConfigurationChanged(context.resources.configuration)
        assertEquals((0.5 * initialBytes).toLong(), memoryCache.maxSize)

        processLifecycle.currentState = Lifecycle.State.STARTED
        assertNotEquals(initialBytes, screensToBytes(2.0))
        assertEquals(screensToBytes(2.0), memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `observer added while in the background restricts the screens limit`() {
        processLifecycle.currentState = Lifecycle.State.CREATED
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(
            memoryCache = memoryCache,
            screens = 2.0,
            backgroundPercent = 0.5,
        )
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals((0.5 * screensToBytes(2.0)).toLong(), memoryCache.maxSize)

        processLifecycle.currentState = Lifecycle.State.STARTED
        assertEquals(screensToBytes(2.0), memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `foreground does not overwrite an app resize while hidden`() {
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(
            memoryCache = memoryCache,
            screens = 2.0,
            backgroundPercent = 0.5,
        )
        systemCallbacks.registerMemoryPressureCallbacks()

        @Suppress("DEPRECATION")
        systemCallbacks.onTrimMemory(TRIM_MEMORY_UI_HIDDEN)
        assertEquals((0.5 * screensToBytes(2.0)).toLong(), memoryCache.maxSize)

        memoryCache.maxSize = 123_456L

        val activity = Robolectric.buildActivity(Activity::class.java).get()
        systemCallbacks.onActivityStarted(activity)

        assertEquals(123_456L, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `max size is not changed by default`() {
        val memoryCache = newMemoryCache(LARGE_MAX_SIZE)
        val systemCallbacks = newSystemCallbacks(memoryCache, screens = null)
        systemCallbacks.registerMemoryPressureCallbacks()
        systemCallbacks.onConfigurationChanged(context.resources.configuration)

        assertEquals(LARGE_MAX_SIZE, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `callbacks do not initialize an unused cache`() {
        var initialized = false
        imageLoader = ImageLoader.Builder(context)
            .memoryCache {
                initialized = true
                newMemoryCache(LARGE_MAX_SIZE)
            }
            .memoryCacheMaxSizeScreens(2.0)
            .build() as RealImageLoader
        val systemCallbacks = AndroidSystemCallbacks(imageLoader)
        systemCallbacks.registerMemoryPressureCallbacks()
        systemCallbacks.onConfigurationChanged(context.resources.configuration)

        assertFalse(initialized)
        systemCallbacks.shutdown()
    }

    @Test
    fun `invalid screen counts are rejected`() {
        val builder = ImageLoader.Builder(context)
        assertFailsWith<IllegalArgumentException> { builder.memoryCacheMaxSizeScreens(0.0) }
        assertFailsWith<IllegalArgumentException> { builder.memoryCacheMaxSizeScreens(-1.0) }
        assertFailsWith<IllegalArgumentException> { builder.memoryCacheMaxSizeScreens(Double.NaN) }
        assertFailsWith<IllegalArgumentException> { builder.memoryCacheMaxSizeScreens(Double.NEGATIVE_INFINITY) }
        assertFailsWith<IllegalArgumentException> { builder.memoryCacheMaxSizeScreens(Double.POSITIVE_INFINITY) }
    }

    private fun screensToBytes(screens: Double): Long {
        val displayMetrics = context.resources.displayMetrics
        val screenBytes = 4L * displayMetrics.widthPixels * displayMetrics.heightPixels
        return (screens * screenBytes).toLong()
    }

    private fun newMemoryCache(maxSize: Long): MemoryCache {
        return MemoryCache.Builder()
            .maxSizeBytes(maxSize)
            .build()
    }

    private fun newSystemCallbacks(
        memoryCache: MemoryCache,
        screens: Double?,
        backgroundPercent: Double = 1.0,
    ): AndroidSystemCallbacks {
        imageLoader = ImageLoader.Builder(context)
            .memoryCache(memoryCache)
            .memoryCacheMaxSizePercentWhileInBackground(backgroundPercent)
            .apply { if (screens != null) memoryCacheMaxSizeScreens(screens) }
            .build() as RealImageLoader
        // Initialize the lazy memory cache so callbacks apply in tests.
        imageLoader.memoryCache
        return AndroidSystemCallbacks(imageLoader) { processLifecycle }
    }

    private companion object {
        private const val LARGE_MAX_SIZE = 100L * 1024 * 1024
        private const val SMALL_MAX_SIZE = 100_000L
    }
}
