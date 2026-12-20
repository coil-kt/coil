package coil3.util

import android.app.Activity
import android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
import android.os.Looper
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.ImageLoader
import coil3.RealImageLoader
import coil3.lifecycle.FakeLifecycleRegistry
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail
import org.junit.Before
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf

class AndroidSystemCallbacksTest : RobolectricTest() {

    private lateinit var memoryCache: MemoryCache
    private lateinit var processLifecycle: FakeLifecycleRegistry
    private lateinit var imageLoader: RealImageLoader

    @Before
    fun before() {
        memoryCache = MemoryCache.Builder()
            .maxSizeBytes(MAX_SIZE)
            .build()
        processLifecycle = FakeLifecycleRegistry()
        processLifecycle.currentState = Lifecycle.State.RESUMED
    }

    @Test
    fun `process lifecycle stop restricts the max size`() {
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 0.5)
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals(1, processLifecycle.observerCount)
        assertEquals(MAX_SIZE, memoryCache.maxSize)

        // Simulate the UI being hidden while the process is kept at a perceptible priority
        // (e.g. by a foreground service), in which case TRIM_MEMORY_UI_HIDDEN isn't dispatched.
        processLifecycle.currentState = Lifecycle.State.CREATED

        assertEquals(MAX_SIZE / 2, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `process lifecycle start restores the max size`() {
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 0.0)
        systemCallbacks.registerMemoryPressureCallbacks()

        processLifecycle.currentState = Lifecycle.State.CREATED

        assertEquals(0, memoryCache.maxSize)

        processLifecycle.currentState = Lifecycle.State.STARTED

        assertEquals(MAX_SIZE, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `ui hidden and process lifecycle stop restrict the max size once`() {
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 0.5)
        systemCallbacks.registerMemoryPressureCallbacks()

        @Suppress("DEPRECATION")
        systemCallbacks.onTrimMemory(TRIM_MEMORY_UI_HIDDEN)
        processLifecycle.currentState = Lifecycle.State.CREATED

        assertEquals(MAX_SIZE / 2, memoryCache.maxSize)

        val activity = Robolectric.buildActivity(Activity::class.java).get()
        systemCallbacks.onActivityStarted(activity)

        assertEquals(MAX_SIZE, memoryCache.maxSize)

        // The process lifecycle start event after the activity start is a no-op.
        processLifecycle.currentState = Lifecycle.State.STARTED

        assertEquals(MAX_SIZE, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `observer added while in the background restricts the max size`() {
        processLifecycle.currentState = Lifecycle.State.CREATED
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 0.5)
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals(1, processLifecycle.observerCount)
        assertEquals(MAX_SIZE / 2, memoryCache.maxSize)

        processLifecycle.currentState = Lifecycle.State.STARTED

        assertEquals(MAX_SIZE, memoryCache.maxSize)
        systemCallbacks.shutdown()
    }

    @Test
    fun `observer added while in the background does not initialize an unused cache`() {
        processLifecycle.currentState = Lifecycle.State.CREATED
        var initialized = false
        imageLoader = ImageLoader.Builder(context)
            .memoryCache {
                initialized = true
                memoryCache
            }
            .memoryCacheMaxSizePercentWhileInBackground(0.5)
            .build() as RealImageLoader
        val systemCallbacks = AndroidSystemCallbacks(imageLoader) { processLifecycle }
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals(1, processLifecycle.observerCount)
        assertFalse(initialized)
        systemCallbacks.shutdown()
    }

    @Test
    fun `process lifecycle is not observed by default`() {
        val lifecycle = object : Lifecycle() {
            override val currentState get() = State.RESUMED
            override fun addObserver(observer: LifecycleObserver) = fail("Should not observe.")
            override fun removeObserver(observer: LifecycleObserver) = fail("Should not observe.")
        }
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 1.0, lifecycle = lifecycle)
        systemCallbacks.registerMemoryPressureCallbacks()
        @Suppress("DEPRECATION")
        systemCallbacks.onTrimMemory(TRIM_MEMORY_UI_HIDDEN)

        assertEquals(MAX_SIZE, memoryCache.maxSize)

        systemCallbacks.shutdown()
    }

    @Test
    fun `process lifecycle stop does not initialize an unused cache`() {
        var initialized = false
        imageLoader = ImageLoader.Builder(context)
            .memoryCache {
                initialized = true
                memoryCache
            }
            .memoryCacheMaxSizePercentWhileInBackground(0.5)
            .build() as RealImageLoader
        val systemCallbacks = AndroidSystemCallbacks(imageLoader) { processLifecycle }
        systemCallbacks.registerMemoryPressureCallbacks()

        processLifecycle.currentState = Lifecycle.State.CREATED

        assertFalse(initialized)
        systemCallbacks.shutdown()
    }

    @Test
    fun `shutdown removes the process lifecycle observer`() {
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 0.5)
        systemCallbacks.registerMemoryPressureCallbacks()

        assertEquals(1, processLifecycle.observerCount)

        systemCallbacks.shutdown()

        assertEquals(0, processLifecycle.observerCount)
    }

    @Test
    fun `background thread registration posts observer addition to main thread`() {
        var addedOnMainThread = false
        val threadCheckingLifecycle = object : Lifecycle() {
            override val currentState get() = processLifecycle.currentState

            override fun addObserver(observer: LifecycleObserver) {
                addedOnMainThread = Looper.myLooper() == Looper.getMainLooper()
                processLifecycle.addObserver(observer)
            }

            override fun removeObserver(observer: LifecycleObserver) {
                assertTrue(Looper.myLooper() == Looper.getMainLooper())
                processLifecycle.removeObserver(observer)
            }
        }
        val systemCallbacks = newSystemCallbacks(
            backgroundPercent = 0.5,
            lifecycle = threadCheckingLifecycle,
        )

        runOnBackgroundThread { systemCallbacks.registerMemoryPressureCallbacks() }
        assertEquals(0, processLifecycle.observerCount)

        shadowOf(Looper.getMainLooper()).idle()
        assertTrue(addedOnMainThread)
        assertEquals(1, processLifecycle.observerCount)

        processLifecycle.currentState = Lifecycle.State.CREATED
        assertEquals(MAX_SIZE / 2, memoryCache.maxSize)

        runOnBackgroundThread { systemCallbacks.shutdown() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(0, processLifecycle.observerCount)
    }

    @Test
    fun `shutdown before posted main thread registration skips observing`() {
        val systemCallbacks = newSystemCallbacks(backgroundPercent = 0.5)

        runOnBackgroundThread { systemCallbacks.registerMemoryPressureCallbacks() }
        systemCallbacks.shutdown()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(0, processLifecycle.observerCount)
    }

    @Test
    fun `background thread registration works with real ProcessLifecycleOwner`() {
        imageLoader = ImageLoader.Builder(context)
            .memoryCache(memoryCache)
            .memoryCacheMaxSizePercentWhileInBackground(0.5)
            .build() as RealImageLoader
        imageLoader.memoryCache
        val systemCallbacks = AndroidSystemCallbacks(imageLoader)

        runOnBackgroundThread { systemCallbacks.registerMemoryPressureCallbacks() }
        shadowOf(Looper.getMainLooper()).idle()

        // ProcessLifecycleOwner.get().lifecycle is a LifecycleRegistry that enforces main-thread access.
        assertEquals(ProcessLifecycleOwner.get().lifecycle, systemCallbacks.observedLifecycle)

        runOnBackgroundThread { systemCallbacks.shutdown() }
        shadowOf(Looper.getMainLooper()).idle()
        assertNull(systemCallbacks.observedLifecycle)
        assertNull(systemCallbacks.application)
    }

    private fun runOnBackgroundThread(block: () -> Unit) {
        val failure = AtomicReference<Throwable?>()
        val thread = Thread {
            try {
                block()
            } catch (t: Throwable) {
                failure.set(t)
            }
        }
        thread.start()
        thread.join()
        failure.get()?.let { throw it }
    }

    private fun newSystemCallbacks(
        backgroundPercent: Double,
        lifecycle: Lifecycle = processLifecycle,
    ): AndroidSystemCallbacks {
        imageLoader = ImageLoader.Builder(context)
            .memoryCache(memoryCache)
            .memoryCacheMaxSizePercentWhileInBackground(backgroundPercent)
            .build() as RealImageLoader
        // Initialize the lazy memory cache so trimming applies in tests.
        imageLoader.memoryCache
        return AndroidSystemCallbacks(imageLoader) { lifecycle }
    }

    private companion object {
        private const val MAX_SIZE = 1_048_576L
    }
}
