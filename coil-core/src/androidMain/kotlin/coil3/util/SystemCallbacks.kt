package coil3.util

import android.app.Activity
import android.app.Application
import android.app.Application.ActivityLifecycleCallbacks
import android.content.ComponentCallbacks2
import android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
import android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE
import android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
import android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import coil3.RealImageLoader
import coil3.annotation.VisibleForTesting
import coil3.memory.MemoryCache
import coil3.memoryCacheMaxSizePercentWhileInBackground

internal actual fun SystemCallbacks(
    imageLoader: RealImageLoader,
): SystemCallbacks = AndroidSystemCallbacks(imageLoader)

/**
 * Proxies [ActivityLifecycleCallbacks], [ComponentCallbacks2], and process lifecycle calls to a
 * weakly referenced [imageLoader].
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
    private val processLifecycle: () -> Lifecycle = { ProcessLifecycleOwner.get().lifecycle },
) : SystemCallbacks, ComponentCallbacks2, DefaultActivityLifecycleCallbacks, DefaultLifecycleObserver {
    @VisibleForTesting val imageLoader = WeakReference(imageLoader)
    @VisibleForTesting var application: Application? = null
        private set

    // A shared memory cache can outlive its image loader. Keep a weak reference so we can restore its size.
    private var memoryCache: WeakReference<MemoryCache>? = null
    private var previousMaxSize = 0L
    private var appliedMaxSize = 0L
    @VisibleForTesting var observedLifecycle: Lifecycle? = null
        private set

    @Synchronized
    override fun registerMemoryPressureCallbacks() {
        if (application != null) return
        val options = imageLoader.get()?.options ?: return
        val application = options.application
        if (application !is Application) {
            options.logger?.log(TAG, Logger.Level.Verbose) {
                "Automatic memory cache size management is disabled in preview contexts."
            }
            return
        }
        this.application = application
        application.registerComponentCallbacks(this)

        if (options.memoryCacheMaxSizePercentWhileInBackground != 1.0) {
            // The system doesn't dispatch TRIM_MEMORY_UI_HIDDEN while the process is kept at a
            // perceptible priority (e.g. by a foreground service) after its UI is hidden.
            // Observe the process lifecycle to restrict the memory cache in that case as well.
            runOnMainThread {
                synchronized(this) {
                    if (this.application != null && observedLifecycle == null) {
                        val lifecycle = processLifecycle()
                        lifecycle.addObserver(this)
                        observedLifecycle = lifecycle
                        if (lifecycle.currentState == Lifecycle.State.CREATED) {
                            val imageLoader = imageLoader.get()
                            if (imageLoader != null &&
                                imageLoader.options.memoryCacheLazy.isInitialized()
                            ) {
                                registerActivityCallbacks(imageLoader)
                            }
                        }
                    }
                }
            }
        }
    }

    @Synchronized
    override fun shutdown() {
        unregisterActivityCallbacks()
        application?.unregisterComponentCallbacks(this)
        application = null
        val lifecycle = observedLifecycle
        observedLifecycle = null
        if (lifecycle != null) {
            runOnMainThread {
                lifecycle.removeObserver(this)
            }
        }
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

    @Synchronized
    private fun registerActivityCallbacks(imageLoader: RealImageLoader) {
        if (this.memoryCache != null) return

        val application = application ?: return
        val percent = imageLoader.options.memoryCacheMaxSizePercentWhileInBackground
        if (percent == 1.0) return

        val memoryCache = imageLoader.memoryCache ?: return
        val initialMaxSize = memoryCache.initialMaxSize
        if (initialMaxSize == 0L) return

        val newMaxSize = (percent * initialMaxSize).toLong()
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
        memoryCache.maxSize = previousMaxSize

        imageLoader.get()?.options?.logger?.log(TAG, Logger.Level.Verbose) {
            "Restoring $memoryCache's max size to ${memoryCache.maxSize} bytes."
        }
    }

    override fun onActivityStarted(activity: Activity) = unregisterActivityCallbacks()

    override fun onStart(owner: LifecycleOwner) {
        if (imageLoader.get() == null) return shutdown()
        unregisterActivityCallbacks()
    }

    override fun onStop(owner: LifecycleOwner) {
        val imageLoader = imageLoader.get() ?: return shutdown()
        if (imageLoader.options.memoryCacheLazy.isInitialized()) {
            registerActivityCallbacks(imageLoader)
        }
    }

    override fun onLowMemory() = onTrimMemory(TRIM_MEMORY_COMPLETE)

    override fun onConfigurationChanged(newConfig: Configuration) {
        if (imageLoader.get() == null) shutdown()
    }

    private fun runOnMainThread(block: () -> Unit) {
        if (isMainThread()) {
            block()
        } else {
            Handler(Looper.getMainLooper()).post(block)
        }
    }

    private companion object {
        private const val TAG = "AndroidSystemCallbacks"
    }
}
