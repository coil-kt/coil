package coil3

import coil3.SingletonImageLoader.Factory
import coil3.annotation.DelicateCoilApi
import kotlin.concurrent.Volatile
import kotlin.jvm.JvmStatic
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

/**
 * A class that holds the singleton [ImageLoader] instance.
 */
object SingletonImageLoader {
    private val lock = SynchronizedObject()
    @Volatile private var reference: Any? = null

    /**
     * Get the singleton [ImageLoader].
     */
    @JvmStatic
    fun get(context: PlatformContext): ImageLoader {
        return (reference as? ImageLoader) ?: newImageLoader(context)
    }

    /**
     * Set the [Factory] that will be used to lazily create the singleton [ImageLoader].
     *
     * This function is similar to [setUnsafe] except:
     *
     * - If an [ImageLoader] has already been created it **will not** be replaced with [factory].
     * - If the singleton [ImageLoader] has already been created, an error will be thrown as it
     *   indicates [setSafe] is being called too late and after [get] has already been called.
     * - It's safe to call [setSafe] multiple times.
     *
     * The factory is guaranteed to be invoked at most once.
     */
    @JvmStatic
    fun setSafe(factory: Factory): Unit = synchronized(lock) {
        val value = reference
        if (value !is ImageLoader) {
            reference = factory
        } else if (value.isDefault) {
            error(
                "The singleton image loader has already been created. This indicates that " +
                    "'setSafe' is being called after the first 'get' call. Ensure that " +
                    "'setSafe' is called before any Coil API usages (e.g. `load`, " +
                    "`AsyncImage`, `rememberAsyncImagePainter`, etc.).",
            )
        }
    }

    /**
     * Set the singleton [ImageLoader] and overwrite any previously set value.
     */
    @DelicateCoilApi
    @JvmStatic
    fun setUnsafe(imageLoader: ImageLoader): Unit = synchronized(lock) {
        reference = imageLoader
    }

    /**
     * Set the [Factory] that will be used to lazily create the singleton [ImageLoader] and
     * overwrite any previously set value.
     *
     * The factory is guaranteed to be invoked at most once.
     */
    @DelicateCoilApi
    @JvmStatic
    fun setUnsafe(factory: Factory): Unit = synchronized(lock) {
        reference = factory
    }

    /**
     * Clear the [ImageLoader] or [Factory] held by this class.
     */
    @DelicateCoilApi
    @JvmStatic
    fun reset(): Unit = synchronized(lock) {
        reference = null
    }

    /**
     * Create and set the new singleton [ImageLoader].
     */
    private fun newImageLoader(context: PlatformContext): ImageLoader = synchronized(lock) {
        val value = reference
        if (value is ImageLoader) {
            return value
        }

        val applicationContext = context.applicationContext()
        val factory = (value as? Factory)
            ?: (applicationContext as? Factory)
            ?: DefaultSingletonImageLoaderFactory
        val imageLoader = factory.newImageLoader(applicationContext)

        // The factory can call setUnsafe to install a loader itself.
        val current = reference
        if (current is ImageLoader) {
            return current
        }

        reference = imageLoader
        return imageLoader
    }

    /**
     * A factory that creates the new singleton [ImageLoader].
     *
     * To configure how the singleton [ImageLoader] is created **either**:
     * - Implement [SingletonImageLoader.Factory] on your Android `Application` class.
     * - **Or** call [SingletonImageLoader.setSafe] with your [SingletonImageLoader.Factory].
     */
    fun interface Factory {

        /** Return a new [ImageLoader]. */
        fun newImageLoader(context: PlatformContext): ImageLoader
    }
}

internal expect fun PlatformContext.applicationContext(): PlatformContext

private val DefaultSingletonImageLoaderFactory = Factory { context ->
    ImageLoader.Builder(context)
        // Add a marker value so we know this was created by the default singleton image loader.
        .apply { extras[DefaultSingletonImageLoaderKey] = Unit }
        .build()
}

private val ImageLoader.isDefault: Boolean
    get() = defaults.extras[DefaultSingletonImageLoaderKey] != null

private val DefaultSingletonImageLoaderKey = Extras.Key(Unit)
