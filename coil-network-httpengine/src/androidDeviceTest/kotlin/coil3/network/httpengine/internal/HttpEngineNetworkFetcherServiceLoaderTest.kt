package coil3.network.httpengine.internal

import coil3.network.httpengine.isHttpEngineAvailable
import coil3.util.CoilUtils
import coil3.util.ServiceLoaderComponentRegistry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class HttpEngineNetworkFetcherServiceLoaderTest {

    @Test
    fun serviceLoaderFindsFetcher() {
        val target = ServiceLoaderComponentRegistry.fetchers
            .filterIsInstance<HttpEngineNetworkFetcherServiceLoaderTarget>()
            .singleOrNull()
        assertNotNull(target)
        assertEquals(CoilUtils.isHttpEngineAvailable(), target.factory() != null)
    }
}
