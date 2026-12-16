package coil3

import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.map.Mapper
import coil3.memory.MemoryCache
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.test.utils.FakeImage
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import coil3.util.Logger
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest

class LazyKeyerTest : RobolectricTest() {

    private data class CustomData(val id: String)
    private data class SourceWrapper(val id: String)
    private data class UnknownData(val id: String)
    private data class NullableData(val id: String)

    private class GatedFirstDispatchDispatcher : CoroutineDispatcher() {
        private var gated = false
        var pendingBlock: Runnable? = null

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            if (!gated) {
                gated = true
                pendingBlock = block
            } else {
                block.run()
            }
        }
    }

    private inline fun <reified T : Any> fakeFetcherFactory(
        dataSource: DataSource = DataSource.MEMORY,
        crossinline onFetch: (T) -> Unit = {},
    ) = Fetcher.Factory<T> { data, _, _ ->
        Fetcher {
            onFetch(data)
            ImageFetchResult(FakeImage(), isSampled = false, dataSource = dataSource)
        }
    }

    private fun newLoader(
        fetcherCoroutineContext: CoroutineContext? = null,
        logger: Logger? = null,
        eventListener: EventListener? = null,
        configureComponents: ComponentRegistry.Builder.() -> Unit = {},
    ): RealImageLoader = ImageLoader.Builder(context)
        .diskCache(null)
        .serviceLoaderEnabled(false)
        .apply {
            if (fetcherCoroutineContext != null) fetcherCoroutineContext(fetcherCoroutineContext)
            if (logger != null) logger(logger)
            if (eventListener != null) eventListener(eventListener)
        }
        .components(configureComponents)
        .build() as RealImageLoader

    private fun request(data: Any, builder: ImageRequest.Builder.() -> Unit = {}) =
        ImageRequest.Builder(context).data(data).apply(builder).build()

    @Test
    fun uriKeyerHitAndMissDoNotInitializeLazyKeyers() = runTest {
        var lazyInitCount = 0
        var fetchCount = 0
        val imageLoader = newLoader {
            addKeyers {
                lazyInitCount++
                listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
            }
            add(fakeFetcherFactory<Uri>(DataSource.NETWORK) { fetchCount++ })
        }

        val first = imageLoader.execute(request("https://example.com/image.png")) as SuccessResult
        assertEquals(DataSource.NETWORK, first.dataSource)
        assertEquals(0, lazyInitCount)

        val second = imageLoader.execute(request("https://example.com/image.png")) as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(1, fetchCount)
        assertEquals(0, lazyInitCount)
    }

    @Test
    fun lazyKeyerInitializesOnFetcherCoroutineContextAndCachesSynchronously() = runTest {
        var lazyInitCount = 0
        var fetchCount = 0
        var insideFetcher = false
        var initInsideFetcher = false
        var keyerInsideFetcher = true
        var keyEndInsideFetcher = true
        var fetcherDispatches = 0

        val trackingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                fetcherDispatches++
                insideFetcher = true
                try {
                    block.run()
                } finally {
                    insideFetcher = false
                }
            }
        }

        val imageLoader = newLoader(
            fetcherCoroutineContext = trackingDispatcher,
            eventListener = object : EventListener() {
                override fun keyEnd(request: ImageRequest, output: String?) {
                    keyEndInsideFetcher = insideFetcher
                }
            },
        ) {
            addKeyers {
                lazyInitCount++
                initInsideFetcher = insideFetcher
                listOf(
                    Keyer { data: CustomData, _ ->
                        keyerInsideFetcher = insideFetcher
                        "custom:${data.id}"
                    } to CustomData::class,
                )
            }
            add(fakeFetcherFactory<CustomData> { fetchCount++ })
        }

        val first = imageLoader.execute(request(CustomData("1"))) as SuccessResult
        assertEquals(DataSource.MEMORY, first.dataSource)
        assertEquals(MemoryCache.Key("custom:1"), first.memoryCacheKey)
        assertEquals(1, lazyInitCount)
        assertTrue(initInsideFetcher)
        assertFalse(keyerInsideFetcher)
        assertFalse(keyEndInsideFetcher)
        assertTrue(fetcherDispatches > 0)

        fetcherDispatches = 0
        val second = imageLoader.execute(request(CustomData("1"))) as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(MemoryCache.Key("custom:1"), second.memoryCacheKey)
        assertEquals(1, lazyInitCount)
        assertEquals(1, fetchCount)
        assertEquals(0, fetcherDispatches)
    }

    @Test
    fun deterministicToctouInterleavingStillResolvesLazyKey() = runTest {
        suspend fun runInterleaved(
            pausedId: String,
            completingId: String,
            expectedDataSource: DataSource,
        ) {
            var lazyInitCount = 0
            var pausedIdFetches = 0
            val gatedDispatcher = GatedFirstDispatchDispatcher()
            val loader = newLoader(fetcherCoroutineContext = Dispatchers.Unconfined) {
                addKeyers {
                    lazyInitCount++
                    listOf(Keyer { d: CustomData, _ -> "custom:${d.id}" } to CustomData::class)
                }
                add(fakeFetcherFactory<CustomData> { if (it.id == pausedId) pausedIdFetches++ })
            }

            // Paused request runs eager keyers while lazyKeyers is uninitialized,
            // then suspends entering withContext(fetcherCoroutineContext) in newCacheKey.
            var pausedResult: SuccessResult? = null
            val pausedJob = launch(Dispatchers.Unconfined) {
                pausedResult = loader.execute(
                    request(CustomData(pausedId)) { fetcherCoroutineContext(gatedDispatcher) },
                ) as SuccessResult
            }
            assertEquals(0, lazyInitCount)
            val resumePaused = assertNotNull(gatedDispatcher.pendingBlock)

            // Completing request initializes lazyKeyers before the paused request resumes.
            loader.execute(request(CustomData(completingId)))
            assertEquals(1, lazyInitCount)

            // Resuming must still query lazyKeyers and resolve the key despite prior init.
            resumePaused.run()
            pausedJob.join()

            val expectedKey = MemoryCache.Key("custom:$pausedId")
            assertEquals(1, lazyInitCount)
            assertEquals(1, pausedIdFetches)
            assertEquals(expectedDataSource, pausedResult?.dataSource)
            assertEquals(expectedKey, pausedResult?.memoryCacheKey)
            assertEquals(FakeImage(), loader.memoryCache?.get(expectedKey)?.image)
        }

        runInterleaved("shared", "shared", DataSource.MEMORY_CACHE)
        runInterleaved("c", "d", DataSource.MEMORY)
    }

    @Test
    fun componentRegistryCopyPreservesLazySemantics() {
        val options = Options(context)
        var lazyInitCount = 0
        val original = ComponentRegistry.Builder()
            .addKeyers {
                lazyInitCount++
                listOf(Keyer { data: CustomData, _ -> "lazy:${data.id}" } to CustomData::class)
            }
            .build()

        val copyBeforeInit = original.newBuilder().build()
        assertEquals(0, lazyInitCount)

        assertEquals("lazy:1", original.key(CustomData("1"), options))
        assertEquals("lazy:2", copyBeforeInit.key(CustomData("2"), options))
        assertEquals("lazy:3", original.newBuilder().build().key(CustomData("3"), options))
        assertEquals(1, lazyInitCount)

        val withExplicit = ComponentRegistry.Builder()
            .addKeyers {
                lazyInitCount++
                listOf(Keyer { data: CustomData, _ -> "lazy:${data.id}" } to CustomData::class)
            }
            .build()
            .newBuilder()
            .add(Keyer { data: CustomData, _ -> "explicit:${data.id}" })
            .build()
        assertEquals("explicit:4", withExplicit.key(CustomData("4"), options))
        assertEquals(1, lazyInitCount)
    }

    @Test
    fun publicKeyAndKeyersBehavior() {
        val options = Options(context)
        val eagerKeyer = Keyer { data: String, _ -> "eager:$data" }
        val lazyKeyer = Keyer { data: CustomData, _ -> "lazy:${data.id}" }

        fun newRegistry(onInit: () -> Unit) = ComponentRegistry.Builder()
            .add(eagerKeyer)
            .addKeyers {
                onInit()
                listOf(lazyKeyer to CustomData::class)
            }
            .build()

        var warmInitCount = 0
        val warmRegistry = newRegistry { warmInitCount++ }
        assertEquals("eager:hello", warmRegistry.key("hello", options))
        assertEquals(0, warmInitCount)
        assertEquals("lazy:world", warmRegistry.key(CustomData("world"), options))
        assertEquals(1, warmInitCount)
        assertSame(warmRegistry.keyers, warmRegistry.keyers)

        var coldInitCount = 0
        val coldRegistry = newRegistry { coldInitCount++ }
        assertEquals(0, coldInitCount)
        val first = coldRegistry.keyers
        val second = coldRegistry.keyers
        assertEquals(1, coldInitCount)
        assertSame(first, second)
        assertEquals(listOf(eagerKeyer, lazyKeyer), first.map { it.first })
    }

    @Test
    fun emptyLazyKeyersListDoesNotReinitialize() = runTest {
        var lazyInitCount = 0
        val imageLoader = newLoader {
            addKeyers {
                lazyInitCount++
                emptyList()
            }
            add(fakeFetcherFactory<UnknownData>())
        }

        repeat(3) { index ->
            val result = imageLoader.execute(request(UnknownData("$index"))) as SuccessResult
            assertNull(result.memoryCacheKey)
        }
        assertEquals(1, lazyInitCount)
    }

    @Test
    fun eventListenerOrderAndMissingKeyerLoggingSemantics() = runTest {
        val events = mutableListOf<String>()
        var eagerCalls = 0
        var lazyCalls = 0
        val warnings = mutableListOf<String>()

        val logger = object : Logger {
            override var minLevel = Logger.Level.Warn
            override fun log(tag: String, level: Logger.Level, message: String?, throwable: Throwable?) {
                if (level == Logger.Level.Warn && message != null) warnings += message
            }
        }
        val listener = object : EventListener() {
            override fun keyStart(request: ImageRequest, input: Any) {
                events += "keyStart"
            }

            override fun keyEnd(request: ImageRequest, output: String?) {
                events += "keyEnd:$output"
            }
        }

        val imageLoader = newLoader(logger = logger, eventListener = listener) {
            add(
                Keyer { _: NullableData, _ ->
                    eagerCalls++
                    events += "eagerNullable"
                    null
                },
            )
            add(
                Keyer { _: CustomData, _ ->
                    eagerCalls++
                    events += "eagerCustom"
                    null
                },
            )
            addKeyers {
                listOf(
                    Keyer { data: CustomData, _ ->
                        lazyCalls++
                        events += "lazyCustom"
                        "custom:${data.id}"
                    } to CustomData::class,
                )
            }
            add(fakeFetcherFactory<Any>())
        }

        imageLoader.execute(request(CustomData("1")))
        assertEquals(listOf("keyStart", "eagerCustom", "lazyCustom", "keyEnd:custom:1"), events)
        assertEquals(1, eagerCalls)
        assertEquals(1, lazyCalls)
        assertTrue(warnings.isEmpty())

        events.clear()
        val hit = imageLoader.execute(request(CustomData("1"))) as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, hit.dataSource)
        assertEquals(listOf("keyStart", "eagerCustom", "lazyCustom", "keyEnd:custom:1"), events)

        events.clear()
        imageLoader.execute(request(NullableData("n")))
        assertEquals(listOf("keyStart", "eagerNullable", "keyEnd:null"), events)
        assertTrue(warnings.isEmpty())

        events.clear()
        imageLoader.execute(request(UnknownData("u")))
        assertEquals(listOf("keyStart", "keyEnd:null"), events)
        assertEquals(1, warnings.size)
        assertTrue(warnings[0].contains("UnknownData"))
    }

    @Test
    fun explicitKeyDisabledCacheMapperAndServiceLoaderDisabled() = runTest {
        var lazyInitCount = 0
        val events = mutableListOf<String>()

        val loader = newLoader(
            eventListener = object : EventListener() {
                override fun keyStart(request: ImageRequest, input: Any) {
                    events += "keyStart"
                }

                override fun keyEnd(request: ImageRequest, output: String?) {
                    events += "keyEnd:$output"
                }
            },
        ) {
            add(Mapper { source: SourceWrapper, _ -> CustomData(source.id) })
            addKeyers {
                lazyInitCount++
                listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
            }
            add(fakeFetcherFactory<CustomData>())
        }

        assertFalse(newLoader().components.hasLazyKeyers)

        val explicit = loader.execute(
            request(CustomData("explicit")) { memoryCacheKey("my-explicit-key") },
        ) as SuccessResult
        assertEquals(MemoryCache.Key("my-explicit-key"), explicit.memoryCacheKey)
        assertEquals(0, lazyInitCount)
        assertTrue(events.isEmpty())

        val disabled = loader.execute(
            request(CustomData("disabled")) { memoryCachePolicy(CachePolicy.DISABLED) },
        ) as SuccessResult
        assertNull(disabled.memoryCacheKey)
        assertEquals(0, lazyInitCount)

        val mapped = loader.execute(
            request(SourceWrapper("mapped")) { memoryCacheKeyExtra("theme", "dark") },
        ) as SuccessResult
        assertEquals(MemoryCache.Key("custom:mapped", mapOf("theme" to "dark")), mapped.memoryCacheKey)
        assertEquals(1, lazyInitCount)
    }
}
