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
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
            ImageFetchResult(
                image = FakeImage(),
                isSampled = false,
                dataSource = dataSource,
            )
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

    private fun request(
        data: Any,
        builder: ImageRequest.Builder.() -> Unit = {},
    ) = ImageRequest.Builder(context).data(data).apply(builder).build()

    private fun newKeyerRegistry(
        eagerKeyer: Keyer<String>,
        lazyKeyer: Keyer<CustomData>,
        onLazyInit: () -> Unit,
    ) = ComponentRegistry.Builder()
        .add(eagerKeyer)
        .addKeyers {
            onLazyInit()
            listOf(lazyKeyer to CustomData::class)
        }
        .build()

    private fun assertCombinedKeyers(
        registry: ComponentRegistry,
        eagerKeyer: Keyer<*>,
        lazyKeyer: Keyer<*>,
    ) {
        val first = registry.keyers
        val second = registry.keyers
        assertSame(first, second)
        assertEquals(2, first.size)
        assertSame(eagerKeyer, first[0].first)
        assertSame(lazyKeyer, first[1].first)
    }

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

        val first = imageLoader.execute(request("https://example.com/image.png"))
        assertIs<SuccessResult>(first)
        assertEquals(DataSource.NETWORK, first.dataSource)
        assertEquals(1, fetchCount)
        assertEquals(0, lazyInitCount)

        val second = imageLoader.execute(request("https://example.com/image.png"))
        assertIs<SuccessResult>(second)
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(1, fetchCount)
        assertEquals(0, lazyInitCount)
    }

    @Test
    fun lazyKeyerInitializesOnFetcherCoroutineContextAndCachesSynchronously() = runTest {
        var lazyInitCount = 0
        var fetchCount = 0
        var insideFetcherDispatcher = false
        var initializedInsideFetcherDispatcher = false
        var keyerInsideFetcherDispatcher = true
        var keyEndInsideFetcherDispatcher = true
        var fetcherDispatchCount = 0

        val trackingDispatcher = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                fetcherDispatchCount++
                insideFetcherDispatcher = true
                try {
                    block.run()
                } finally {
                    insideFetcherDispatcher = false
                }
            }
        }

        val imageLoader = newLoader(
            fetcherCoroutineContext = trackingDispatcher,
            eventListener = object : EventListener() {
                override fun keyEnd(request: ImageRequest, output: String?) {
                    keyEndInsideFetcherDispatcher = insideFetcherDispatcher
                }
            },
        ) {
            addKeyers {
                lazyInitCount++
                initializedInsideFetcherDispatcher = insideFetcherDispatcher
                listOf(
                    Keyer { data: CustomData, _ ->
                        keyerInsideFetcherDispatcher = insideFetcherDispatcher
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
        assertTrue(initializedInsideFetcherDispatcher)
        assertFalse(keyerInsideFetcherDispatcher)
        assertFalse(keyEndInsideFetcherDispatcher)
        assertEquals(1, fetchCount)
        assertTrue(fetcherDispatchCount > 0)

        fetcherDispatchCount = 0
        val second = imageLoader.execute(request(CustomData("1"))) as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(MemoryCache.Key("custom:1"), second.memoryCacheKey)
        assertEquals(1, lazyInitCount)
        assertEquals(1, fetchCount)
        assertEquals(0, fetcherDispatchCount)
    }

    @Test
    fun deterministicToctouInterleavingStillResolvesLazyKey() = runTest {
        suspend fun runInterleaved(
            pausedId: String,
            completingId: String,
            expectedDataSource: DataSource,
            expectedFetchesForPausedId: Int,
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
            assertEquals(expectedFetchesForPausedId, pausedIdFetches)
            assertEquals(expectedDataSource, pausedResult?.dataSource)
            assertEquals(expectedKey, pausedResult?.memoryCacheKey)
            assertEquals(FakeImage(), loader.memoryCache?.get(expectedKey)?.image)
        }

        runInterleaved("shared", "shared", DataSource.MEMORY_CACHE, expectedFetchesForPausedId = 1)
        runInterleaved("c", "d", DataSource.MEMORY, expectedFetchesForPausedId = 1)
    }

    @Test
    fun concurrentFirstRequestsInitializeLazyKeyersOnce() = runTest {
        var lazyInitCount = 0
        val imageLoader = newLoader(fetcherCoroutineContext = Dispatchers.Default) {
            addKeyers {
                lazyInitCount++
                listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
            }
            add(fakeFetcherFactory<CustomData>())
        }

        val results = (0 until 16).map { index ->
            async(Dispatchers.Default) {
                imageLoader.execute(request(CustomData("item-$index"))) as SuccessResult
            }
        }.awaitAll()

        assertEquals(1, lazyInitCount)
        results.forEachIndexed { index, result ->
            assertEquals(MemoryCache.Key("custom:item-$index"), result.memoryCacheKey)
        }
    }

    @Test
    fun componentRegistryCopyPreservesLazySemantics() {
        val options = Options(context)
        var lazyInitCount = 0
        var copyDuringInit: ComponentRegistry? = null
        lateinit var original: ComponentRegistry
        original = ComponentRegistry.Builder()
            .addKeyers {
                lazyInitCount++
                copyDuringInit = original.newBuilder().build()
                listOf(Keyer { data: CustomData, _ -> "lazy:${data.id}" } to CustomData::class)
            }
            .build()

        // Copying before initialization must not trigger initialization.
        val copyBeforeInit = original.newBuilder().build()
        assertEquals(0, lazyInitCount)

        // Initializing via original shares initialized keyers with copies.
        assertEquals("lazy:1", original.key(CustomData("1"), options))
        assertEquals(1, lazyInitCount)
        assertEquals("lazy:2", copyBeforeInit.key(CustomData("2"), options))
        assertEquals("lazy:3", copyDuringInit?.key(CustomData("3"), options))
        assertEquals(1, lazyInitCount)

        // Copying after initialization must not re-run the factory.
        val copyAfterInit = original.newBuilder().build()
        assertEquals("lazy:4", copyAfterInit.key(CustomData("4"), options))
        assertEquals(1, lazyInitCount)

        // Explicit keyers added to a copied builder run before lazy keyers without triggering them.
        var freshInitCount = 0
        val fresh = ComponentRegistry.Builder()
            .addKeyers {
                freshInitCount++
                listOf(Keyer { data: CustomData, _ -> "lazy:${data.id}" } to CustomData::class)
            }
            .build()
        val withExplicit = fresh.newBuilder()
            .add(Keyer { data: CustomData, _ -> "explicit:${data.id}" })
            .build()
        assertEquals("explicit:5", withExplicit.key(CustomData("5"), options))
        assertEquals(0, freshInitCount)
    }

    @Test
    fun publicKeyAndKeyersBehavior() {
        val options = Options(context)
        var lazyInitCount = 0
        val eagerKeyer = Keyer { data: String, _ -> "eager:$data" }
        val lazyKeyer = Keyer { data: CustomData, _ -> "lazy:${data.id}" }
        val registry = newKeyerRegistry(eagerKeyer, lazyKeyer) { lazyInitCount++ }

        // Matching an eager keyer via public key() must not initialize lazyKeyers.
        assertEquals("eager:hello", registry.key("hello", options))
        assertEquals(0, lazyInitCount)

        // Unmatched data triggers lazyKeyers; keyers property caches the merged list.
        assertEquals("lazy:world", registry.key(CustomData("world"), options))
        assertEquals(1, lazyInitCount)
        assertCombinedKeyers(registry, eagerKeyer, lazyKeyer)
    }

    @Test
    fun coldPublicKeyersGetterInitializesOnceAndCachesResult() {
        var lazyInitCount = 0
        val eagerKeyer = Keyer { data: String, _ -> "eager:$data" }
        val lazyKeyer = Keyer { data: CustomData, _ -> "lazy:${data.id}" }
        val registry = newKeyerRegistry(eagerKeyer, lazyKeyer) { lazyInitCount++ }

        assertEquals(0, lazyInitCount)
        assertCombinedKeyers(registry, eagerKeyer, lazyKeyer)
        assertEquals(1, lazyInitCount)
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

        // 1. Eager returns null, lazy returns key: keyStart -> eager -> lazy -> keyEnd, no warning.
        imageLoader.execute(request(CustomData("1")))
        assertEquals(listOf("keyStart", "eagerCustom", "lazyCustom", "keyEnd:custom:1"), events)
        assertEquals(1, eagerCalls)
        assertEquals(1, lazyCalls)
        assertTrue(warnings.isEmpty())

        // 2. Subsequent cache hit runs synchronously with same event order.
        events.clear()
        val hit = imageLoader.execute(request(CustomData("1"))) as SuccessResult
        assertEquals(DataSource.MEMORY_CACHE, hit.dataSource)
        assertEquals(listOf("keyStart", "eagerCustom", "lazyCustom", "keyEnd:custom:1"), events)
        assertTrue(warnings.isEmpty())

        // 3. Eager keyer exists for NullableData and returns null: must NOT log missing-keyer Warn.
        events.clear()
        imageLoader.execute(request(NullableData("n")))
        assertEquals(listOf("keyStart", "eagerNullable", "keyEnd:null"), events)
        assertTrue(warnings.isEmpty())

        // 4. Neither eager nor lazy has keyer for UnknownData: logs Warn once.
        events.clear()
        imageLoader.execute(request(UnknownData("u")))
        assertEquals(listOf("keyStart", "keyEnd:null"), events)
        assertEquals(1, warnings.size)
        assertTrue(warnings[0].contains("UnknownData"))
    }

    @Test
    fun cachePoliciesExplicitKeyMapperAndServiceLoaderDisabledRegressions() = runTest {
        var lazyInitCount = 0
        var fetchCount = 0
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
            add(fakeFetcherFactory<CustomData> { fetchCount++ })
        }

        // serviceLoaderEnabled(false) without user addKeyers has no lazy keyers.
        assertFalse(newLoader().components.hasLazyKeyers)

        // Explicit memoryCacheKey skips lazy keyers and keyStart/keyEnd.
        val explicitResult = loader.execute(
            request(CustomData("explicit")) { memoryCacheKey("my-explicit-key") },
        ) as SuccessResult
        assertEquals(MemoryCache.Key("my-explicit-key"), explicitResult.memoryCacheKey)
        assertEquals(0, lazyInitCount)
        assertTrue(events.isEmpty())

        // CachePolicy.DISABLED skips lazy keyers.
        val disabledResult = loader.execute(
            request(CustomData("disabled")) { memoryCachePolicy(CachePolicy.DISABLED) },
        ) as SuccessResult
        assertNull(disabledResult.memoryCacheKey)
        assertEquals(0, lazyInitCount)

        // CachePolicy.READ_ONLY resolves lazy key to read pre-populated cache, does not write on miss.
        val prePopulated = FakeImage(width = 42, height = 42)
        loader.memoryCache!![MemoryCache.Key("custom:ro-hit")] = MemoryCache.Value(prePopulated)
        val roHit = loader.execute(
            request(CustomData("ro-hit")) { memoryCachePolicy(CachePolicy.READ_ONLY) },
        ) as SuccessResult
        assertEquals(1, lazyInitCount)
        assertEquals(DataSource.MEMORY_CACHE, roHit.dataSource)
        assertEquals(prePopulated, roHit.image)

        val roMiss = loader.execute(
            request(CustomData("ro-miss")) { memoryCachePolicy(CachePolicy.READ_ONLY) },
        ) as SuccessResult
        assertNull(roMiss.memoryCacheKey)
        assertNull(loader.memoryCache!![MemoryCache.Key("custom:ro-miss")])

        // CachePolicy.WRITE_ONLY ignores pre-populated cache and overwrites with fresh result.
        loader.memoryCache!![MemoryCache.Key("custom:wo")] = MemoryCache.Value(prePopulated)
        val beforeWoFetch = fetchCount
        val woResult = loader.execute(
            request(CustomData("wo")) { memoryCachePolicy(CachePolicy.WRITE_ONLY) },
        ) as SuccessResult
        assertEquals(beforeWoFetch + 1, fetchCount)
        assertEquals(DataSource.MEMORY, woResult.dataSource)
        assertEquals(MemoryCache.Key("custom:wo"), woResult.memoryCacheKey)
        assertEquals(FakeImage(), loader.memoryCache!![MemoryCache.Key("custom:wo")]?.image)

        // Mapper converts SourceWrapper -> CustomData before lazy keyer runs.
        val mappedResult = loader.execute(
            request(SourceWrapper("mapped")) { memoryCacheKeyExtra("theme", "dark") },
        ) as SuccessResult
        assertEquals(
            MemoryCache.Key("custom:mapped", mapOf("theme" to "dark")),
            mappedResult.memoryCacheKey,
        )
    }
}
