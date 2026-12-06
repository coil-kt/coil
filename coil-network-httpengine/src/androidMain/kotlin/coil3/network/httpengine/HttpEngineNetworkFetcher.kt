@file:JvmName("HttpEngineNetworkFetcher")

package coil3.network.httpengine

import android.content.Context
import android.net.http.HttpEngine
import android.os.Build.VERSION.SDK_INT
import android.os.Build.VERSION_CODES
import android.os.ext.SdkExtensions
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresExtension
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.Uri
import coil3.fetch.Fetcher
import coil3.network.CacheStrategy
import coil3.network.ConcurrentRequestStrategy
import coil3.network.ConnectivityChecker
import coil3.network.NetworkClient
import coil3.network.NetworkFetcher
import coil3.network.httpengine.internal.HttpEngineNetworkClient
import coil3.network.internal.singleParameterLazy
import coil3.request.Options
import coil3.util.CoilUtils
import java.util.concurrent.Executor
import kotlin.time.Clock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

@JvmName("factory")
@RequiresExtension(extension = 31, version = 7)
fun HttpEngineNetworkFetcherFactory(
    executor: Executor = Dispatchers.IO.asExecutor(),
    clock: Clock = Clock.System,
    redirectPolicy: HttpEngineRedirectPolicy = HttpEngineRedirectPolicy.DEFAULT,
): Fetcher.Factory<Uri> {
    return HttpEngineNetworkFetcherFactory(
        executor = executor,
        clock = clock,
        redirectPolicy = redirectPolicy,
        cacheStrategy = { CacheStrategy.DEFAULT },
    )
}

@JvmName("factory")
@RequiresExtension(extension = 31, version = 7)
fun HttpEngineNetworkFetcherFactory(
    executor: Executor = Dispatchers.IO.asExecutor(),
    clock: Clock = Clock.System,
    redirectPolicy: HttpEngineRedirectPolicy = HttpEngineRedirectPolicy.DEFAULT,
    cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT },
    connectivityChecker: (PlatformContext) -> ConnectivityChecker = ::ConnectivityChecker,
    concurrentRequestStrategy: () -> ConcurrentRequestStrategy = {
        ConcurrentRequestStrategy.UNCOORDINATED
    },
): Fetcher.Factory<Uri> {
    return HttpEngineFetcherFactory(
        executor = executor,
        clock = clock,
        redirectPolicy = redirectPolicy,
        cacheStrategy = cacheStrategy,
        connectivityChecker = connectivityChecker,
        concurrentRequestStrategy = concurrentRequestStrategy,
    )
}

@JvmName("factory")
@RequiresExtension(extension = 31, version = 7)
fun HttpEngineNetworkFetcherFactory(
    httpEngine: HttpEngine,
    executor: Executor = Dispatchers.IO.asExecutor(),
    clock: Clock = Clock.System,
    redirectPolicy: HttpEngineRedirectPolicy = HttpEngineRedirectPolicy.DEFAULT,
): Fetcher.Factory<Uri> {
    return HttpEngineNetworkFetcherFactory(
        httpEngine = httpEngine,
        executor = executor,
        clock = clock,
        redirectPolicy = redirectPolicy,
        cacheStrategy = { CacheStrategy.DEFAULT },
    )
}

@JvmName("factory")
@RequiresExtension(extension = 31, version = 7)
fun HttpEngineNetworkFetcherFactory(
    httpEngine: HttpEngine,
    executor: Executor = Dispatchers.IO.asExecutor(),
    clock: Clock = Clock.System,
    redirectPolicy: HttpEngineRedirectPolicy = HttpEngineRedirectPolicy.DEFAULT,
    cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT },
    connectivityChecker: (PlatformContext) -> ConnectivityChecker = ::ConnectivityChecker,
    concurrentRequestStrategy: () -> ConcurrentRequestStrategy = {
        ConcurrentRequestStrategy.UNCOORDINATED
    },
): Fetcher.Factory<Uri> {
    return NetworkFetcher.Factory(
        networkClient = { HttpEngineNetworkClient(httpEngine, executor, clock, redirectPolicy) },
        cacheStrategy = cacheStrategy,
        connectivityChecker = connectivityChecker,
        concurrentRequestStrategy = concurrentRequestStrategy,
    )
}

@RequiresExtension(extension = 31, version = 7)
fun HttpEngine.asNetworkClient(
    executor: Executor = Dispatchers.IO.asExecutor(),
    clock: Clock = Clock.System,
    redirectPolicy: HttpEngineRedirectPolicy = HttpEngineRedirectPolicy.DEFAULT,
): NetworkClient {
    return HttpEngineNetworkClient(this, executor, clock, redirectPolicy)
}

@ChecksSdkIntAtLeast(api = 7, extension = 31)
fun CoilUtils.isHttpEngineAvailable(): Boolean {
    return SDK_INT >= 34 ||
        (SDK_INT >= 31 && SdkExtensions.getExtensionVersion(VERSION_CODES.S) >= 7)
}

@RequiresExtension(extension = 31, version = 7)
private class HttpEngineFetcherFactory(
    executor: Executor = Dispatchers.IO.asExecutor(),
    clock: Clock = Clock.System,
    redirectPolicy: HttpEngineRedirectPolicy = HttpEngineRedirectPolicy.DEFAULT,
    cacheStrategy: () -> CacheStrategy = { CacheStrategy.DEFAULT },
    connectivityChecker: (PlatformContext) -> ConnectivityChecker = ::ConnectivityChecker,
    concurrentRequestStrategy: () -> ConcurrentRequestStrategy = {
        ConcurrentRequestStrategy.UNCOORDINATED
    },
) : Fetcher.Factory<Uri> {
    private val delegate = singleParameterLazy { context: Context ->
        NetworkFetcher.Factory(
            networkClient = {
                HttpEngineNetworkClient(
                    httpEngine = HttpEngine.Builder(context).build(),
                    executor = executor,
                    clock = clock,
                    redirectPolicy = redirectPolicy,
                )
            },
            cacheStrategy = cacheStrategy,
            connectivityChecker = connectivityChecker,
            concurrentRequestStrategy = concurrentRequestStrategy,
        )
    }

    override fun create(
        data: Uri,
        options: Options,
        imageLoader: ImageLoader,
    ): Fetcher? {
        if (!isApplicable(data)) return null
        return delegate.get(options.context.applicationContext).create(data, options, imageLoader)
    }

    private fun isApplicable(data: Uri): Boolean {
        return data.scheme == "http" || data.scheme == "https"
    }
}
