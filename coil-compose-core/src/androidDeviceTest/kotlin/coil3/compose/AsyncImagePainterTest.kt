package coil3.compose

import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.RememberObserver
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.BitmapImage
import coil3.EventListener
import coil3.Extras
import coil3.ImageLoader
import coil3.compose.AsyncImagePainter.State
import coil3.compose.AsyncImagePainter.State.Loading
import coil3.compose.core.test.R
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.NullRequestDataException
import coil3.request.SuccessResult
import coil3.request.crossfade
import coil3.request.error
import coil3.request.placeholder
import coil3.test.utils.ComposeTestActivity
import coil3.test.utils.FakeImage
import kotlin.concurrent.atomics.AtomicInt
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.concurrent.atomics.fetchAndIncrement
import kotlin.concurrent.atomics.incrementAndFetch
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalAtomicApi::class)
class AsyncImagePainterTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComposeTestActivity>()

    private lateinit var fetcher: FakeNetworkFetcher.Factory
    private lateinit var requestTracker: ImageLoaderIdlingResource
    private lateinit var imageLoader: ImageLoader

    @Before
    fun before() {
        requestTracker = ImageLoaderIdlingResource()
        imageLoader = ImageLoader.Builder(composeTestRule.activity)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .eventListener(requestTracker)
            .components {
                add(FakeNetworkFetcher.Factory())
            }
            .build()
        composeTestRule.registerIdlingResource(requestTracker)
    }

    @After
    fun after() {
        composeTestRule.unregisterIdlingResource(requestTracker)
    }

    @Test
    fun basicLoad_http() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/image",
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp, 166.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(166.dp)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun basicLoad_http_drawScopeSizeResolver() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/image")
                        .size(rememberDrawScopeSizeResolver())
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp, 166.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        assertLoadedBitmapSize(128.dp, 166.dp)

        composeTestRule.onNodeWithTag(Image)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(166.dp)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun basicLoad_drawableId() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = R.drawable.sample,
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp, 166.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp, tolerance = 1.dp)
            .assertHeightIsEqualTo(166.dp, tolerance = 1.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun basicLoad_drawableId_drawScopeSizeResolver() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(R.drawable.sample)
                        .size(rememberDrawScopeSizeResolver())
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp, 166.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        assertLoadedBitmapSize(128.dp, 166.dp)

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp, tolerance = 1.dp)
            .assertHeightIsEqualTo(166.dp, tolerance = 1.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun basicLoad_drawableUri() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = resourceUri(R.drawable.sample),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp, 166.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(166.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun basicLoad_drawableUri_drawScopeSizeResolver() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(resourceUri(R.drawable.sample))
                        .size(rememberDrawScopeSizeResolver())
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp, 166.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        assertLoadedBitmapSize(128.dp, 166.dp)

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(166.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun basicLoad_customImageLoader() {
        var requestCompleted by mutableStateOf(false)
        var requestThrowable: Throwable? = null

        // Build a custom ImageLoader with an EventListener.
        val eventListener = object : EventListener() {
            override fun onSuccess(request: ImageRequest, result: SuccessResult) {
                requestCompleted = true
            }

            override fun onError(request: ImageRequest, result: ErrorResult) {
                requestThrowable = result.throwable
            }
        }
        val imageLoader = imageLoader.newBuilder()
            .eventListener(eventListener)
            .build()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/image",
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier.size(128.dp, 166.dp),
            )
        }

        composeTestRule.waitForIdle()
        // Wait for the event listener to run.
        composeTestRule.waitUntil(10_000) {
            requestThrowable?.let { throw it }
            requestCompleted
        }
    }

    @Test
    fun basicLoad_switchData() {
        assumeSupportsCaptureToImage()

        var data by mutableStateOf("https://example.com/image")

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = data,
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete(finishedRequests = 1)

        // Assert that the content is completely red.
        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(128.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample, threshold = 0.75)

        // Now switch the data URI to the blue drawable.
        data = "https://example.com/blue"

        waitForRequestComplete(finishedRequests = 2)

        // Assert that the content is completely blue.
        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(128.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.blue_rectangle)
    }

    @Test
    fun basicLoad_changeSize() = runTest {
        val states = Channel<State>()
        var size by mutableStateOf(128.dp)

        composeTestRule.setContent {
            val painter = rememberAsyncImagePainter(
                model = "https://example.com/image",
                imageLoader = imageLoader,
            )

            Image(
                painter = painter,
                contentDescription = null,
                modifier = Modifier
                    .size(size)
                    .testTag(Image),
            )

            LaunchedEffect(painter) {
                painter.state
                    .filter { it is State.Success || it is State.Error }
                    .onCompletion { states.cancel() }
                    .collect(states::send)
            }
        }

        // Await the first load.
        assertNotNull(states.receive())

        // Now change the size.
        size = 256.dp
        composeTestRule.awaitIdle()

        // Await any potential subsequent load (which shouldn't come).
        val result = withTimeoutOrNull(3_000) { states.receive() }
        assertNull(result)

        // Close the signal channel.
        states.close()
    }

    @Test
    fun basicLoad_noSize() {
        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/image",
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier.testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsAtLeast(1.dp)
            .assertHeightIsAtLeast(1.dp)
            .assertIsDisplayed()
    }

    @Test
    fun lazyColumn() {
        composeTestRule.setContent {
            LazyColumn(
                modifier = Modifier
                    .size(240.dp, 200.dp),
            ) {
                item {
                    Image(
                        painter = rememberAsyncImagePainter(
                            model = "https://example.com/image",
                            imageLoader = imageLoader,
                        ),
                        contentDescription = null,
                        modifier = Modifier
                            .fillParentMaxHeight()
                            .testTag(Image),
                    )
                }
            }
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsAtLeast(1.dp)
            .assertHeightIsEqualTo(200.dp)
            .assertIsDisplayed()
    }

    @Test
    fun basicLoad_error() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/noimage")
                        .error(R.drawable.red_rectangle)
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .testTag(Image)
                    .size(128.dp),
            )
        }

        waitForRequestComplete()

        // Assert that the error drawable was drawn.
        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(128.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.red_rectangle)
    }

    @Test
    fun previewPlaceholder() {
        assumeSupportsCaptureToImage()

        val previewHandler = AsyncImagePreviewHandler { _, request ->
            Loading(request.placeholder()?.asPainter(request.context))
        }

        composeTestRule.setContent {
            CompositionLocalProvider(LocalInspectionMode provides true) {
                CompositionLocalProvider(LocalAsyncImagePreviewHandler provides previewHandler) {
                    Image(
                        painter = rememberAsyncImagePainter(
                            model = ImageRequest.Builder(LocalContext.current)
                                .data("https://example.com/image")
                                .placeholder(R.drawable.red_rectangle)
                                .build(),
                            imageLoader = imageLoader,
                        ),
                        contentDescription = null,
                        modifier = Modifier
                            .size(128.dp)
                            .testTag(Image),
                    )
                }
            }
        }

        // Assert that we never started the request.
        composeTestRule.waitForIdle()
        assertEquals(0, requestTracker.startedRequests)

        // Assert that the placeholder is showing.
        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(128.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.red_rectangle)
    }

    @Test
    fun errorStillHasSize() {
        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/noimage",
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        // Assert that the layout is in the tree and has the correct size.
        composeTestRule.onNodeWithTag(Image)
            .assertIsDisplayed()
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(128.dp)
    }

    @Test(expected = IllegalArgumentException::class)
    fun data_imagebitmap_throws() {
        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = painterResource(R.drawable.sample),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier.size(128.dp),
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun data_imagevector_throws() {
        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = painterResource(R.drawable.black_rectangle_vector),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier.size(128.dp),
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun data_painter_throws() {
        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ColorPainter(Color.Magenta),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier.size(128.dp),
            )
        }
    }

    @Test
    fun crossfade() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/image")
                        .placeholder(R.drawable.red_rectangle)
                        .crossfade(true)
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(128.dp)
            .assertHeightIsEqualTo(128.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample, threshold = 0.75)
    }

    @Test
    fun fillMaxWidth() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/image",
                    imageLoader = imageLoader,
                    contentScale = ContentScale.FillWidth,
                ),
                contentDescription = null,
                contentScale = ContentScale.FillWidth,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertWidthIsEqualTo(displaySize.width.toDp())
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun columnWithHeight() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                ) {
                    Image(
                        painter = rememberAsyncImagePainter(
                            model = "https://example.com/image",
                            imageLoader = imageLoader,
                        ),
                        contentDescription = null,
                        modifier = Modifier
                            .height(100.dp)
                            .testTag(Image),
                    )
                }
            }
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertHeightIsEqualTo(100.dp)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample)
    }

    @Test
    fun specifiedSizeResolverExecutesWithoutSpecifiedSize() {
        assumeSupportsCaptureToImage()

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/image")
                        .size(100, 100)
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
                modifier = Modifier
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .assertIsDisplayed()
            .captureToImage()
            .assertIsSimilarTo(R.drawable.sample, threshold = 0.85)
    }

    @Test
    fun successCallbackIsCalled() {
        val loadingCount = AtomicInt(0)
        val successCount = AtomicInt(0)
        val errorCount = AtomicInt(0)

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/image")
                        .size(100, 100)
                        .build(),
                    imageLoader = imageLoader,
                    onLoading = { loadingCount.fetchAndIncrement() },
                    onSuccess = { successCount.fetchAndIncrement() },
                    onError = { errorCount.fetchAndIncrement() },
                ),
                contentDescription = null,
            )
        }

        waitForRequestComplete()

        assertEquals(1, loadingCount.load())
        assertEquals(1, successCount.load())
        assertEquals(0, errorCount.load())
    }

    @Test
    fun errorCallbackIsCalled() {
        val loadingCount = AtomicInt(0)
        val successCount = AtomicInt(0)
        val errorCount = AtomicInt(0)

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/incorrect_path")
                        .size(100, 100)
                        .build(),
                    imageLoader = imageLoader,
                    onLoading = { loadingCount.fetchAndIncrement() },
                    onSuccess = { successCount.fetchAndIncrement() },
                    onError = { errorCount.fetchAndIncrement() },
                ),
                contentDescription = null,
            )
        }

        waitForRequestComplete()

        assertEquals(1, loadingCount.load())
        assertEquals(0, successCount.load())
        assertEquals(1, errorCount.load())
    }

    @Test
    fun doesNotRecompose() {
        val compositionCount = AtomicInt(0)

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/image",
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
            )
            compositionCount.fetchAndIncrement()
        }

        waitForRequestComplete()

        assertEquals(1, compositionCount.load())
    }

    @Test
    fun restartStartsANewRequestWithSameInputsAndDoesNotRecompose() {
        val compositionCount = AtomicInt(0)
        val requestCount = AtomicInt(0)

        composeTestRule.setContent {
            val painter = rememberAsyncImagePainter(
                model = "https://example.com/image",
                imageLoader = imageLoader,
            )
            LaunchedEffect(Unit) {
                painter.state.collectLatest { state ->
                    // Launch 3 requests sequentially.
                    if (state is State.Success && requestCount.incrementAndFetch() < 3) {
                        painter.restart()
                    }
                }
            }
            Image(
                painter = painter,
                contentDescription = null,
            )
            compositionCount.fetchAndIncrement()
        }

        waitForRequestComplete(finishedRequests = 3)

        assertEquals(1, compositionCount.load())
        assertSame(requestTracker.requests[0].data, requestTracker.requests[1].data)
        assertSame(requestTracker.requests[1].data, requestTracker.requests[2].data)
    }

    /** Regression test: https://github.com/coil-kt/coil/issues/2574 */
    @Test
    fun recomposesOnlyWhenStateChanges() {
        val key = Extras.Key(0)
        val value = AtomicInt(0)
        val compositionCount = AtomicInt(0)
        val maxCompositionCount = AtomicInt(3)

        composeTestRule.setContent {
            val painter = rememberAsyncImagePainter(
                model = ImageRequest.Builder(LocalContext.current)
                    .data("https://example.com/image")
                    .apply { extras[key] = value.compareAndExchange(0, 1) }
                    .build(),
                imageLoader = imageLoader,
            )

            Image(
                painter = painter,
                contentDescription = null,
            )

            val state by painter.state.collectAsState()

            val compositions = compositionCount.incrementAndFetch()
            if (compositions > maxCompositionCount.load()) {
                error("too many compositions")
            }
            if (state is State.Success) {
                maxCompositionCount.store(compositions)
            }
        }

        waitForRequestComplete()

        assertEquals(maxCompositionCount.load(), compositionCount.load())
        assertEquals(1, requestTracker.startedRequests)
        assertEquals(1, requestTracker.finishedRequests)
    }

    /** Regression test: https://github.com/coil-kt/coil/issues/3245 */
    @Test
    fun newErrorPainterIsDrawnWithoutANewRequest() {
        assumeSupportsCaptureToImage()

        var isDark by mutableStateOf(false)
        val errorCount = AtomicInt(0)
        lateinit var painter: AsyncImagePainter

        composeTestRule.setContent {
            // painterResource returns a new painter when the configuration changes.
            val error = painterResource(
                if (isDark) R.drawable.blue_rectangle else R.drawable.red_rectangle,
            )
            painter = rememberAsyncImagePainter(
                model = "https://example.com/noimage",
                imageLoader = imageLoader,
                error = error,
                onError = { errorCount.incrementAndFetch() },
            )
            Image(
                painter = painter,
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.red_rectangle)
        val errorState = assertIs<State.Error>(painter.state.value)

        // Simulate a light/dark mode change.
        isDark = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.blue_rectangle)
        // The state, request and listener are unchanged.
        assertSame(errorState, painter.state.value)
        assertEquals(1, requestTracker.startedRequests)
        assertEquals(1, errorCount.load())
    }

    /** Regression test: https://github.com/coil-kt/coil/issues/3245 */
    @Test
    fun newErrorPainterIsDrawnWithoutANewRequest_asyncImage() {
        assumeSupportsCaptureToImage()

        var isDark by mutableStateOf(false)

        composeTestRule.setContent {
            AsyncImage(
                model = "https://example.com/noimage",
                contentDescription = null,
                imageLoader = imageLoader,
                error = painterResource(
                    if (isDark) R.drawable.blue_rectangle else R.drawable.red_rectangle,
                ),
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.red_rectangle)

        isDark = true
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.blue_rectangle)
        assertEquals(1, requestTracker.startedRequests)
    }

    @Test
    fun newFallbackPainterOnEachCompositionDoesNotRecomposeInfinitely() {
        val compositionCount = AtomicInt(0)
        lateinit var painter: AsyncImagePainter

        composeTestRule.setContent {
            painter = rememberAsyncImagePainter(
                model = null,
                imageLoader = imageLoader,
                // A new painter is created on every composition.
                fallback = ImagePainter(FakeImage()),
            )
            val state = painter.state.collectAsState().value
            Image(
                painter = painter,
                contentDescription = null,
            )

            if (compositionCount.incrementAndFetch() > 5) {
                error("too many compositions, state: $state")
            }
        }

        waitForRequestComplete()
        val compositions = compositionCount.load()
        composeTestRule.mainClock.advanceTimeBy(1_000)
        composeTestRule.waitForIdle()

        val state = assertIs<State.Error>(painter.state.value)
        assertIs<NullRequestDataException>(state.result.throwable)
        assertEquals(compositions, compositionCount.load())
    }

    @Test
    fun newModelAndErrorPainterUseTheNewRequestResult() {
        assumeSupportsCaptureToImage()

        var isSecond by mutableStateOf(false)
        lateinit var painter: AsyncImagePainter

        composeTestRule.setContent {
            val model = "https://example.com/" + if (isSecond) "noimage2" else "noimage"
            painter = rememberAsyncImagePainter(
                model = model,
                imageLoader = imageLoader,
                error = painterResource(
                    if (isSecond) R.drawable.blue_rectangle else R.drawable.red_rectangle,
                ),
            )
            Image(
                painter = painter,
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete(finishedRequests = 1)

        // Change the model and the error painter at the same time.
        isSecond = true

        waitForRequestComplete(finishedRequests = 2)

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.blue_rectangle)
        val state = assertIs<State.Error>(painter.state.value)
        assertEquals("https://example.com/noimage2", state.result.request.data)
    }

    @Test
    fun placeholderAndErrorPaintersAreOnlyRememberedWhileDrawn() {
        val placeholder = RememberCountingPainter()
        val error = RememberCountingPainter()
        var isShown by mutableStateOf(true)

        composeTestRule.setContent {
            if (isShown) {
                Image(
                    painter = rememberAsyncImagePainter(
                        model = "https://example.com/noimage",
                        imageLoader = imageLoader,
                        placeholder = placeholder,
                        error = error,
                    ),
                    contentDescription = null,
                )
            }
        }

        waitForRequestComplete()

        assertEquals(1, placeholder.rememberedCount)
        assertEquals(1, placeholder.forgottenCount)
        assertEquals(1, error.rememberedCount)
        assertEquals(0, error.forgottenCount)

        isShown = false
        composeTestRule.waitForIdle()

        assertEquals(1, placeholder.rememberedCount)
        assertEquals(1, placeholder.forgottenCount)
        assertEquals(1, error.rememberedCount)
        assertEquals(1, error.forgottenCount)
    }

    @Test
    fun removingTheErrorPainterKeepsDrawingTheCurrentOne() {
        assumeSupportsCaptureToImage()

        var hasError by mutableStateOf(true)

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = "https://example.com/noimage",
                    imageLoader = imageLoader,
                    placeholder = ColorPainter(Color.Green),
                    error = if (hasError) painterResource(R.drawable.red_rectangle) else null,
                ),
                contentDescription = null,
                modifier = Modifier
                    .size(128.dp)
                    .testTag(Image),
            )
        }

        waitForRequestComplete()

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.red_rectangle)

        hasError = false
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag(Image)
            .captureToImage()
            .assertIsSimilarTo(R.drawable.red_rectangle)
        assertEquals(1, requestTracker.startedRequests)
    }

    @Test
    fun recomposesOnlyWhenFlowEmits_before() {
        val key = Extras.Key(0)
        val value = AtomicInt(0)
        val totalCompositions = 10
        val compositionCount = AtomicInt(0)

        var flowEmissions = 0
        val flow = flow {
            while (flowEmissions < totalCompositions) {
                emit(flowEmissions)
                delay(20.milliseconds)
                flowEmissions++
            }
        }

        composeTestRule.setContent {
            val observableValue by flow.collectAsState(0)

            if (compositionCount.incrementAndFetch() > totalCompositions) {
                error("too many compositions")
            }

            // Need to observe the value.
            observableValue.toString()

            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/image")
                        .apply { extras[key] = value.fetchAndIncrement() }
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
            )
        }

        waitForRequestComplete()

        composeTestRule.waitUntil(10_000) {
            flowEmissions >= totalCompositions
        }

        assertEquals(totalCompositions, compositionCount.load())
        assertEquals(1, requestTracker.startedRequests)
        assertEquals(1, requestTracker.finishedRequests)
    }

    @Test
    fun recomposesOnlyWhenFlowEmits_after() {
        val key = Extras.Key(0)
        val value = AtomicInt(0)
        val totalCompositions = 10
        val compositionCount = AtomicInt(0)

        var flowEmissions = 0
        val flow = flow {
            while (flowEmissions < totalCompositions) {
                emit(flowEmissions)
                delay(20.milliseconds)
                flowEmissions++
            }
        }

        composeTestRule.setContent {
            Image(
                painter = rememberAsyncImagePainter(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data("https://example.com/image")
                        .apply { extras[key] = value.fetchAndIncrement() }
                        .build(),
                    imageLoader = imageLoader,
                ),
                contentDescription = null,
            )

            val observableValue by flow.collectAsState(0)

            if (compositionCount.incrementAndFetch() > totalCompositions) {
                error("too many compositions")
            }

            // Need to observe the value.
            observableValue.toString()
        }

        waitForRequestComplete()

        composeTestRule.waitUntil(10_000) {
            flowEmissions >= totalCompositions
        }

        assertEquals(totalCompositions, compositionCount.load())
        assertEquals(1, requestTracker.startedRequests)
        assertEquals(1, requestTracker.finishedRequests)
    }

    private fun waitForRequestComplete(finishedRequests: Int = 1) {
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(10_000) {
            requestTracker.finishedRequests >= finishedRequests
        }
        composeTestRule.waitForIdle()
    }

    private fun assertLoadedBitmapSize(width: Dp, height: Dp, requestNumber: Int = 0) {
        val result = assertIs<SuccessResult>(requestTracker.results[requestNumber])
        val bitmap = assertIs<BitmapImage>(result.image).bitmap
        assertContains((width.toPx() - 1)..(width.toPx() + 1), bitmap.width)
        assertContains((height.toPx() - 1)..(height.toPx() + 1), bitmap.height)
    }

    private fun Dp.toPx() = with(composeTestRule.density) { toPx().toInt() }

    private fun Int.toDp() = with(composeTestRule.density) { toDp() }

    private val displaySize: IntSize
        get() = composeTestRule.activity.findViewById<View>(android.R.id.content)!!
            .run { IntSize(width, height) }

    private class RememberCountingPainter : Painter(), RememberObserver {
        var rememberedCount = 0
        var forgottenCount = 0

        override val intrinsicSize get() = Size.Unspecified

        override fun DrawScope.onDraw() {}

        override fun onRemembered() {
            rememberedCount++
        }

        override fun onForgotten() {
            forgottenCount++
        }

        override fun onAbandoned() {}
    }

    companion object {
        private const val Image = "image"
    }
}
