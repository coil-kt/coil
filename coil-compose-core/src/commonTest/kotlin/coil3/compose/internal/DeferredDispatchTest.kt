package coil3.compose.internal

import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.decode.ImageSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.test.utils.FakeImage
import coil3.test.utils.RobolectricTest
import coil3.test.utils.context
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okio.Buffer

class DeferredDispatchTest : RobolectricTest() {
    private val testDispatcher = TestCoroutineDispatcher()

    @Test
    fun `reuses the context for no-op changes`() = runTest {
        val missingKey = object : CoroutineContext.Key<CoroutineContext.Element> {}
        launchWithDeferredDispatch {
            val context = coroutineContext
            assertSame(context, context + EmptyCoroutineContext)
            assertSame(context, context.minusKey(missingKey))
        }.join()
    }

    @Test
    fun `does not dispatch if dispatcher does not change`() = runTest {
        withContext(testDispatcher) {
            launchWithDeferredDispatch {
                assertEquals(1, testDispatcher.dispatchCount)

                withContext(EmptyCoroutineContext) {
                    delay(10.milliseconds)
                }

                assertEquals(1, testDispatcher.dispatchCount)
            }.join()
        }
    }

    @Test
    fun `does dispatch if dispatcher changes`() = runTest {
        withContext(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            val job = launchWithDeferredDispatch {
                assertEquals(1, testDispatcher.dispatchCount)

                withContext(Dispatchers.Default) {
                    gate.await()
                }

                assertEquals(2, testDispatcher.dispatchCount)
            }
            gate.complete(Unit)
            job.join()
        }
    }

    @Test
    fun `image loader does not dispatch if dispatcher does not change`() = runTest {
        withContext(testDispatcher) {
            launchWithDeferredDispatch {
                assertEquals(1, testDispatcher.dispatchCount)

                val imageLoader = ImageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(Unit)
                    .fetcherFactory(TestFetcher.Factory())
                    .decoderFactory(TestDecoder.Factory())
                    .coroutineContext(EmptyCoroutineContext)
                    .build()
                val result = imageLoader.execute(request)

                assertIs<SuccessResult>(result)
                assertEquals(1, testDispatcher.dispatchCount)
            }.join()
        }
    }

    @Test
    fun `image loader does dispatch if dispatcher changes`() = runTest {
        withContext(testDispatcher) {
            val gate = CompletableDeferred<Unit>()
            val job = launchWithDeferredDispatch {
                assertEquals(1, testDispatcher.dispatchCount)

                val imageLoader = ImageLoader(context)
                val request = ImageRequest.Builder(context)
                    .data(Unit)
                    .fetcherFactory(TestFetcher.Factory())
                    .decoderFactory(TestDecoder.Factory(gate))
                    .decoderCoroutineContext(Dispatchers.Default)
                    .build()
                val result = imageLoader.execute(request)

                assertIs<SuccessResult>(result)
                assertEquals(2, testDispatcher.dispatchCount)
            }
            gate.complete(Unit)
            job.join()
        }
    }

    private class TestCoroutineDispatcher : CoroutineDispatcher() {
        private val _dispatchCount = atomic(0)
        val dispatchCount: Int by _dispatchCount

        override fun dispatch(context: CoroutineContext, block: Runnable) {
            _dispatchCount.incrementAndGet()
            block.run()
        }
    }

    private class TestFetcher(
        private val options: Options,
    ) : Fetcher {

        override suspend fun fetch(): FetchResult {
            return SourceFetchResult(
                source = ImageSource(Buffer(), options.fileSystem),
                mimeType = null,
                dataSource = DataSource.MEMORY,
            )
        }

        class Factory : Fetcher.Factory<Unit> {
            override fun create(
                data: Unit,
                options: Options,
                imageLoader: ImageLoader,
            ): Fetcher = TestFetcher(options)
        }
    }

    private class TestDecoder(
        private val gate: Deferred<Unit>?,
    ) : Decoder {

        override suspend fun decode(): DecodeResult {
            gate?.await()
            return DecodeResult(
                image = FakeImage(),
                isSampled = false,
            )
        }

        class Factory(
            private val gate: Deferred<Unit>? = null,
        ) : Decoder.Factory {
            override fun create(
                result: SourceFetchResult,
                options: Options,
                imageLoader: ImageLoader,
            ): Decoder = TestDecoder(gate)
        }
    }
}
