package coil3

import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.plusAssign
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest

class SingletonImageLoaderCommonTest : RobolectricTest() {

    @AfterTest
    fun after() {
        SingletonImageLoader.reset()
    }

    @Test
    fun setImageLoaderFactoryIsInvokedExactlyOnce() {
        val imageLoader1 = ImageLoader(context)

        val factory = TestSingletonImageLoaderFactory(lazyOf(imageLoader1))
        SingletonImageLoader.setUnsafe(factory)

        assertFalse(factory.isInitialized)

        val imageLoader2 = SingletonImageLoader.get(context)

        assertSame(imageLoader1, imageLoader2)

        assertTrue(factory.isInitialized)

        val imageLoader3 = SingletonImageLoader.get(context)

        assertSame(imageLoader1, imageLoader3)
    }

    @Test
    @OptIn(ExperimentalAtomicApi::class)
    fun concurrentGetInvokesFactoryOnce() = runTest {
        val calls = AtomicInt(0)
        val factoryEntered = CompletableDeferred<Unit>()
        SingletonImageLoader.setSafe {
            calls += 1
            factoryEntered.complete(Unit)
            ImageLoader(it)
        }

        val secondReady = CompletableDeferred<Unit>()
        val second = async(Dispatchers.Default) {
            secondReady.complete(Unit)
            factoryEntered.await()
            SingletonImageLoader.get(context)
        }
        secondReady.await()
        val first = SingletonImageLoader.get(context)

        assertSame(first, second.await())
        assertEquals(1, calls.load())
    }

    @Test
    fun setImageLoaderSafeThrowsIfDefaultIsAlreadyCreated() {
        SingletonImageLoader.get(context)

        assertFails {
            SingletonImageLoader.setSafe(::ImageLoader)
        }
    }
}

class TestSingletonImageLoaderFactory(
    private val imageLoaderLazy: Lazy<ImageLoader>,
) : SingletonImageLoader.Factory {

    constructor(context: PlatformContext) : this(lazy { ImageLoader(context) })

    private val _isInitialized = atomic(false)
    val isInitialized: Boolean by _isInitialized

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        check(!_isInitialized.getAndSet(true)) {
            "newImageLoader was invoked more than once."
        }
        return imageLoaderLazy.value
    }
}
