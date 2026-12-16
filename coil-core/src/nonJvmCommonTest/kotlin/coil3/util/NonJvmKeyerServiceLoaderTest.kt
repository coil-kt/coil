package coil3.util

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.serviceLoaderEnabled
import coil3.test.utils.FakeImage
import coil3.test.utils.context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

private data class NonJvmServiceLoadedKeyData(val id: String)
private data class NonJvmPriorityKeyData(val id: String)

private object NonJvmTestKeyers {
    private var registered = false

    fun ensureRegistered() {
        if (registered) return
        registered = true
        ServiceLoaderComponentRegistry.register(
            object : KeyerServiceLoaderTarget<NonJvmServiceLoadedKeyData> {
                override fun keyer() = Keyer { data: NonJvmServiceLoadedKeyData, _ ->
                    "nonjvm:${data.id}"
                }
                override fun type() = NonJvmServiceLoadedKeyData::class
            },
        )
        ServiceLoaderComponentRegistry.register(
            object : KeyerServiceLoaderTarget<NonJvmPriorityKeyData> {
                override fun keyer() = Keyer { data: NonJvmPriorityKeyData, _ ->
                    "low:${data.id}"
                }
                override fun type() = NonJvmPriorityKeyData::class
                override fun priority() = 1
            },
        )
        ServiceLoaderComponentRegistry.register(
            object : KeyerServiceLoaderTarget<NonJvmPriorityKeyData> {
                override fun keyer() = Keyer { data: NonJvmPriorityKeyData, _ ->
                    "high:${data.id}"
                }
                override fun type() = NonJvmPriorityKeyData::class
                override fun priority() = 10
            },
        )
        ServiceLoaderComponentRegistry.register(
            object : KeyerServiceLoaderTarget<NonJvmServiceLoadedKeyData> {
                override fun keyer(): Keyer<NonJvmServiceLoadedKeyData>? = null
                override fun type() = NonJvmServiceLoadedKeyData::class
            },
        )
        ServiceLoaderComponentRegistry.register(
            object : KeyerServiceLoaderTarget<NonJvmServiceLoadedKeyData> {
                override fun keyer() = Keyer { data: NonJvmServiceLoadedKeyData, _ ->
                    "ignored:${data.id}"
                }
                override fun type() = null
            },
        )
    }
}

class NonJvmKeyerServiceLoaderTest {

    @Test
    fun nonJvmRegisterDiscoversKeyersRespectsPriorityAndSkipsNulls() = runTest {
        NonJvmTestKeyers.ensureRegistered()
        var fetchCount = 0
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .components {
                add(
                    Fetcher.Factory<Any> { _, _, _ ->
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
                .data(NonJvmServiceLoadedKeyData("1"))
                .build(),
        )
        assertIs<SuccessResult>(first)
        assertEquals(MemoryCache.Key("nonjvm:1"), first.memoryCacheKey)
        assertEquals(1, fetchCount)

        val second = imageLoader.execute(
            ImageRequest.Builder(context)
                .data(NonJvmServiceLoadedKeyData("1"))
                .build(),
        )
        assertIs<SuccessResult>(second)
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(1, fetchCount)

        val priority = imageLoader.execute(
            ImageRequest.Builder(context)
                .data(NonJvmPriorityKeyData("p"))
                .build(),
        )
        assertIs<SuccessResult>(priority)
        assertEquals(MemoryCache.Key("high:p"), priority.memoryCacheKey)
    }

    @Test
    fun nonJvmServiceLoaderEnabledFalseDisablesRegisteredKeyers() = runTest {
        NonJvmTestKeyers.ensureRegistered()
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .serviceLoaderEnabled(false)
            .components {
                add(
                    Fetcher.Factory<NonJvmServiceLoadedKeyData> { _, _, _ ->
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

        val result = imageLoader.execute(
            ImageRequest.Builder(context)
                .data(NonJvmServiceLoadedKeyData("disabled"))
                .build(),
        )
        assertIs<SuccessResult>(result)
        assertNull(result.memoryCacheKey)
        assertTrue(ServiceLoaderComponentRegistry.keyers.isNotEmpty())
        assertFalse(imageLoader.components.keyers.any { it.second == NonJvmServiceLoadedKeyData::class })
    }
}
