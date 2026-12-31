package coil3.network

import coil3.ImageLoader
import coil3.PlatformContext
import coil3.Uri
import coil3.annotation.InternalCoilApi
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.network.internal.CACHE_CONTROL
import coil3.network.internal.CONTENT_TYPE
import coil3.network.internal.HTTP_RESPONSE_NOT_MODIFIED
import coil3.network.internal.MIME_TYPE_TEXT_PLAIN
import coil3.network.internal.abortQuietly
import coil3.network.internal.assertNotOnMainThread
import coil3.network.internal.closeQuietly
import coil3.network.internal.readBuffer
import coil3.network.internal.requireBody
import coil3.network.internal.singleParameterLazy
import coil3.request.Options
import coil3.util.MimeTypeMap
import okio.Buffer
import okio.FileSystem
import okio.IOException

/**
 * A [Fetcher] that fetches and caches images from the network.
 */
class NetworkFetcher(
    private val url: String,
    private val options: Options,
    private val networkClient: Lazy<NetworkClient>,
    private val diskCache: Lazy<DiskCache?>,
    private val cacheStrategy: Lazy<CacheStrategy>,
    private val connectivityChecker: Lazy<ConnectivityChecker>,
    private val concurrentRequestStrategy: Lazy<ConcurrentRequestStrategy>,
) : Fetcher {

    @Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
    constructor(
        url: String,
        options: Options,
        networkClient: Lazy<NetworkClient>,
        diskCache: Lazy<DiskCache?>,
        cacheStrategy: Lazy<CacheStrategy>,
        connectivityChecker: ConnectivityChecker,
    ) : this(
        url = url,
        options = options,
        networkClient = networkClient,
        diskCache = diskCache,
        cacheStrategy = cacheStrategy,
        connectivityChecker = lazyOf(connectivityChecker),
        concurrentRequestStrategy = lazyOf(ConcurrentRequestStrategy.UNCOORDINATED),
    )

    override suspend fun fetch(): FetchResult {
        return concurrentRequestStrategy.value.apply(diskCacheKey, ::doFetch)
    }

    private suspend fun doFetch(): FetchResult {
        var snapshot = readFromDiskCache()
        try {
            // Fast path: fetch the image from the disk cache without performing a network request.
            var readResult: CacheStrategy.ReadResult? = null
            var cacheResponse: NetworkResponse? = null
            if (snapshot != null) {
                // Always return files with empty metadata as it's likely they've been written
                // to the disk cache manually.
                if (fileSystem.metadata(snapshot.metadata).size == 0L) {
                    return SourceFetchResult(
                        source = snapshot.toImageSource(),
                        mimeType = getMimeType(url, null),
                        dataSource = DataSource.DISK,
                    )
                }

                // Return the image from the disk cache if the cache strategy agrees.
                cacheResponse = snapshot.toNetworkResponseOrNull()
                if (cacheResponse != null) {
                    readResult = cacheStrategy.value.read(cacheResponse, newRequest(), options)
                    if (readResult.response != null) {
                        // The snapshot supplies the image data. Release any extra body.
                        readResult.response.body?.closeQuietly()

                        // Only enforce the failure code check when the strategy opts to use the
                        // cached response. This lets cache-aware strategies (e.g. cache-control)
                        // issue a fresh request when a cached failure (e.g. 404) has expired.
                        throwIfFailureResponseCode(readResult.response)

                        return SourceFetchResult(
                            source = snapshot.toImageSource(),
                            mimeType = getMimeType(url, readResult.response.headers[CONTENT_TYPE]),
                            dataSource = DataSource.DISK,
                        )
                    }
                }
            }

            // Prevent executing requests on the main thread that could block due to a
            // networking operation.
            if (options.networkCachePolicy.readEnabled) {
                assertNotOnMainThread()
            }

            // Slow path: fetch the image from the network.
            val networkRequest = readResult?.request ?: newRequest()
            var fetchResult = networkClient.value.executeRequest(networkRequest) { networkResponse ->
                // Write the response to the disk cache then open a new snapshot.
                snapshot = writeToDiskCache(snapshot, cacheResponse, networkRequest, networkResponse)

                throwIfFailureResponseCode(networkResponse)

                if (snapshot != null) {
                    cacheResponse = snapshot!!.toNetworkResponseOrNull()
                    return@executeRequest SourceFetchResult(
                        source = snapshot!!.toImageSource(),
                        mimeType = getMimeType(url, cacheResponse?.headers?.get(CONTENT_TYPE)),
                        dataSource = DataSource.NETWORK,
                    )
                }

                // If we failed to read a new snapshot then read the response body if it's not empty.
                val responseBody = networkResponse.requireBody().readBuffer()
                if (responseBody.size > 0) {
                    return@executeRequest SourceFetchResult(
                        source = responseBody.toImageSource(),
                        mimeType = getMimeType(url, networkResponse.headers[CONTENT_TYPE]),
                        dataSource = DataSource.NETWORK,
                    )
                }

                return@executeRequest null
            }

            // Fallback: if the response body is empty, execute a new network request without the
            // cache headers.
            if (fetchResult == null) {
                fetchResult = networkClient.value.executeRequest(newRequest()) { response ->
                    throwIfFailureResponseCode(response)
                    SourceFetchResult(
                        source = response.requireBody().toImageSource(),
                        mimeType = getMimeType(url, response.headers[CONTENT_TYPE]),
                        dataSource = DataSource.NETWORK,
                    )
                }
            }

            return fetchResult
        } catch (e: Throwable) {
            snapshot?.closeQuietly()
            throw e
        }
    }

    private fun throwIfFailureResponseCode(networkResponse: NetworkResponse) {
        // Throw if the network response returns a non-200 (or 304) response.
        if (networkResponse.code !in 200 until 300 &&
            networkResponse.code != HTTP_RESPONSE_NOT_MODIFIED
        ) {
            throw HttpException(networkResponse)
        }
    }

    private fun readFromDiskCache(): DiskCache.Snapshot? {
        if (options.diskCachePolicy.readEnabled) {
            return diskCache.value?.openSnapshot(diskCacheKey)
        } else {
            return null
        }
    }

    private suspend fun writeToDiskCache(
        snapshot: DiskCache.Snapshot?,
        cacheResponse: NetworkResponse?,
        networkRequest: NetworkRequest,
        networkResponse: NetworkResponse,
    ): DiskCache.Snapshot? {
        // Short circuit if we're not allowed to cache this response.
        if (!options.diskCachePolicy.writeEnabled) {
            snapshot?.closeQuietly()
            return null
        }

        val writeResult = cacheStrategy.value.write(cacheResponse, networkRequest, networkResponse, options)
        val modifiedNetworkResponse = writeResult.response
        if (modifiedNetworkResponse == null) {
            snapshot?.closeQuietly()
            return null
        }

        val body = modifiedNetworkResponse.body
        var editor: DiskCache.Editor? = null
        try {
            try {
                editor = if (snapshot != null) {
                    snapshot.closeAndOpenEditor()
                } else {
                    diskCache.value?.openEditor(diskCacheKey)
                } ?: return null

                fileSystem.write(editor.metadata) {
                    CacheNetworkResponse.writeTo(modifiedNetworkResponse, this)
                }
                body?.writeTo(fileSystem, editor.data)
            } finally {
                // The network client only owns the original response body.
                if (body !== networkResponse.body) body?.closeQuietly()
            }
            return editor.commitAndOpenSnapshot()
        } catch (e: Throwable) {
            editor?.abortQuietly()
            networkResponse.body?.closeQuietly()
            throw e
        }
    }

    private fun newRequest(): NetworkRequest {
        val headers = options.httpHeaders.newBuilder()
        val diskRead = options.diskCachePolicy.readEnabled
        val networkRead = options.networkCachePolicy.readEnabled && connectivityChecker.value.isOnline()
        when {
            !networkRead && diskRead -> {
                headers[CACHE_CONTROL] = "only-if-cached, max-stale=2147483647"
            }
            networkRead && !diskRead -> if (options.diskCachePolicy.writeEnabled) {
                headers[CACHE_CONTROL] = "no-cache"
            } else {
                headers[CACHE_CONTROL] = "no-cache, no-store"
            }
            !networkRead && !diskRead -> {
                // This causes the request to fail with a 504 Unsatisfiable Request.
                headers[CACHE_CONTROL] = "no-cache, only-if-cached"
            }
        }

        return NetworkRequest(
            url = url,
            method = options.httpMethod,
            headers = headers.build(),
            body = options.httpBody,
            extras = options.extras,
        )
    }

    /**
     * Parse the response's `content-type` header.
     *
     * "text/plain" is often used as a default/fallback MIME type.
     * Attempt to guess a better MIME type from the file extension.
     */
    @InternalCoilApi
    fun getMimeType(url: String, contentType: String?): String? {
        if (contentType == null || contentType.startsWith(MIME_TYPE_TEXT_PLAIN)) {
            MimeTypeMap.getMimeTypeFromUrl(url)?.let { return it }
        }
        return contentType?.substringBefore(';')
    }

    private fun DiskCache.Snapshot.toNetworkResponseOrNull(): NetworkResponse? {
        try {
            return fileSystem.read(metadata) {
                CacheNetworkResponse.readFrom(this)
            }
        } catch (_: IOException) {
            // If we can't parse the metadata, ignore this entry.
            return null
        }
    }

    private fun DiskCache.Snapshot.toImageSource(): ImageSource {
        return ImageSource(
            file = data,
            fileSystem = fileSystem,
            diskCacheKey = diskCacheKey,
            closeable = this,
        )
    }

    private suspend fun NetworkResponseBody.toImageSource(): ImageSource {
        val buffer = Buffer()
        writeTo(buffer)
        return buffer.toImageSource()
    }

    private fun Buffer.toImageSource(): ImageSource {
        return ImageSource(
            source = this,
            fileSystem = fileSystem,
        )
    }

    private val diskCacheKey: String
        get() = options.diskCacheKey ?: url

    private val fileSystem: FileSystem
        get() = diskCache.value?.fileSystem ?: options.fileSystem

    class Factory(
        networkClient: () -> NetworkClient,
        cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT },
        connectivityChecker: (PlatformContext) -> ConnectivityChecker = ::ConnectivityChecker,
        concurrentRequestStrategy: () -> ConcurrentRequestStrategy = { ConcurrentRequestStrategy.UNCOORDINATED },
    ) : Fetcher.Factory<Uri> {

        @Deprecated("Kept for binary compatibility.", level = DeprecationLevel.HIDDEN)
        constructor(
            networkClient: () -> NetworkClient,
            cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT },
            connectivityChecker: (PlatformContext) -> ConnectivityChecker = ::ConnectivityChecker,
        ) : this(
            networkClient = networkClient,
            cacheStrategy = cacheStrategy,
            connectivityChecker = connectivityChecker,
            concurrentRequestStrategy = { ConcurrentRequestStrategy.UNCOORDINATED },
        )

        private val networkClientLazy = lazy(networkClient)
        private val cacheStrategyLazy = lazy(cacheStrategy)
        private val connectivityCheckerLazy = singleParameterLazy(connectivityChecker)
        private val concurrentRequestStrategyLazy = lazy(concurrentRequestStrategy)

        override fun create(
            data: Uri,
            options: Options,
            imageLoader: ImageLoader,
        ): Fetcher? {
            if (!isApplicable(data)) return null
            return NetworkFetcher(
                url = data.toString(),
                options = options,
                networkClient = networkClientLazy,
                diskCache = lazy { imageLoader.diskCache },
                cacheStrategy = cacheStrategyLazy,
                connectivityChecker = lazyOf(connectivityCheckerLazy.get(options.context)),
                concurrentRequestStrategy = concurrentRequestStrategyLazy,
            )
        }

        private fun isApplicable(data: Uri): Boolean {
            return data.scheme == "http" || data.scheme == "https"
        }
    }
}
