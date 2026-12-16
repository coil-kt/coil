package coil3.util

import coil3.annotation.InternalCoilApi
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized

@InternalCoilApi
actual object ServiceLoaderComponentRegistry {

    private val lock = SynchronizedObject()
    private val _fetchers = mutableListOf<FetcherServiceLoaderTarget<*>>()
    private val _decoders = mutableListOf<DecoderServiceLoaderTarget>()
    private val _keyers = mutableListOf<KeyerServiceLoaderTarget<*>>()

    actual val fetchers: List<FetcherServiceLoaderTarget<*>>
        get() = synchronized(lock) { _fetchers.toImmutableList() }

    actual val decoders: List<DecoderServiceLoaderTarget>
        get() = synchronized(lock) { _decoders.toImmutableList() }

    actual val keyers: List<KeyerServiceLoaderTarget<*>>
        get() = synchronized(lock) { _keyers.toImmutableList() }

    actual fun register(fetcher: FetcherServiceLoaderTarget<*>) = synchronized(lock) {
        _fetchers += fetcher
    }

    actual fun register(decoder: DecoderServiceLoaderTarget) = synchronized(lock) {
        _decoders += decoder
    }

    actual fun register(keyer: KeyerServiceLoaderTarget<*>) = synchronized(lock) {
        _keyers += keyer
    }
}
