package coil3.gif

import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import coil3.Bitmap
import coil3.BitmapImage
import coil3.ImageLoader
import coil3.decode.DataSource
import coil3.decode.DecodeResult
import coil3.decode.ImageSource
import coil3.fetch.SourceFetchResult
import coil3.gif.AnimatedImageDecoderUtils.ENCODED_LOOP_COUNT
import coil3.gif.AnimatedImageDecoderUtils.REPEAT_INFINITE
import coil3.request.ImageRequest
import coil3.request.Options
import coil3.request.SuccessResult
import coil3.request.allowConversionToBitmap
import coil3.request.maxBitmapSize
import coil3.request.transformations
import coil3.size.Precision
import coil3.size.Scale
import coil3.size.Size
import coil3.test.utils.FakeTimeSource
import coil3.test.utils.assertIsSimilarTo
import coil3.test.utils.context
import coil3.test.utils.decodeBitmapResource
import coil3.test.utils.isSimilarTo
import coil3.toBitmap
import coil3.transform.Transformation
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.coroutines.CoroutineContext
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.BufferedSource
import okio.ByteString.Companion.decodeHex
import okio.FileSystem
import okio.Path.Companion.toPath
import okio.buffer
import okio.fakefilesystem.FakeFileSystem
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Color
import org.jetbrains.skia.Data

@OptIn(ExperimentalCoroutinesApi::class)
class AnimatedSkiaImageDecoderTest {

    private val imageLoader = ImageLoader(context)
    private val imagesToClose = mutableListOf<AnimatedSkiaImage>()

    @AfterTest
    fun tearDown() {
        try {
            imagesToClose.forEach(AnimatedSkiaImage::close)
        } finally {
            imageLoader.shutdown()
        }
    }

    @Test
    fun displaysEveryFrameWithExpectedTimingAcrossIterations() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode("animated_infinite.gif", timeSource)
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertFalse(image.isRunning())

        repeat(2) {
            for (frame in 1..5) {
                assertFrameIsSimilar(result, frame)
                assertTrue(image.isRunning())
                timeSource.advanceBy(400.milliseconds)
                runCurrent()
            }
        }
    }

    @Test
    fun animatedWebPIsDecodedAndAdvancesFrames() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode(
            resource = "animated.webp",
            timeSource = timeSource,
            options = Options(
                context = context,
                size = Size(100, 100),
                precision = Precision.EXACT,
            ),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertEquals(100, image.width)
        assertEquals(100, image.height)
        assertTrue(result.isSampled)
        assertAdvancesToNextFrame(result, image, timeSource)
    }

    @Test
    fun decoderUsesImageLoaderDefaultsUnlessOverridden() = runTest {
        val loader = ImageLoader.Builder(context)
            .repeatCount(0)
            .maxBitmapSize(Size(80, 80))
            .build()
        try {
            val request = ImageRequest.Builder(context)
                .data(animatedGifBytes())
                .build()
            val result = assertIs<SuccessResult>(loader.execute(request))
            assertIs<AnimatedSkiaImage>(result.image).use { image ->
                assertEquals(1L, image.maxIterationCount)
                assertEquals(80, image.width)
            }

            val overriddenRequest = request.newBuilder().repeatCount(2).build()
            val overridden = assertIs<SuccessResult>(loader.execute(overriddenRequest))
            assertIs<AnimatedSkiaImage>(overridden.image).use { image ->
                assertEquals(3L, image.maxIterationCount)
                assertEquals(80, image.width)
            }
        } finally {
            loader.shutdown()
        }
    }

    @Test
    fun bitmapTransformationUsesFirstFrameOnlyWhenConversionIsAllowed() = runTest {
        val request = ImageRequest.Builder(context)
            .data(animatedGifBytes())
            .memoryCacheKey("animated.gif")
            .transformations(IdentityTransformation)
            .build()
        val result = assertIs<SuccessResult>(imageLoader.execute(request))
        val bitmap = assertIs<BitmapImage>(result.image).bitmap
        decodeBitmapResource("frame1.png").use { bitmap.assertIsSimilarTo(it) }

        val animated = request.newBuilder().allowConversionToBitmap(false).build()
        val animatedResult = assertIs<SuccessResult>(imageLoader.execute(animated))
        assertIs<AnimatedSkiaImage>(animatedResult.image).close()
    }

    @Test
    fun singleFrameGifDecodesToBitmapImage() = runTest {
        val result = decode(
            result = staticGifSource(),
            timeSource = FakeTimeSource(),
        )

        val image = assertIs<BitmapImage>(result.image)
        image.bitmap.use {
            assertEquals(2, image.width)
            assertEquals(2, image.height)
            assertFalse(result.isSampled)
        }
    }

    @Test
    fun singleFrameGifIsScaledAndReportsSampling() = runTest {
        val result = decode(
            result = staticGifSource(),
            timeSource = FakeTimeSource(),
            options = Options(
                context = context,
                size = Size(1, 1),
                precision = Precision.EXACT,
            ),
        )

        val image = assertIs<BitmapImage>(result.image)
        image.bitmap.use {
            assertEquals(1, image.width)
            assertEquals(1, image.height)
            assertTrue(result.isSampled)
        }
    }

    @Test
    fun singleFrameGifTransformationsDoNotShareCachedPixels() = runTest {
        val request = ImageRequest.Builder(context)
            .data(STATIC_GIF.toByteArray())
            .memoryCacheKey("single-frame.gif")
            .build()
        val original = assertIs<SuccessResult>(imageLoader.execute(request))
        assertNotNull(original.memoryCacheKey)

        assertAnimatedTransformationColors(request)
        assertAnimatedTransformationColors(
            request.newBuilder().transformations(IdentityTransformation).build(),
        )

        val cached = assertIs<SuccessResult>(imageLoader.execute(request))
        assertEquals(DataSource.MEMORY_CACHE, cached.dataSource)
        assertEquals(original.image, cached.image)
    }

    private suspend fun assertAnimatedTransformationColors(request: ImageRequest) {
        for (color in listOf(Color.RED, Color.BLUE)) {
            val transformed = request.newBuilder()
                .animatedTransformation { canvas ->
                    canvas.clear(color)
                    PixelOpacity.OPAQUE
                }
                .build()
            val result = assertIs<SuccessResult>(imageLoader.execute(transformed))
            assertEquals(color, assertIs<BitmapImage>(result.image).bitmap.getColor(0, 0))
        }
    }

    @Test
    fun singleFrameGifTransformationCanAddTransparency() = runTest {
        val extras = ImageRequest.Builder(context)
            .animatedTransformation { canvas ->
                canvas.clear(Color.TRANSPARENT)
                PixelOpacity.TRANSLUCENT
            }
            .build()
            .extras
        val result = decode(
            result = staticGifSource(),
            timeSource = FakeTimeSource(),
            options = Options(context, extras = extras),
        )

        val image = assertIs<BitmapImage>(result.image)
        image.bitmap.use { bitmap ->
            assertEquals(Color.TRANSPARENT, bitmap.getColor(0, 0))
        }
    }

    @Test
    fun animatedSkiaImageSupportsSingleFrame() = runTest {
        val data = Data.makeFromBytes(STATIC_GIF.toByteArray())
        val codec = data.use { Codec.makeFromData(it) }
        val imageInfo = codec.imageInfo
        val image = AnimatedSkiaImage(
            codec = codec,
            frameCount = 1,
            coroutineScope = this,
            timeSource = FakeTimeSource(),
            decodeImageInfo = imageInfo,
            outputImageInfo = imageInfo,
            encodedDataSize = STATIC_GIF.size.toLong(),
            repeatCount = REPEAT_INFINITE,
            bufferedFramesCount = 2,
        )
        imagesToClose += image

        assertEquals(1, image.bufferedFrameCount)
        assertFalse(image.isRunning())

        image.start()
        assertFalse(image.isRunning())
        image.toBitmap().use { bitmap ->
            assertEquals(2, bitmap.width)
            assertEquals(2, bitmap.height)
        }
        image.stop()
        assertFalse(image.isRunning())
    }

    @Test
    fun redrawsCurrentFrameUntilItsDurationElapses() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode("animated_infinite.gif", timeSource)

        repeat(4) {
            assertFrameIsSimilar(result, frame = 1)
            timeSource.advanceBy(100.milliseconds)
        }
        assertFrameIsSimilar(result, frame = 2)
    }

    @Test
    fun slowFrameDecodeInvalidatesImmediatelyAfterCrossingLoopBoundary() = runTest {
        val timeSource = FakeTimeSource()
        var delayDecode = false
        val extras = ImageRequest.Builder(context)
            .animatedTransformation {
                if (delayDecode) timeSource.advanceBy(1300.milliseconds)
                PixelOpacity.UNCHANGED
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            bufferedFramesCount = 1,
            options = Options(context, extras = extras),
        )
        result.image.toBitmap().close()
        runCurrent()

        timeSource.advanceBy(800.milliseconds)
        delayDecode = true
        var invalidations = 0
        val observer = SnapshotStateObserver { it() }
        observer.start()
        try {
            observer.observeReads(Unit, { invalidations++ }) {
                result.image.toBitmap().close()
            }
            runCurrent()
            advanceTimeBy(1)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertEquals(1, invalidations)
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    @Test
    fun delayedInvalidationJobUsesRemainingFrameTime() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode("animated_infinite.gif", timeSource)
        var invalidations = 0
        val observer = SnapshotStateObserver { it() }
        observer.start()
        try {
            observer.observeReads(Unit, { invalidations++ }) {
                result.image.toBitmap().close()
            }
            // The coroutine has not started yet, but most of the frame's duration has elapsed.
            timeSource.advanceBy(350.milliseconds)
            runCurrent()
            advanceTimeBy(50)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertEquals(1, invalidations)
        } finally {
            observer.stop()
            observer.clear()
        }
    }

    @Test
    fun stopDuringJobDispatchCancelsPendingWork() = runTest {
        for (bufferedFramesCount in 1..2) {
            val delegate = StandardTestDispatcher(testScheduler)
            var onDispatch: ((CoroutineContext) -> Unit)? = null
            val dispatcher = object : CoroutineDispatcher() {
                override fun dispatch(context: CoroutineContext, block: Runnable) {
                    onDispatch?.invoke(context)
                    delegate.dispatch(context, block)
                }
            }
            val timeSource = FakeTimeSource()
            val result = withContext(dispatcher) {
                decode("animated_infinite.gif", timeSource, bufferedFramesCount)
            }
            val image = assertIs<AnimatedSkiaImage>(result.image)
            image.toBitmap().close()
            timeSource.advanceBy(400.milliseconds)

            val dispatchedJobs = mutableListOf<Job>()
            onDispatch = { context ->
                dispatchedJobs += assertNotNull(context[Job])
                image.stop()
            }

            image.toBitmap().close()
            assertFalse(image.isRunning())
            // Stop during invalidation dispatch (one buffered frame) or prefetch dispatch (two).
            // It must cancel the dispatched job and prevent any subsequent job from being launched.
            assertTrue(dispatchedJobs.single().isCancelled)
        }
    }

    @Test
    fun zeroFrameDurationsUseSafeDefault() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode("no_frame_delay.gif", timeSource)
        val image = assertIs<AnimatedSkiaImage>(result.image)

        assertTrue(
            image.cumulativeFrameDurationsMillis.indices.all { index ->
                image.frameDurationMillis(index) == 100L
            },
        )
        assertAdvancesToNextFrame(result, image, timeSource)
    }

    @Test
    fun startsOnFirstDrawAndStartStopControlAnimation() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode("animated_infinite.gif", timeSource)
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertFalse(image.isRunning())

        assertFrameIsSimilar(result, frame = 1)
        assertTrue(image.isRunning())

        timeSource.advanceBy(400.milliseconds)
        result.image.toBitmap().use { secondFrame ->
            image.start()
            result.image.toBitmap().use { runningFrame ->
                runningFrame.assertIsSimilarTo(secondFrame)
            }

            image.stop()
            assertFalse(image.isRunning())

            timeSource.advanceBy(10.seconds)
            result.image.toBitmap().use { stoppedFrame ->
                stoppedFrame.assertIsSimilarTo(secondFrame)
            }
        }

        image.start()
        assertTrue(image.isRunning())
        timeSource.advanceBy(10.seconds)
        assertFrameIsSimilar(result, frame = 1)
        image.close()
    }

    @Test
    fun encodedRepeatCountFreezesOnLastFrame() = runTest {
        val timeSource = FakeTimeSource()
        val extras = ImageRequest.Builder(context)
            .repeatCount(ENCODED_LOOP_COUNT)
            .build()
            .extras
        val result = decode(
            resource = "animated_3loops.gif",
            timeSource = timeSource,
            options = Options(context, extras = extras),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertEquals(3, image.maxIterationCount)

        repeat(3) {
            for (frame in 1..5) {
                assertFrameIsSimilar(result, frame)
                timeSource.advanceBy(400.milliseconds)
                runCurrent()
            }
        }

        listOf(400.milliseconds, 1.seconds, 3.seconds, 5.seconds).forEach { interval ->
            assertFrameIsSimilar(result, frame = 5)
            timeSource.advanceBy(interval)
        }
    }

    @Test
    fun startThenStopBeforeFirstDrawOnlyInvokesEndCallback() = runTest {
        var starts = 0
        var ends = 0
        val extras = ImageRequest.Builder(context)
            .onAnimationStart { starts++ }
            .onAnimationEnd { ends++ }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = FakeTimeSource(),
            options = Options(context, extras = extras),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)

        image.start()
        image.stop()

        assertFalse(image.isRunning())
        assertEquals(0, starts)
        assertEquals(1, ends)
        assertFrameIsSimilar(result, frame = 1)
        assertEquals(0, starts)
        assertEquals(1, ends)
    }

    @Test
    fun stopBeforeFirstDrawPreventsAutomaticStart() = runTest {
        val result = decode("animated_infinite.gif", FakeTimeSource())
        val image = assertIs<AnimatedSkiaImage>(result.image)

        image.stop()
        assertFalse(image.isRunning())
        assertFrameIsSimilar(result, frame = 1)
        assertFalse(image.isRunning())

        image.start()
        assertTrue(image.isRunning())
        assertFrameIsSimilar(result, frame = 1)
        assertTrue(image.isRunning())
    }

    @Test
    fun explicitRepeatCountInvokesCallbacksOnce() = runTest {
        val timeSource = FakeTimeSource()
        var starts = 0
        var ends = 0
        val extras = ImageRequest.Builder(context)
            .repeatCount(0)
            .onAnimationStart { starts++ }
            .onAnimationEnd { ends++ }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            options = Options(context, extras = extras),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertFalse(image.isRunning())

        assertFrameIsSimilar(result, frame = 1)
        assertTrue(image.isRunning())
        assertEquals(1, starts)
        assertEquals(0, ends)

        image.start()
        assertEquals(1, starts)

        timeSource.advanceBy(2.seconds)
        assertFrameIsSimilar(result, frame = 5)
        assertFalse(image.isRunning())
        assertEquals(1, starts)
        assertEquals(1, ends)

        timeSource.advanceBy(5.seconds)
        assertFrameIsSimilar(result, frame = 5)
        assertEquals(1, starts)
        assertEquals(1, ends)

        image.start()
        assertTrue(image.isRunning())
        assertEquals(1, starts)
        assertFrameIsSimilar(result, frame = 1)
        assertEquals(2, starts)
        image.stop()
        assertFalse(image.isRunning())
        assertEquals(2, ends)
        image.close()
    }

    @Test
    fun finiteAnimationDoesNotPrefetchPastLastIteration() = runTest {
        for (repeatCount in 0..1) {
            val timeSource = FakeTimeSource()
            var decodedFrames = 0
            val extras = ImageRequest.Builder(context)
                .repeatCount(repeatCount)
                .animatedTransformation {
                    decodedFrames++
                    PixelOpacity.UNCHANGED
                }
                .build()
                .extras
            val result = decode(
                resource = "animated_infinite.gif",
                timeSource = timeSource,
                options = Options(context, extras = extras),
            )

            repeat(repeatCount + 1) {
                for (frame in 1..5) {
                    assertFrameIsSimilar(result, frame)
                    runCurrent()
                    timeSource.advanceBy(400.milliseconds)
                }
            }
            assertEquals(5 * (repeatCount + 1), decodedFrames)
            assertFrameIsSimilar(result, frame = 5)
            assertFalse(assertIs<AnimatedSkiaImage>(result.image).isRunning())
        }
    }

    @Test
    fun lastIterationCancelsQueuedPrefetchFromPreviousIteration() = runTest {
        val timeSource = FakeTimeSource()
        var decodedFrames = 0
        val options = Options(
            context = context,
            extras = ImageRequest.Builder(context)
                .repeatCount(1)
                .animatedTransformation {
                    decodedFrames++
                    PixelOpacity.UNCHANGED
                }
                .build().extras,
        )
        val result = decode("animated_infinite.gif", timeSource, options = options)
        result.image.toBitmap().close()
        timeSource.advanceBy(400.milliseconds)
        result.image.toBitmap().close()
        runCurrent()
        timeSource.advanceBy(1200.milliseconds)
        result.image.toBitmap().close()
        // Before the queued prefetch can run, skip to the last frame of the final iteration.
        timeSource.advanceBy(2.seconds)
        result.image.toBitmap().close()
        runCurrent()
        assertEquals(4, decodedFrames)
    }

    @Test
    fun frameBufferRemainsBoundedAcrossManyIterations() = runTest {
        for (bufferedFramesCount in listOf(2, 3, 6)) {
            val timeSource = FakeTimeSource()
            val result = decode("animated_infinite.gif", timeSource, bufferedFramesCount)
            val image = assertIs<AnimatedSkiaImage>(result.image)
            val bufferSize = minOf(bufferedFramesCount, 5)
            assertEquals(bufferSize, image.bufferedFrameCount)

            repeat(4) {
                for (frame in 1..5) {
                    assertFrameIsSimilar(result, frame)
                    runCurrent()
                    assertEquals(bufferSize, image.bufferedFrameCount)
                    timeSource.advanceBy(400.milliseconds)
                }
            }
        }
    }

    @Test
    fun failedDrawFromPreviousPlaybackDoesNotStopRestartedAnimation() = runTest {
        val timeSource = FakeTimeSource()
        lateinit var image: AnimatedSkiaImage
        var decodedFrames = 0
        val extras = ImageRequest.Builder(context)
            .animatedTransformation {
                if (++decodedFrames == 2) {
                    image.stop()
                    image.start()
                    error("The previous draw failed")
                }
                PixelOpacity.UNCHANGED
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            bufferedFramesCount = 1,
            options = Options(context, extras = extras),
        )
        image = assertIs<AnimatedSkiaImage>(result.image)
        assertFrameIsSimilar(result, frame = 1)
        timeSource.advanceBy(400.milliseconds)
        assertFrameIsSimilar(result, frame = 1)
        assertTrue(image.isRunning())
        assertFrameIsSimilar(result, frame = 1)
        timeSource.advanceBy(400.milliseconds)
        assertFrameIsSimilar(result, frame = 2)
    }

    @Test
    fun failureDuringCancelledPrefetchDoesNotPreventRestart() = runTest {
        val timeSource = FakeTimeSource()
        lateinit var image: AnimatedSkiaImage
        var decodedFrames = 0
        val extras = ImageRequest.Builder(context)
            .animatedTransformation {
                if (++decodedFrames == 3) {
                    image.stop()
                    error("The cancelled prefetch failed")
                }
                PixelOpacity.UNCHANGED
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            options = Options(context, extras = extras),
        )
        image = assertIs<AnimatedSkiaImage>(result.image)
        assertFrameIsSimilar(result, frame = 1)
        timeSource.advanceBy(400.milliseconds)
        assertFrameIsSimilar(result, frame = 2)
        runCurrent()
        assertFalse(image.isRunning())
        assertFrameIsSimilar(result, frame = 2)
        image.start()
        assertFrameIsSimilar(result, frame = 1)
        assertTrue(image.isRunning())
    }

    @Test
    fun prefetchStopsAfterFillingTheWindowWhenDrawsStop() = runTest {
        val timeSource = FakeTimeSource()
        var decodedFrames = 0
        val extras = ImageRequest.Builder(context)
            .animatedTransformation {
                decodedFrames++
                PixelOpacity.UNCHANGED
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            bufferedFramesCount = 3,
            options = Options(context, extras = extras),
        )
        assertFrameIsSimilar(result, frame = 1)
        timeSource.advanceBy(400.milliseconds)
        assertFrameIsSimilar(result, frame = 2)
        runCurrent()
        assertEquals(4, decodedFrames)

        timeSource.advanceBy(10.seconds)
        advanceTimeBy(10.seconds)
        assertEquals(4, decodedFrames)
    }

    @Test
    fun drawFinishesIfAnotherDrawMovesTheBufferWindow() = runTest {
        val timeSource = FakeTimeSource()
        val decoding = CountDownLatch(1)
        val resume = CountDownLatch(1)
        var decodedFrames = 0
        val extras = ImageRequest.Builder(context)
            .animatedTransformation {
                if (++decodedFrames == 2) {
                    decoding.countDown()
                    check(resume.await(5, TimeUnit.SECONDS))
                }
                PixelOpacity.UNCHANGED
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            bufferedFramesCount = 1,
            options = Options(context, extras = extras),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertFrameIsSimilar(result, frame = 1)
        timeSource.advanceBy(400.milliseconds)
        val draw = CompletableFuture.supplyAsync { image.toBitmap() }
        try {
            assertTrue(decoding.await(5, TimeUnit.SECONDS))
            // The next iteration draws the still-buffered first frame.
            timeSource.advanceBy(1600.milliseconds)
            assertFrameIsSimilar(result, frame = 1)
            resume.countDown()
            draw.get(5, TimeUnit.SECONDS).use { frame ->
                decodeBitmapResource("frame1.png").use { frame.assertIsSimilarTo(it) }
            }
        } finally {
            resume.countDown()
            image.stop()
        }
    }

    @Test
    fun missingFrameIsDecodedBeforeDrawReturns() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            bufferedFramesCount = 1,
        )

        assertFrameIsSimilar(result, frame = 1)
        timeSource.advanceBy(800.milliseconds)
        assertFrameIsSimilar(result, frame = 3)
    }

    @Test
    fun exactSizeScalesFramesAndReportsSampling() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            options = Options(
                context = context,
                size = Size(150, 100),
                scale = Scale.FIT,
                precision = Precision.EXACT,
            ),
        )

        assertEquals(100, result.image.width)
        assertEquals(100, result.image.height)
        assertTrue(result.isSampled)

        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertAdvancesToNextFrame(result, image, timeSource)
    }

    @Test
    fun exactSizeUpscalesFrames() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            options = Options(
                context = context,
                size = Size(600, 600),
                precision = Precision.EXACT,
            ),
        )

        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertEquals(600, image.width)
        assertEquals(600, image.height)
        assertFalse(result.isSampled)
        assertAdvancesToNextFrame(result, image, timeSource)
    }

    @Test
    fun inexactSizeDoesNotUpscaleFrames() = runTest {
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = FakeTimeSource(),
            options = Options(
                context = context,
                size = Size(600, 600),
                scale = Scale.FIT,
                precision = Precision.INEXACT,
            ),
        )

        assertEquals(300, result.image.width)
        assertEquals(300, result.image.height)
        assertFalse(result.isSampled)
    }

    @Test
    fun maxBitmapSizeBoundsFrames() = runTest {
        val extras = ImageRequest.Builder(context)
            .maxBitmapSize(Size(120, 80))
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = FakeTimeSource(),
            options = Options(context, extras = extras),
        )

        assertEquals(80, result.image.width)
        assertEquals(80, result.image.height)
        assertTrue(result.isSampled)
    }

    @Test
    fun largeSourceDimensionsUseBoundedDecodeBitmap() = runTest {
        val extras = ImageRequest.Builder(context)
            .maxBitmapSize(Size(32, 32))
            .build()
            .extras
        val result = decode(
            result = largeCanvasGifSource(),
            timeSource = FakeTimeSource(),
            options = Options(context, extras = extras),
        )

        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertEquals(32, image.width)
        assertEquals(32, image.height)
        assertTrue(result.isSampled)
        assertTrue(image.size < LARGE_CANVAS_MINIMUM_BITMAP_SIZE)
    }

    @Test
    fun frameDecodeExceptionStopsOnLastValidFrame() = runTest {
        val timeSource = FakeTimeSource()
        var ends = 0
        val extras = ImageRequest.Builder(context)
            .onAnimationEnd { ends++ }
            .build()
            .extras
        val result = decode(
            result = corruptFrameGifSource(),
            timeSource = timeSource,
            bufferedFramesCount = 1,
            options = Options(context, extras = extras),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertFalse(image.isRunning())

        result.image.toBitmap().use { firstFrame ->
            assertTrue(image.isRunning())
            timeSource.advanceBy(image.frameDurationMillis(0).milliseconds)
            result.image.toBitmap().use { failedFrame ->
                failedFrame.assertIsSimilarTo(firstFrame)
            }
            assertFalse(image.isRunning())
            assertEquals(1, ends)

            timeSource.advanceBy(10.seconds)
            result.image.toBitmap().use { stoppedFrame ->
                stoppedFrame.assertIsSimilarTo(firstFrame)
            }
            assertEquals(1, ends)

            image.start()
            assertFalse(image.isRunning())
        }
        image.close()
    }

    @Test
    fun frameDecodeExceptionWhileBufferingStopsOnLastValidFrame() = runTest {
        val timeSource = FakeTimeSource()
        val result = decode(
            result = corruptFrameGifSource(),
            timeSource = timeSource,
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertFalse(image.isRunning())
        assertEquals(1, image.bufferedFrameCount)

        result.image.toBitmap().use { firstFrame ->
            timeSource.advanceBy(10.seconds)
            result.image.toBitmap().use { stoppedFrame ->
                stoppedFrame.assertIsSimilarTo(firstFrame)
            }
        }
        image.start()
        assertFalse(image.isRunning())
        image.close()
    }

    @Test
    fun closeIsIdempotentAndPreventsFurtherUse() = runTest {
        val result = decode("animated_infinite.gif", FakeTimeSource())
        val image = assertIs<AnimatedSkiaImage>(result.image)
        assertTrue(image.bufferedFrameCount > 0)

        result.image.toBitmap().close()
        assertTrue(image.isRunning())

        image.close()
        image.close()
        assertFalse(image.isRunning())
        assertEquals(0, image.bufferedFrameCount)

        image.start()
        assertFalse(image.isRunning())
        result.image.toBitmap().close()
        runCurrent()
        assertEquals(0, image.bufferedFrameCount)
    }

    @Test
    fun animatedTransformationIsAppliedToFramePixels() = runTest {
        val extras = ImageRequest.Builder(context)
            .animatedTransformation { canvas ->
                canvas.clear(Color.RED)
                PixelOpacity.OPAQUE
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = FakeTimeSource(),
            options = Options(context, extras = extras),
        )

        result.image.toBitmap().use { bitmap ->
            assertEquals(Color.RED, bitmap.getColor(bitmap.width / 2, bitmap.height / 2))
        }
    }

    @Test
    fun animatedTransformationCanAddTransparencyToEveryFrame() = runTest {
        val timeSource = FakeTimeSource()
        val extras = ImageRequest.Builder(context)
            .animatedTransformation { canvas ->
                canvas.clear(Color.TRANSPARENT)
                PixelOpacity.TRANSLUCENT
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            options = Options(context, extras = extras),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)

        repeat(2) {
            result.image.toBitmap().use { bitmap ->
                assertEquals(Color.TRANSPARENT, bitmap.getColor(bitmap.width / 2, bitmap.height / 2))
            }
            timeSource.advanceBy(image.frameDurationMillis(0).milliseconds)
        }
    }

    @Test
    fun animatedTransformationCanChangeOpacityWhenBitmapsAreReused() = runTest {
        val timeSource = FakeTimeSource()
        val colors = listOf(Color.RED, Color.BLUE, Color.TRANSPARENT, 0x8000FF00.toInt(), Color.RED)
        var decodedFrames = 0
        val extras = ImageRequest.Builder(context)
            .animatedTransformation { canvas ->
                val color = colors[decodedFrames++ % colors.size]
                canvas.clear(color)
                if (color ushr 24 == 255) PixelOpacity.OPAQUE else PixelOpacity.TRANSLUCENT
            }
            .build()
            .extras
        val result = decode(
            resource = "animated_infinite.gif",
            timeSource = timeSource,
            options = Options(
                context = context,
                size = Size(320, 320),
                precision = Precision.EXACT,
                extras = extras,
            ),
        )
        val image = assertIs<AnimatedSkiaImage>(result.image)

        repeat(2) {
            colors.forEachIndexed { index, color ->
                image.toBitmap().use { bitmap ->
                    assertEquals(color, bitmap.getColor(bitmap.width / 2, bitmap.height / 2))
                }
                runCurrent()
                timeSource.advanceBy(image.frameDurationMillis(index).milliseconds)
            }
        }
    }

    @Test
    fun factoryOnlyHandlesAnimatedImages() {
        val factory = AnimatedSkiaImageDecoder.Factory()
        val expectedResults = mapOf(
            "animated_infinite.gif" to true,
            "frame1.png" to false,
            "static.webp" to false,
        )

        expectedResults.forEach { (resource, isSupported) ->
            val result = resourceSource(resource)
            result.source.use {
                val decoder = factory.create(result, Options(context), imageLoader)
                assertEquals(isSupported, decoder != null)
            }
        }
    }

    private suspend fun decode(
        resource: String,
        timeSource: FakeTimeSource,
        bufferedFramesCount: Int = AnimatedSkiaImageDecoder.Factory.DEFAULT_BUFFERED_FRAMES_COUNT,
        options: Options = Options(context),
    ): DecodeResult {
        return decode(
            result = resourceSource(resource),
            timeSource = timeSource,
            bufferedFramesCount = bufferedFramesCount,
            options = options,
        )
    }

    private suspend fun decode(
        result: SourceFetchResult,
        timeSource: FakeTimeSource,
        bufferedFramesCount: Int = AnimatedSkiaImageDecoder.Factory.DEFAULT_BUFFERED_FRAMES_COUNT,
        options: Options = Options(context),
    ): DecodeResult {
        val factory = AnimatedSkiaImageDecoder.Factory(
            bufferedFramesCount = bufferedFramesCount,
            timeSource = timeSource,
        )
        val decoder = assertNotNull(
            factory.create(
                result = result,
                options = options,
                imageLoader = imageLoader,
            ),
        )
        return assertNotNull(decoder.decode()).also { result ->
            (result.image as? AnimatedSkiaImage)?.let(imagesToClose::add)
        }
    }

    private suspend fun assertFrameIsSimilar(result: DecodeResult, frame: Int) {
        decodeBitmapResource("frame$frame.png").use { expected ->
            result.image.toBitmap().use { actual ->
                actual.assertIsSimilarTo(expected)
            }
        }
    }

    private suspend fun assertAdvancesToNextFrame(
        result: DecodeResult,
        image: AnimatedSkiaImage,
        timeSource: FakeTimeSource,
    ) {
        assertFalse(image.isRunning())
        result.image.toBitmap().use { firstFrame ->
            assertTrue(image.isRunning())
            timeSource.advanceBy(image.frameDurationMillis(0).milliseconds)
            result.image.toBitmap().use { secondFrame ->
                assertFalse(secondFrame.isSimilarTo(firstFrame, threshold = 0.99))
            }
        }
    }

    private fun AnimatedSkiaImage.frameDurationMillis(index: Int): Long {
        val previousDuration = if (index == 0) {
            0L
        } else {
            cumulativeFrameDurationsMillis[index - 1]
        }
        return cumulativeFrameDurationsMillis[index] - previousDuration
    }

    private object IdentityTransformation : Transformation() {
        override val cacheKey = "identity"
        override suspend fun transform(input: Bitmap, size: Size) = input
    }

    private fun animatedGifBytes() =
        FileSystem.RESOURCES.read("animated_infinite.gif".toPath()) { readByteArray() }

    private fun resourceSource(resource: String): SourceFetchResult {
        return FileSystem.RESOURCES.source(resource.toPath()).buffer().asSourceResult()
    }

    private fun BufferedSource.asSourceResult() = SourceFetchResult(
        source = ImageSource(this, FakeFileSystem()),
        mimeType = null,
        dataSource = DataSource.DISK,
    )

    private fun staticGifSource() = Buffer()
        .write(STATIC_GIF)
        .asSourceResult()

    private fun largeCanvasGifSource() = Buffer()
        .write(LARGE_CANVAS_GIF)
        .asSourceResult()

    private fun corruptFrameGifSource() = Buffer()
        .write(CORRUPT_FRAME_GIF)
        .asSourceResult()

    companion object {
        private const val LARGE_CANVAS_SIZE = 1_024
        private const val LARGE_CANVAS_MINIMUM_BITMAP_SIZE =
            LARGE_CANVAS_SIZE.toLong() * LARGE_CANVAS_SIZE

        private val STATIC_GIF = """
            47494638396102000200800000000000ffffff21f90401000000002c000000000100010000
            02024401003b
        """.trimIndent().replace("\n", "").decodeHex()

        private val LARGE_CANVAS_GIF = """
            47494638396100040004800000000000ffffff21f90401010000002c000000000100010000
            020244010021f90401010000002c00000000010001000002024c01003b
        """.trimIndent().replace("\n", "").decodeHex()

        private val CORRUPT_FRAME_GIF = """
            47494638396102000200800000000000ffffff21f90401010000002c000000000100010000
            020244010021f90401010000002c0000000001000100000202ffff003b
        """.trimIndent().replace("\n", "").decodeHex()
    }
}
