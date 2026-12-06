package sample.common

import coil3.ComponentRegistry
import coil3.network.httpengine.HttpEngineNetworkFetcherFactory
import coil3.network.httpengine.isHttpEngineAvailable
import coil3.util.CoilUtils

internal actual fun ComponentRegistry.Builder.addPlatformComponents() {
    if (CoilUtils.isHttpEngineAvailable()) {
        add(HttpEngineNetworkFetcherFactory())
    }
}
