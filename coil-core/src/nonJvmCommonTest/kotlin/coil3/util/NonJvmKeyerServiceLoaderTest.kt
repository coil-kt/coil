package coil3.util

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.test.utils.FakeImage
import coil3.test.utils.context
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.test.runTest

private data class NonJvmServiceLoadedKeyData(val id: String)

// Private marker type + idempotent guard isolate this test from the process-wide registry.
private object NonJvmTestKeyerRegistrar {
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
    }
}

class NonJvmKeyerServiceLoaderTest {

    @Test
    fun nonJvmRegisterDiscoversKeyerAndCaches() = runTest {
        NonJvmTestKeyerRegistrar.ensureRegistered()
        var fetchCount = 0
        val imageLoader = ImageLoader.Builder(context)
            .diskCache(null)
            .components {
                add(
                    Fetcher.Factory<NonJvmServiceLoadedKeyData> { _, _, _ ->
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
            ImageRequest.Builder(context).data(NonJvmServiceLoadedKeyData("1")).build(),
        )
        assertIs<SuccessResult>(first)
        assertEquals(MemoryCache.Key("nonjvm:1"), first.memoryCacheKey)
        assertEquals(1, fetchCount)

        val second = imageLoader.execute(
            ImageRequest.Builder(context).data(NonJvmServiceLoadedKeyData("1")).build(),
        )
        assertIs<SuccessResult>(second)
        assertEquals(DataSource.MEMORY_CACHE, second.dataSource)
        assertEquals(1, fetchCount)
    }
}
