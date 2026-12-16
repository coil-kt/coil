package coil3

import coil3.decode.DataSource
import coil3.fetch.FetchResult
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

    @Test
    fun uriKeyerHitAndMissDoNotInitializeLazyKeyers() = runTest {
        var lazyInitCount = 0
        var fetchCount = 0
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .components {
                addKeyers {
                    lazyInitCount++
                    listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
                }
                add(
                    Fetcher.Factory<Uri> { _, _, _ ->
                        Fetcher {
                            fetchCount++
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.NETWORK,
                            )
                        }
                    },
                )
            }
            .build()

        val first = imageLoader.execute(
            ImageRequest.Builder(context)
                .data("https://example.com/image.png")
                .build(),
        )
        assertIs<SuccessResult>(first)
        assertEquals(DataSource.NETWORK, first.dataSource)
        assertEquals(1, fetchCount)
        assertEquals(0, lazyInitCount)

        val second = imageLoader.execute(
            ImageRequest.Builder(context)
                .data("https://example.com/image.png")
                .build(),
        )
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

        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .fetcherCoroutineContext(trackingDispatcher)
            .eventListener(
                object : EventListener() {
                    override fun keyEnd(request: ImageRequest, output: String?) {
                        keyEndInsideFetcherDispatcher = insideFetcherDispatcher
                    }
                },
            )
            .components {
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
                add(
                    Fetcher.Factory<CustomData> { _, _, _ ->
                        Fetcher {
                            fetchCount++
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        val first = imageLoader.execute(
            ImageRequest.Builder(context)
                .data(CustomData("1"))
                .build(),
        )
        assertIs<SuccessResult>(first)
        assertEquals(DataSource.MEMORY, first.dataSource)
        assertEquals(MemoryCache.Key("custom:1"), first.memoryCacheKey)
        assertEquals(1, lazyInitCount)
        assertTrue(initializedInsideFetcherDispatcher)
        assertFalse(keyerInsideFetcherDispatcher)
        assertFalse(keyEndInsideFetcherDispatcher)
        assertEquals(1, fetchCount)
        assertTrue(fetcherDispatchCount > 0)

        fetcherDispatchCount = 0
        val second = imageLoader.execute(
            ImageRequest.Builder(context)
                .data(CustomData("1"))
                .build(),
        )
        assertIs<SuccessResult>(second)
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(MemoryCache.Key("custom:1"), second.memoryCacheKey)
        assertEquals(1, lazyInitCount)
        assertEquals(1, fetchCount)
        assertEquals(0, fetcherDispatchCount)
    }

    @Test
    fun deterministicToctouInterleavingStillResolvesLazyKey() = runTest {
        var lazyInitCount = 0
        var fetchCountA = 0
        var pendingBlockA: Runnable? = null

        val gatedDispatcherA = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                check(pendingBlockA == null)
                pendingBlockA = block
            }
        }

        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .fetcherCoroutineContext(Dispatchers.Unconfined)
            .components {
                addKeyers {
                    lazyInitCount++
                    listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
                }
                add(
                    Fetcher.Factory<CustomData> { data, _, _ ->
                        Fetcher {
                            if (data.id == "shared") {
                                fetchCountA++
                            }
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        // Request A executes Phase 1 (eager keyers) while lazyKeyers is uninitialized,
        // then suspends at withContext(gatedDispatcherA) for resolveLazyKeyers().
        var resultA: SuccessResult? = null
        val jobA = launch(Dispatchers.Unconfined) {
            resultA = imageLoader.execute(
                ImageRequest.Builder(context)
                    .data(CustomData("shared"))
                    .fetcherCoroutineContext(gatedDispatcherA)
                    .build(),
            ) as SuccessResult
        }

        assertEquals(0, lazyInitCount)
        val blockA = assertNotNull(pendingBlockA)

        // Request B initializes lazyKeyers and populates cache for "shared" before A resumes.
        fetchCountA = 0
        val resultB = imageLoader.execute(
            ImageRequest.Builder(context)
                .data(CustomData("shared"))
                .build(),
        ) as SuccessResult
        assertEquals(1, lazyInitCount)
        assertEquals(1, fetchCountA)
        assertEquals(MemoryCache.Key("custom:shared"), resultB.memoryCacheKey)

        // Resume Request A: even though lazyKeyers is now initialized globally,
        // Request A must still run resolveLazyCacheKey and hit Request B's cached value.
        blockA.run()
        jobA.join()

        assertEquals(1, lazyInitCount)
        assertEquals(1, fetchCountA)
        assertEquals(DataSource.MEMORY_CACHE, resultA?.dataSource)
        assertEquals(MemoryCache.Key("custom:shared"), resultA?.memoryCacheKey)

        // Verify TOCTOU miss path: Request C pauses uninitialized, D initializes, C misses and writes key.
        var lazyInitCount2 = 0
        var fetchCountC = 0
        var pendingBlockC: Runnable? = null
        var gatedFirstDispatch = false
        val gatedDispatcherC = object : CoroutineDispatcher() {
            override fun dispatch(context: CoroutineContext, block: Runnable) {
                if (!gatedFirstDispatch) {
                    gatedFirstDispatch = true
                    pendingBlockC = block
                } else {
                    block.run()
                }
            }
        }
        val loader2 = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .fetcherCoroutineContext(Dispatchers.Unconfined)
            .components {
                addKeyers {
                    lazyInitCount2++
                    listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
                }
                add(
                    Fetcher.Factory<CustomData> { data, _, _ ->
                        Fetcher {
                            if (data.id == "c") fetchCountC++
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        var resultC: SuccessResult? = null
        val jobC = launch(Dispatchers.Unconfined) {
            resultC = loader2.execute(
                ImageRequest.Builder(context)
                    .data(CustomData("c"))
                    .fetcherCoroutineContext(gatedDispatcherC)
                    .build(),
            ) as SuccessResult
        }
        assertEquals(0, lazyInitCount2)
        val blockC = assertNotNull(pendingBlockC)

        loader2.execute(
            ImageRequest.Builder(context)
                .data(CustomData("d"))
                .build(),
        )
        assertEquals(1, lazyInitCount2)

        blockC.run()
        jobC.join()

        assertEquals(1, lazyInitCount2)
        assertEquals(1, fetchCountC)
        assertEquals(MemoryCache.Key("custom:c"), resultC?.memoryCacheKey)
        assertEquals(FakeImage(), loader2.memoryCache?.get(MemoryCache.Key("custom:c"))?.image)
    }

    @Test
    fun concurrentFirstRequestsInitializeLazyKeyersOnce() = runTest {
        var lazyInitCount = 0
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .fetcherCoroutineContext(Dispatchers.Default)
            .components {
                addKeyers {
                    lazyInitCount++
                    listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
                }
                add(
                    Fetcher.Factory<CustomData> { _, _, _ ->
                        Fetcher {
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        val results = (0 until 16).map { index ->
            async(Dispatchers.Default) {
                imageLoader.execute(
                    ImageRequest.Builder(context)
                        .data(CustomData("item-$index"))
                        .build(),
                ) as SuccessResult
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

        val registry = ComponentRegistry.Builder()
            .add(eagerKeyer)
            .addKeyers {
                lazyInitCount++
                listOf(lazyKeyer to CustomData::class)
            }
            .build()

        // Matching an eager keyer via public key() must not initialize lazyKeyers.
        assertEquals("eager:hello", registry.key("hello", options))
        assertEquals(0, lazyInitCount)

        // Unmatched data triggers lazyKeyers.
        assertEquals("lazy:world", registry.key(CustomData("world"), options))
        assertEquals(1, lazyInitCount)

        // Accessing public keyers returns combined list and caches it.
        val keyersFirst = registry.keyers
        val keyersSecond = registry.keyers
        assertSame(keyersFirst, keyersSecond)
        assertEquals(2, keyersFirst.size)
        assertSame(eagerKeyer, keyersFirst[0].first)
        assertSame(lazyKeyer, keyersFirst[1].first)
    }

    @Test
    fun coldPublicKeyersGetterInitializesOnceAndCachesResult() {
        var lazyInitCount = 0
        val eagerKeyer = Keyer { data: String, _ -> "eager:$data" }
        val lazyKeyer = Keyer { data: CustomData, _ -> "lazy:${data.id}" }

        val registry = ComponentRegistry.Builder()
            .add(eagerKeyer)
            .addKeyers {
                lazyInitCount++
                listOf(lazyKeyer to CustomData::class)
            }
            .build()

        assertEquals(0, lazyInitCount)
        val first = registry.keyers
        val second = registry.keyers
        assertEquals(1, lazyInitCount)
        assertSame(first, second)
        assertEquals(2, first.size)
        assertSame(eagerKeyer, first[0].first)
        assertSame(lazyKeyer, first[1].first)
    }

    @Test
    fun emptyLazyKeyersListDoesNotReinitialize() = runTest {
        var lazyInitCount = 0
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .components {
                addKeyers {
                    lazyInitCount++
                    emptyList()
                }
                add(
                    Fetcher.Factory<UnknownData> { _, _, _ ->
                        Fetcher {
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        repeat(3) { index ->
            val result = imageLoader.execute(
                ImageRequest.Builder(context)
                    .data(UnknownData("$index"))
                    .build(),
            ) as SuccessResult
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
                if (level == Logger.Level.Warn && message != null) {
                    warnings += message
                }
            }
        }

        val eventListener = object : EventListener() {
            override fun keyStart(request: ImageRequest, input: Any) {
                events += "keyStart"
            }

            override fun keyEnd(request: ImageRequest, output: String?) {
                events += "keyEnd:$output"
            }
        }

        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .logger(logger)
            .eventListener(eventListener)
            .components {
                add(
                    Keyer { data: NullableData, _ ->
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
                add(
                    Fetcher.Factory<Any> { _, _, _ ->
                        Fetcher {
                            ImageFetchResult(
                                image = FakeImage(),
                                isSampled = false,
                                dataSource = DataSource.MEMORY,
                            )
                        }
                    },
                )
            }
            .build()

        // 1. Eager returns null, lazy returns key: keyStart -> eager -> lazy -> keyEnd, no warning.
        imageLoader.execute(ImageRequest.Builder(context).data(CustomData("1")).build())
        assertEquals(listOf("keyStart", "eagerCustom", "lazyCustom", "keyEnd:custom:1"), events)
        assertEquals(1, eagerCalls)
        assertEquals(1, lazyCalls)
        assertTrue(warnings.isEmpty())

        // 2. Subsequent cache hit runs synchronously with same event order.
        events.clear()
        val hit = imageLoader.execute(ImageRequest.Builder(context).data(CustomData("1")).build())
        assertIs<SuccessResult>(hit)
        assertEquals(DataSource.MEMORY_CACHE, hit.dataSource)
        assertEquals(listOf("keyStart", "eagerCustom", "lazyCustom", "keyEnd:custom:1"), events)
        assertTrue(warnings.isEmpty())

        // 3. Eager keyer exists for NullableData and returns null: must NOT log missing-keyer Warn.
        events.clear()
        imageLoader.execute(ImageRequest.Builder(context).data(NullableData("n")).build())
        assertEquals(listOf("keyStart", "eagerNullable", "keyEnd:null"), events)
        assertTrue(warnings.isEmpty())

        // 4. Neither eager nor lazy has keyer for UnknownData: logs Warn once.
        events.clear()
        imageLoader.execute(ImageRequest.Builder(context).data(UnknownData("u")).build())
        assertEquals(listOf("keyStart", "keyEnd:null"), events)
        assertEquals(1, warnings.size)
        assertTrue(warnings[0].contains("UnknownData"))
    }

    @Test
    fun cachePoliciesExplicitKeyMapperAndServiceLoaderDisabledRegressions() = runTest {
        var lazyInitCount = 0
        var fetchCount = 0
        val events = mutableListOf<String>()

        fun newLoader(serviceLoaderEnabled: Boolean = false): RealImageLoader {
            return ImageLoader.Builder(context)
                .diskCache(null)
                .serviceLoaderEnabled(serviceLoaderEnabled)
                .eventListener(
                    object : EventListener() {
                        override fun keyStart(request: ImageRequest, input: Any) {
                            events += "keyStart"
                        }

                        override fun keyEnd(request: ImageRequest, output: String?) {
                            events += "keyEnd:$output"
                        }
                    },
                )
                .components {
                    add(Mapper { source: SourceWrapper, _ -> CustomData(source.id) })
                    addKeyers {
                        lazyInitCount++
                        listOf(Keyer { data: CustomData, _ -> "custom:${data.id}" } to CustomData::class)
                    }
                    add(
                        Fetcher.Factory<CustomData> { _, _, _ ->
                            Fetcher {
                                fetchCount++
                                ImageFetchResult(
                                    image = FakeImage(),
                                    isSampled = false,
                                    dataSource = DataSource.MEMORY,
                                )
                            }
                        },
                    )
                }
                .build() as RealImageLoader
        }

        // serviceLoaderEnabled(false) without user addKeyers has no lazy keyers.
        val disabledLoader = ImageLoader.Builder(context)
            .serviceLoaderEnabled(false)
            .build() as RealImageLoader
        assertFalse(disabledLoader.components.hasLazyKeyers)

        // Explicit memoryCacheKey skips lazy keyers and keyStart/keyEnd.
        val loader1 = newLoader()
        val explicitResult = loader1.execute(
            ImageRequest.Builder(context)
                .data(CustomData("explicit"))
                .memoryCacheKey("my-explicit-key")
                .build(),
        ) as SuccessResult
        assertEquals(MemoryCache.Key("my-explicit-key"), explicitResult.memoryCacheKey)
        assertEquals(0, lazyInitCount)
        assertTrue(events.isEmpty())

        // CachePolicy.DISABLED skips lazy keyers.
        val disabledCacheResult = loader1.execute(
            ImageRequest.Builder(context)
                .data(CustomData("disabled"))
                .memoryCachePolicy(CachePolicy.DISABLED)
                .build(),
        ) as SuccessResult
        assertNull(disabledCacheResult.memoryCacheKey)
        assertEquals(0, lazyInitCount)

        // CachePolicy.READ_ONLY resolves lazy key to read pre-populated cache, does not write on miss.
        val prePopulated = FakeImage(width = 42, height = 42)
        loader1.memoryCache!![MemoryCache.Key("custom:ro-hit")] = MemoryCache.Value(prePopulated)
        val roHit = loader1.execute(
            ImageRequest.Builder(context)
                .data(CustomData("ro-hit"))
                .memoryCachePolicy(CachePolicy.READ_ONLY)
                .build(),
        ) as SuccessResult
        assertEquals(1, lazyInitCount)
        assertEquals(DataSource.MEMORY_CACHE, roHit.dataSource)
        assertEquals(prePopulated, roHit.image)

        val roMiss = loader1.execute(
            ImageRequest.Builder(context)
                .data(CustomData("ro-miss"))
                .memoryCachePolicy(CachePolicy.READ_ONLY)
                .build(),
        ) as SuccessResult
        assertNull(roMiss.memoryCacheKey)
        assertNull(loader1.memoryCache!![MemoryCache.Key("custom:ro-miss")])

        // CachePolicy.WRITE_ONLY ignores pre-populated cache and overwrites with fresh result.
        loader1.memoryCache!![MemoryCache.Key("custom:wo")] = MemoryCache.Value(prePopulated)
        val beforeWoFetch = fetchCount
        val woResult = loader1.execute(
            ImageRequest.Builder(context)
                .data(CustomData("wo"))
                .memoryCachePolicy(CachePolicy.WRITE_ONLY)
                .build(),
        ) as SuccessResult
        assertEquals(beforeWoFetch + 1, fetchCount)
        assertEquals(DataSource.MEMORY, woResult.dataSource)
        assertEquals(MemoryCache.Key("custom:wo"), woResult.memoryCacheKey)
        assertEquals(FakeImage(), loader1.memoryCache!![MemoryCache.Key("custom:wo")]?.image)

        // Mapper converts SourceWrapper -> CustomData before lazy keyer runs.
        val mappedResult = loader1.execute(
            ImageRequest.Builder(context)
                .data(SourceWrapper("mapped"))
                .memoryCacheKeyExtra("theme", "dark")
                .build(),
        ) as SuccessResult
        assertEquals(
            MemoryCache.Key("custom:mapped", mapOf("theme" to "dark")),
            mappedResult.memoryCacheKey,
        )
    }
}
