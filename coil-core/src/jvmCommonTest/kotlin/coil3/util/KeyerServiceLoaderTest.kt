package coil3.util

import coil3.ComponentRegistry
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.serviceLoaderEnabled
import coil3.test.utils.FakeImage
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

data class ServiceLoadedKeyData(val id: String)
data class PriorityServiceLoadedKeyData(val id: String)

internal class TestKeyerServiceLoaderTarget : KeyerServiceLoaderTarget<ServiceLoadedKeyData> {
    override fun keyer() = Keyer { data: ServiceLoadedKeyData, _ -> "service:${data.id}" }
    override fun type() = ServiceLoadedKeyData::class
}

internal class LowPriorityKeyerServiceLoaderTarget :
    KeyerServiceLoaderTarget<PriorityServiceLoadedKeyData> {
    override fun keyer() = Keyer { data: PriorityServiceLoadedKeyData, _ -> "low:${data.id}" }
    override fun type() = PriorityServiceLoadedKeyData::class
    override fun priority() = 1
}

internal class HighPriorityKeyerServiceLoaderTarget :
    KeyerServiceLoaderTarget<PriorityServiceLoadedKeyData> {
    override fun keyer() = Keyer { data: PriorityServiceLoadedKeyData, _ -> "high:${data.id}" }
    override fun type() = PriorityServiceLoadedKeyData::class
    override fun priority() = 10
}

internal class NullKeyerServiceLoaderTarget : KeyerServiceLoaderTarget<ServiceLoadedKeyData> {
    override fun keyer(): Keyer<ServiceLoadedKeyData>? = null
    override fun type() = ServiceLoadedKeyData::class
}

internal class NullTypeServiceLoaderTarget : KeyerServiceLoaderTarget<ServiceLoadedKeyData> {
    override fun keyer() = Keyer { data: ServiceLoadedKeyData, _ -> "ignored:${data.id}" }
    override fun type() = null
}

class KeyerServiceLoaderTest : RobolectricTest() {

    private fun newLoader(
        serviceLoaderEnabled: Boolean = true,
        onFetch: () -> Unit = {},
        configure: ComponentRegistry.Builder.() -> Unit = {},
    ) = ImageLoader.Builder(context)
        .diskCache(null)
        .serviceLoaderEnabled(serviceLoaderEnabled)
        .components {
            configure()
            add(
                Fetcher.Factory<Any> { _, _, _ ->
                    Fetcher {
                        onFetch()
                        ImageFetchResult(FakeImage(), isSampled = false, dataSource = DataSource.MEMORY)
                    }
                },
            )
        }
        .build()

    @Test
    fun `jvm ServiceLoader discovers keyers respects priority skips nulls and honors overrides`() = runTest {
        var fetchCount = 0
        val loader = newLoader(onFetch = { fetchCount++ })

        val first = loader.execute(ImageRequest.Builder(context).data(ServiceLoadedKeyData("1")).build())
        assertIs<SuccessResult>(first)
        assertEquals(MemoryCache.Key("service:1"), first.memoryCacheKey)
        assertEquals(1, fetchCount)

        val second = loader.execute(ImageRequest.Builder(context).data(ServiceLoadedKeyData("1")).build())
        assertIs<SuccessResult>(second)
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(1, fetchCount)

        val priority = loader.execute(
            ImageRequest.Builder(context).data(PriorityServiceLoadedKeyData("p")).build(),
        ) as SuccessResult
        assertEquals(MemoryCache.Key("high:p"), priority.memoryCacheKey)

        val overridden = newLoader {
            add(Keyer { data: ServiceLoadedKeyData, _ -> "explicit:${data.id}" })
        }.execute(ImageRequest.Builder(context).data(ServiceLoadedKeyData("o")).build()) as SuccessResult
        assertEquals(MemoryCache.Key("explicit:o"), overridden.memoryCacheKey)

        val disabledLoader = newLoader(serviceLoaderEnabled = false)
        val disabled = disabledLoader.execute(
            ImageRequest.Builder(context).data(ServiceLoadedKeyData("off")).build(),
        ) as SuccessResult
        assertNull(disabled.memoryCacheKey)
        assertTrue(ServiceLoaderComponentRegistry.keyers.isNotEmpty())
        assertFalse(disabledLoader.components.keyers.any { it.second == ServiceLoadedKeyData::class })
    }

    @Test
    fun `cross-thread copy during initialization does not block or duplicate init`() {
        val options = Options(context)
        var initCount = 0
        val enteredInit = CountDownLatch(1)
        val allowFinish = CountDownLatch(1)

        val original = ComponentRegistry.Builder()
            .addKeyers {
                initCount++
                enteredInit.countDown()
                assertTrue(allowFinish.await(5, TimeUnit.SECONDS))
                listOf(Keyer { data: ServiceLoadedKeyData, _ -> "lazy:${data.id}" } to ServiceLoadedKeyData::class)
            }
            .build()

        var originalKey: String? = null
        val worker = thread {
            originalKey = original.key(ServiceLoadedKeyData("1"), options)
        }

        assertTrue(enteredInit.await(5, TimeUnit.SECONDS))
        // Copying while another thread holds the Lazy initialization lock must not block.
        val copyDuringInit = original.newBuilder().build()
        allowFinish.countDown()
        worker.join(5000)

        assertFalse(worker.isAlive)
        assertEquals("lazy:1", originalKey)
        assertEquals("lazy:2", copyDuringInit.key(ServiceLoadedKeyData("2"), options))
        assertEquals(1, initCount)
    }
}
