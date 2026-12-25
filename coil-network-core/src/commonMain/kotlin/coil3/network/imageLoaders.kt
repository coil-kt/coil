package coil3.network

import coil3.Extras
import coil3.ImageLoader
import coil3.getOrDefault

/**
 * If true (the default), [NetworkFetcher] fails with HTTP 504 when network reads are disabled
 * and Coil's disk cache can't satisfy the request.
 *
 * Set this to false to let the [NetworkClient] serve requests from its own cache. Only do this
 * if the client honors `Cache-Control: only-if-cached` or it may access the network.
 */
fun ImageLoader.Builder.enforceCacheDisabledInNetworkFetcher(enable: Boolean) = apply {
    extras[enforceCacheDisabledInNetworkFetcherKey] = enable
}

internal val ImageLoader.enforceCacheDisabledInNetworkFetcher: Boolean
    get() = defaults.extras.getOrDefault(enforceCacheDisabledInNetworkFetcherKey)

private val enforceCacheDisabledInNetworkFetcherKey = Extras.Key(default = true)
