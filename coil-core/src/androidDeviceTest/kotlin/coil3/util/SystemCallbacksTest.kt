package coil3.util

import android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
import android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
import android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import coil3.ImageLoader
import coil3.RealImageLoader
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.test.utils.FakeImage
import coil3.test.utils.ViewTestActivity
import coil3.test.utils.context
import coil3.test.utils.launchActivity
import java.lang.ref.ReferenceQueue
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import org.junit.Test

@Suppress("DEPRECATION")
class SystemCallbacksTest {

    private val cache = MemoryCache.Builder().maxSizeBytes(1024).build()
    private val builder = ImageLoader.Builder(context)
        .memoryCache(cache)
        .memoryCacheMaxSizePercentWhileInBackground(0.5)

    @Test
    fun registeredCallbacksDoNotRetainTheImageLoader() {
        cache.maxSize = 800
        val queue = ReferenceQueue<RealImageLoader>()

        // Keep the strong reference to the loader out of the frame that waits for collection.
        fun register(): Pair<AndroidSystemCallbacks, WeakReference<RealImageLoader>> {
            val loader = builder.build() as RealImageLoader
            val callbacks = AndroidSystemCallbacks(loader) { FixedProcessLifecycle }
            callbacks.registerMemoryPressureCallbacks()
            callbacks.hide()
            return callbacks to WeakReference(loader, queue)
        }

        val (callbacks, reference) = register()
        try {
            assertEquals(1, callbacks.registrations)
            assertEquals(512L, cache.maxSize)

            // Observe collection independently of the weak reference owned by the callbacks.
            for (attempt in 1..20) {
                Runtime.getRuntime().gc()
                if (queue.remove(100) === reference) break
            }
            assertNull(reference.get(), "AndroidSystemCallbacks retained its ImageLoader")

            callbacks.onTrimMemory(TRIM_MEMORY_BACKGROUND)
            assertNull(callbacks.application)
            assertEquals(0, callbacks.registrations)
            assertEquals(800L, cache.maxSize)
        } finally {
            callbacks.shutdown()
        }
    }

    @Test
    fun trimMemoryReducesOrClearsTheCacheBasedOnPressure() = withCallbacks { callbacks ->
        repeat(2) {
            cache[MemoryCache.Key(it.toString())] = MemoryCache.Value(FakeImage(size = 512))
        }
        assertEquals(1024L, cache.size)

        callbacks.onTrimMemory(TRIM_MEMORY_RUNNING_LOW)
        assertEquals(512L, cache.size)
        assertEquals(1024L, cache.maxSize)

        callbacks.onTrimMemory(TRIM_MEMORY_BACKGROUND)
        assertEquals(0L, cache.size)
        assertEquals(0, callbacks.registrations)
    }

    @Test
    fun repeatedUiHiddenLimitsTheCacheOnceAndRestoresTheAppLimit() = withCallbacks { callbacks ->
        cache.maxSize = 800
        callbacks.hide()
        callbacks.hide()
        assertEquals(1, callbacks.registrations)
        assertEquals(512L, cache.maxSize)

        launchActivity { _: ViewTestActivity ->
            assertEquals(0, callbacks.registrations)
            assertEquals(800L, cache.maxSize)
        }
    }

    @Test
    fun hidingAndShuttingDownNeverGrowASmallerCache() {
        cache.maxSize = 256
        withCallbacks { callbacks ->
            callbacks.hide()
            assertEquals(256L, cache.maxSize)
            assertEquals(0, callbacks.registrations)
        }
        assertEquals(256L, cache.maxSize)
        withCallbacks { /* Shut down without hiding. */ }
        assertEquals(256L, cache.maxSize)
    }

    @Test
    fun foregroundDoesNotOverwriteAnAppResizeWhileHidden() = withCallbacks { callbacks ->
        callbacks.hide()
        assertEquals(512L, cache.maxSize)
        cache.maxSize = 128
        launchActivity { _: ViewTestActivity ->
            assertEquals(128L, cache.maxSize)
        }
    }

    @Test
    fun shutdownPreservesAnAppResizeOnACustomCache() {
        builder.memoryCache(object : MemoryCache by cache {})
        withCallbacks { callbacks ->
            callbacks.hide()
            assertEquals(512L, cache.maxSize)
            cache.maxSize = 800
        }
        assertEquals(800L, cache.maxSize)
    }

    @Test
    fun pendingRegistrationIsIgnoredAfterShutdown() {
        val logger = object : Logger {
            override var minLevel = Logger.Level.Verbose
            var onLog: (() -> Unit)? = null

            override fun log(
                tag: String,
                level: Logger.Level,
                message: String?,
                throwable: Throwable?,
            ) {
                onLog?.invoke()
            }
        }
        builder.logger(logger)
        withCallbacks { callbacks ->
            // Shut down once, after onTrimMemory obtains the loader but before registration.
            logger.onLog = {
                logger.onLog = null
                callbacks.shutdown()
            }
            callbacks.hide()
            assertNull(callbacks.application)
            assertEquals(0, callbacks.registrations)
            assertEquals(1024L, cache.maxSize)
        }
    }

    @Test
    fun optingOutSkipsActivityCallbacks() {
        builder.memoryCacheMaxSizePercentWhileInBackground(1.0)
        withCallbacks { callbacks ->
            callbacks.hide()
            assertEquals(1024L, cache.maxSize)
            assertEquals(0, callbacks.registrations)
        }
    }

    @Test
    fun weakOnlyCacheSkipsActivityCallbacks() {
        builder.memoryCache(MemoryCache.Builder().strongReferencesEnabled(false).build())
        withCallbacks { callbacks ->
            callbacks.hide()
            assertEquals(0, callbacks.registrations)
        }
    }

    @Test
    fun trimmingIgnoresADisabledCache() {
        builder.memoryCache(null)
        withCallbacks { it.assertTrimIgnored() }
    }

    @Test
    fun trimmingDoesNotInitializeAnUnusedCache() {
        var initialized = false
        builder.memoryCache {
            initialized = true
            cache
        }
        withCallbacks { callbacks ->
            callbacks.assertTrimIgnored()
            assertFalse(initialized)
        }
    }

    private fun AndroidSystemCallbacks.assertTrimIgnored() {
        onTrimMemory(TRIM_MEMORY_RUNNING_LOW)
        hide()
        onTrimMemory(TRIM_MEMORY_BACKGROUND)
        assertEquals(0, registrations)
    }

    private val AndroidSystemCallbacks.registrations: Int
        get() = (context.applicationContext as TestApplication)
            .activityLifecycleCallbacks.count { it === this }

    private fun AndroidSystemCallbacks.hide() {
        onTrimMemory(TRIM_MEMORY_UI_HIDDEN)
    }

    private fun withCallbacks(block: (AndroidSystemCallbacks) -> Unit) {
        val loader = builder.build() as RealImageLoader
        // Use a fixed process lifecycle so activities from other tests don't affect this test.
        val callbacks = AndroidSystemCallbacks(loader) { FixedProcessLifecycle }
        callbacks.registerMemoryPressureCallbacks()
        try {
            block(callbacks)
        } finally {
            callbacks.shutdown()
            loader.shutdown()
        }
    }

    private object FixedProcessLifecycle : Lifecycle() {
        override val currentState get() = State.RESUMED
        override fun addObserver(observer: LifecycleObserver) {}
        override fun removeObserver(observer: LifecycleObserver) {}
    }
}
