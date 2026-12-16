package coil3.intercept

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.widget.ImageView
import coil3.EventListener
import coil3.ImageLoader
import coil3.RealImageLoader
import coil3.asDrawable
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.intercept.EngineInterceptor.ExecuteResult
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.memory.MemoryCacheService.Companion.EXTRA_SIZE
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.RequestService
import coil3.request.SuccessResult
import coil3.request.transformations
import coil3.serviceLoaderEnabled
import coil3.size.Size
import coil3.target.ImageViewTarget
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import coil3.test.utils.size
import coil3.transform.CircleCropTransformation
import coil3.util.SystemCallbacks
import coil3.util.createBitmap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.robolectric.Shadows

class EngineInterceptorTest : RobolectricTest() {

    @Test
    fun `applyTransformations - transformations convert drawable to bitmap`() = runTest {
        val image = ColorDrawable(Color.BLACK).asImage()
        val size = Size(100, 100)
        val result = transform(
            result = ExecuteResult(
                image = image,
                isSampled = false,
                dataSource = DataSource.MEMORY,
                diskCacheKey = null,
            ),
            request = ImageRequest.Builder(context)
                .data(Unit)
                .transformations(CircleCropTransformation())
                .build(),
            options = Options(context, size = size),
            eventListener = EventListener.NONE,
            logger = null,
        )

        val resultDrawable = result.image.asDrawable(context.resources)
        assertIs<BitmapDrawable>(resultDrawable)
        assertEquals(resultDrawable.bitmap.size, size)
    }

    @Test
    fun `applyTransformations - empty transformations does not convert drawable to bitmap`() = runTest {
        val image = ColorDrawable(Color.BLACK).asImage()
        val result = transform(
            result = ExecuteResult(
                image = image,
                isSampled = false,
                dataSource = DataSource.MEMORY,
                diskCacheKey = null,
            ),
            request = ImageRequest.Builder(context)
                .data(Unit)
                .transformations(emptyList())
                .build(),
            options = Options(context, size = Size(100, 100)),
            eventListener = EventListener.NONE,
            logger = null,
        )

        assertSame(image, result.image)
    }

    @Test
    fun `lazy keyer includes transformation size and memoryCacheKeyExtras`() = runTest {
        data class TransformData(val id: String)

        var fetchCount = 0
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .components {
                addKeyers {
                    listOf(Keyer { data: TransformData, _ -> "lazy:${data.id}" } to TransformData::class)
                }
                add(
                    Fetcher.Factory<TransformData> { _, _, _ ->
                        Fetcher {
                            fetchCount++
                            ImageFetchResult(
                                image = createBitmap().asImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        val size = Size(64, 64)
        val transformation = CircleCropTransformation()
        val request = ImageRequest.Builder(context)
            .data(TransformData("1"))
            .size(size)
            .transformations(transformation)
            .memoryCacheKeyExtra("extra", "value")
            .build()

        val first = imageLoader.execute(request) as SuccessResult
        assertEquals(
            MemoryCache.Key(
                key = "lazy:1",
                extras = mapOf(
                    "coil#transformations" to "0:${transformation.cacheKey}",
                    "extra" to "value",
                    EXTRA_SIZE to size.toString(),
                ),
            ),
            first.memoryCacheKey,
        )
        assertEquals(1, fetchCount)

        val second = imageLoader.execute(request) as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(first.memoryCacheKey, second.memoryCacheKey)
        assertEquals(1, fetchCount)
    }

    @Test
    fun `lazy keyer hardware cache validation runs on main thread for ViewTarget`() {
        data class HwData(val id: String)

        val mainThread = Looper.getMainLooper().thread
        val initThread = AtomicReference<Thread?>(null)
        val initDone = CountDownLatch(1)
        val viewCheckThreadsAfterInit = mutableListOf<Thread>()
        var fetchCount = 0

        val imageView = object : ImageView(context) {
            override fun isAttachedToWindow(): Boolean {
                if (initThread.get() != null) {
                    synchronized(viewCheckThreadsAfterInit) {
                        viewCheckThreadsAfterInit += Thread.currentThread()
                    }
                }
                return true
            }

            override fun isHardwareAccelerated(): Boolean {
                if (initThread.get() != null) {
                    synchronized(viewCheckThreadsAfterInit) {
                        viewCheckThreadsAfterInit += Thread.currentThread()
                    }
                }
                return true
            }
        }

        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .fetcherCoroutineContext(Dispatchers.IO)
            .components {
                addKeyers {
                    initThread.set(Thread.currentThread())
                    initDone.countDown()
                    listOf(Keyer { data: HwData, _ -> "lazy:${data.id}" } to HwData::class)
                }
                add(
                    Fetcher.Factory<HwData> { _, _, _ ->
                        Fetcher {
                            fetchCount++
                            ImageFetchResult(
                                image = createBitmap().asImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        val cachedBitmap = createBitmap(config = Bitmap.Config.HARDWARE).asImage()
        imageLoader.memoryCache!![MemoryCache.Key("lazy:hw")] = MemoryCache.Value(cachedBitmap)

        var successResult: SuccessResult? = null
        var errorThrowable: Throwable? = null
        imageLoader.enqueue(
            ImageRequest.Builder(context)
                .data(HwData("hw"))
                .size(100, 100)
                .target(ImageViewTarget(imageView))
                .listener(
                    onSuccess = { _, result -> successResult = result },
                    onError = { _, result -> errorThrowable = result.throwable },
                )
                .build(),
        )

        assertTrue(initDone.await(5, TimeUnit.SECONDS))
        val deadline = System.nanoTime() + 5_000_000_000L
        while (successResult == null && errorThrowable == null && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.yield()
        }
        errorThrowable?.let { throw it }

        val result = assertNotNull(successResult)
        assertEquals(DataSource.MEMORY_CACHE, result.dataSource)
        assertEquals(0, fetchCount)
        assertNotSame(mainThread, assertNotNull(initThread.get()))
        assertTrue(viewCheckThreadsAfterInit.isNotEmpty())
        assertTrue(viewCheckThreadsAfterInit.all { it === mainThread })
    }

    private fun newInterceptor(key: String? = TEST_KEY): EngineInterceptor {
        val imageLoader = ImageLoader.Builder(context)
            .components {
                add(Keyer { _: Any, _ -> key })
            }
            .build() as RealImageLoader
        val systemCallbacks = SystemCallbacks(imageLoader)
        return EngineInterceptor(
            imageLoader = imageLoader,
            systemCallbacks = systemCallbacks,
            requestService = RequestService(imageLoader, systemCallbacks, null),
            logger = null,
        )
    }

    companion object {
        private const val TEST_KEY = "test_key"
    }
}
