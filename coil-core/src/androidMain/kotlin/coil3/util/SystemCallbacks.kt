package coil3.util

import android.app.Activity
import android.app.Application
import android.app.Application.ActivityLifecycleCallbacks
import android.content.ComponentCallbacks2
import android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
import android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
import android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
import android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
import android.content.Context
import android.content.res.Configuration
import coil3.RealImageLoader
import coil3.annotation.VisibleForTesting
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.memoryCacheMaxSizeScreens

internal actual fun SystemCallbacks(
    imageLoader: RealImageLoader,
): SystemCallbacks = AndroidSystemCallbacks(imageLoader)

/**
 * Proxies [ActivityLifecycleCallbacks] and [ComponentCallbacks2] calls to a weakly referenced
 * [imageLoader].
 *
 * This prevents the system from having a strong reference to the [imageLoader], which allows
 * it to be freed automatically by the garbage collector. If the [imageLoader] is freed, it
 * unregisters its callbacks.
 *
 * This class uses the callbacks to trim the memory cache and/or restrict its maximum size.
 */
@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
internal class AndroidSystemCallbacks(
    imageLoader: RealImageLoader,
) : SystemCallbacks, ComponentCallbacks2, DefaultActivityLifecycleCallbacks {
    @VisibleForTesting val imageLoader = WeakReference(imageLoader)
    @VisibleForTesting var application: Application? = null
        private set

    // A shared memory cache can outlive its image loader. Keep a weak reference so we can restore its size.
    private var memoryCache: WeakReference<MemoryCache>? = null
    private var previousMaxSize = 0L
    private var appliedMaxSize = 0L
    private val memoryCacheMaxSizeScreens = imageLoader.options.memoryCacheMaxSizeScreens

    @Synchronized
    override fun registerMemoryPressureCallbacks() {
        if (application != null) return
        val imageLoader = imageLoader.get() ?: return
        val options = imageLoader.options
        val application = options.application
        if (application !is Application) {
            options.logger?.log(TAG, Logger.Level.Verbose) {
                "Automatic memory cache size management is disabled in preview contexts."
            }
            return
        }
        this.application = application
        application.registerComponentCallbacks(this)
        updateForegroundMaxSize(imageLoader)
    }

    @Synchronized
    override fun shutdown() {
        unregisterActivityCallbacks()
        application?.unregisterComponentCallbacks(this)
        application = null
        imageLoader.clear()
    }

    override fun onTrimMemory(level: Int) {
        val imageLoader = imageLoader.get() ?: return shutdown()
        imageLoader.options.logger?.log(TAG, Logger.Level.Verbose) {
            "trimMemory, level=$level"
        }

        // Skip trimming the memory cache if it hasn't been initialized yet.
        if (imageLoader.options.memoryCacheLazy.isInitialized()) {
            when {
                level >= TRIM_MEMORY_BACKGROUND -> imageLoader.memoryCache?.clear()
                level >= TRIM_MEMORY_UI_HIDDEN -> registerActivityCallbacks(imageLoader)
                level >= TRIM_MEMORY_RUNNING_LOW -> imageLoader.memoryCache?.apply { trimToSize(size / 2) }
            }
        }
    }

    /**
     * Return the memory cache's max size while the app is in the foreground.
     *
     * @see memoryCacheMaxSizeScreens
     */
    private fun MemoryCache.foregroundMaxSize(context: Context): Long {
        if (memoryCacheMaxSizeScreens == Double.POSITIVE_INFINITY) {
            return initialMaxSize
        }

        val displayMetrics = context.resources.displayMetrics
        val screenBytes = BYTES_PER_PIXEL * displayMetrics.widthPixels * displayMetrics.heightPixels
        if (screenBytes <= 0) {
            return initialMaxSize
        }
        return minOf((memoryCacheMaxSizeScreens * screenBytes).toLong(), initialMaxSize)
    }

    /** Set the memory cache's max size to its foreground max size unless it's restricted. */
    @Synchronized
    private fun updateForegroundMaxSize(imageLoader: RealImageLoader) {
        if (memoryCacheMaxSizeScreens == Double.POSITIVE_INFINITY ||
            this.memoryCache != null ||
            !imageLoader.options.memoryCacheLazy.isInitialized()
        ) {
            return
        }

        val application = application ?: return
        val memoryCache = imageLoader.memoryCache ?: return
        memoryCache.maxSize = memoryCache.foregroundMaxSize(application)

        imageLoader.options.logger?.log(TAG, Logger.Level.Verbose) {
            "Setting $memoryCache's max size to ${memoryCache.maxSize} bytes."
        }
    }

    @Synchronized
    private fun registerActivityCallbacks(imageLoader: RealImageLoader) {
        if (this.memoryCache != null) return

        val application = application ?: return
        val percent = imageLoader.options.memoryCacheMaxSizePercentWhileInBackground
        if (percent == 1.0) return

        val memoryCache = imageLoader.memoryCache ?: return
        val foregroundSize = memoryCache.foregroundMaxSize(application)
        if (foregroundSize == 0L) return

        val newMaxSize = (percent * foregroundSize).toLong()
        val currentMaxSize = memoryCache.maxSize
        if (currentMaxSize <= newMaxSize) return

        previousMaxSize = currentMaxSize
        appliedMaxSize = newMaxSize
        memoryCache.maxSize = newMaxSize
        this.memoryCache = WeakReference(memoryCache)
        application.registerActivityLifecycleCallbacks(this)

        imageLoader.options.logger?.log(TAG, Logger.Level.Verbose) {
            "Restricting $memoryCache's max size to ${memoryCache.maxSize} bytes."
        }
    }

    @Synchronized
    private fun unregisterActivityCallbacks() {
        val memoryCacheReference = this.memoryCache ?: return
        this.memoryCache = null
        application?.unregisterActivityLifecycleCallbacks(this)

        // Preserve any changes the app made while the UI was hidden.
        val memoryCache = memoryCacheReference.get() ?: return
        if (memoryCache.maxSize != appliedMaxSize) return
        val application = application
        memoryCache.maxSize = if (
            memoryCacheMaxSizeScreens != Double.POSITIVE_INFINITY && application != null
        ) {
            memoryCache.foregroundMaxSize(application)
        } else {
            previousMaxSize
        }

        imageLoader.get()?.options?.logger?.log(TAG, Logger.Level.Verbose) {
            "Restoring $memoryCache's max size to ${memoryCache.maxSize} bytes."
        }
    }

    override fun onActivityStarted(activity: Activity) = unregisterActivityCallbacks()

    override fun onLowMemory() = onTrimMemory(TRIM_MEMORY_COMPLETE)

    override fun onConfigurationChanged(newConfig: Configuration) {
        val imageLoader = imageLoader.get() ?: return shutdown()
        // The display size may have changed.
        updateForegroundMaxSize(imageLoader)
    }

    private companion object {
        private const val TAG = "AndroidSystemCallbacks"
        private const val BYTES_PER_PIXEL = 4L
    }
}
