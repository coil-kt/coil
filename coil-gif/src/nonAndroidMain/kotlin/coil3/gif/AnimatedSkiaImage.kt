package coil3.gif

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import coil3.Canvas
import coil3.Image
import coil3.gif.AnimatedImageDecoderUtils.ENCODED_LOOP_COUNT
import coil3.gif.AnimatedImageDecoderUtils.REPEAT_INFINITE
import coil3.gif.internal.WorkingBitmaps
import coil3.gif.internal.byteSize
import coil3.gif.internal.safeFrameDuration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.skia.AnimationDisposalMode
import org.jetbrains.skia.Codec
import org.jetbrains.skia.Image as SkiaImage
import org.jetbrains.skia.ImageInfo

/**
 * A Skia-backed animated [Image].
 *
 * The animation starts automatically when the image is first drawn. Call [stop] to retain the most
 * recently drawn frame, [start] to restart the animation from its first frame, and [close] to release
 * its native resources early. Once closed, this image cannot be restarted or drawn.
 */
class AnimatedSkiaImage internal constructor(
    private val codec: Codec,
    private val frameCount: Int,
    private val coroutineScope: CoroutineScope,
    private val timeSource: TimeSource,
    decodeImageInfo: ImageInfo,
    private val outputImageInfo: ImageInfo,
    encodedDataSize: Long,
    bufferedFramesCount: Int,
    repeatCount: Int,
    animatedTransformation: AnimatedTransformation? = null,
    private val onAnimationStart: (() -> Unit)? = null,
    private val onAnimationEnd: (() -> Unit)? = null,
) : Image, AutoCloseable {

    init {
        require(frameCount > 0) { "frameCount must be > 0" }
        require(bufferedFramesCount >= 1) { "bufferedFramesCount must be >= 1" }
    }

    // Keep only the metadata needed for timing and compositing, not an object per frame.
    private val requiredFrameIndices = IntArray(frameCount)
    private val restorePreviousFrames = BooleanArray(frameCount)

    private val decodeLock = SynchronizedObject()
    private val frameLock = SynchronizedObject()
    private val bufferedFrames = arrayOfNulls<Frame>(minOf(bufferedFramesCount, frameCount))
    private var bufferWindowStart = 0
    private var lastDecodedFrameIndex = NO_FRAME
    private var lastDrawnFrameIndex = NO_FRAME
    private var animationState = AnimationState.IDLE
    private var retainedFrame: Frame? = null

    override val width: Int
        get() = outputImageInfo.width

    override val height: Int
        get() = outputImageInfo.height

    override val shareable: Boolean
        get() = false

    internal val maxIterationCount = when (repeatCount) {
        ENCODED_LOOP_COUNT -> maxOf(0L, codec.repetitionCount + 1L)
        REPEAT_INFINITE -> 0L
        else -> repeatCount.toLong() + 1L
    }

    internal val cumulativeFrameDurationsMillis = LongArray(frameCount).also { durations ->
        var total = 0L
        for (index in durations.indices) {
            // Skia only exposes frame info for multi-frame images.
            val info = if (frameCount > 1) codec.getFrameInfo(index) else null
            requiredFrameIndices[index] = info?.requiredFrame ?: NO_FRAME
            restorePreviousFrames[index] =
                info?.disposalMethod == AnimationDisposalMode.RESTORE_PREVIOUS
            total += info.safeFrameDuration
            durations[index] = total
        }
    }

    private val maxDurationMillis = cumulativeFrameDurationsMillis.last()

    private var invalidateTick by mutableIntStateOf(0)
    private var animationStartTime: TimeMark? = null

    // Register and cancel jobs under frameLock, but start them outside it so an inline dispatcher
    // cannot acquire decodeLock while holding frameLock.
    private var invalidationJob: Job? = null
    private var invalidationFrameIndex = NO_FRAME
    private var invalidationIteration = -1L

    // Allocate native pixel buffers after metadata and state so failures there cannot strand them.
    // The initialization block below owns cleanup if predecoding fails.
    private val workingBitmaps = WorkingBitmaps(
        decodeImageInfo = decodeImageInfo,
        outputImageInfo = outputImageInfo,
        animatedTransformation = animatedTransformation,
    )
    override val size = encodedDataSize +
        (frameCount.toLong() * (Int.SIZE_BYTES + 1 + Long.SIZE_BYTES)) +
        workingBitmaps.decode.imageInfo.byteSize() +
        (workingBitmaps.output?.imageInfo?.byteSize() ?: 0L) +
        (bufferedFrames.size * outputImageInfo.byteSize())

    init {
        try {
            for (frameIndex in bufferedFrames.indices) {
                ensureFrame(frameIndex)
            }
        } catch (throwable: Throwable) {
            if (throwable !is Exception || !hasDecodeFailed) {
                closeBitmaps()
                throw throwable
            }
        }
    }

    /**
     * Start the animation, or do nothing if it is already running.
     *
     * Initial playback starts automatically when the image is first drawn.
     * The animation is reset to its first frame when it is next drawn.
     */
    fun start() {
        if (frameCount == 1) return

        val didStart = synchronized(frameLock) {
            when (animationState) {
                AnimationState.IDLE,
                AnimationState.STOPPED,
                -> {
                    animationState = AnimationState.STARTING
                    cancelAnimationJobsLocked()
                    true
                }
                AnimationState.STARTING,
                AnimationState.RUNNING,
                AnimationState.FAILED,
                AnimationState.CLOSED,
                -> false
            }
        }
        if (!didStart) return

        invalidateTick++
    }

    /**
     * Stop the animation and retain the most recently drawn frame.
     *
     * Calling this before the first draw prevents automatic playback.
     */
    fun stop() = stop(null)

    private fun stop(startTime: TimeMark?) {
        var notifyAnimationEnd = false
        val didStop = synchronized(frameLock) {
            if (startTime != null && animationStartTime !== startTime) return@synchronized false
            val frame = when (animationState) {
                AnimationState.IDLE -> firstBufferedFrameLocked()
                AnimationState.STARTING ->
                    retainedFrame
                    ?: findBufferedFrameLocked(lastDrawnFrameIndex)
                    ?: firstBufferedFrameLocked()
                AnimationState.RUNNING -> {
                    findBufferedFrameLocked(lastDrawnFrameIndex) ?: lastBufferedFrameLocked()
                }
                AnimationState.STOPPED,
                AnimationState.FAILED,
                AnimationState.CLOSED,
                -> return@synchronized false
            } ?: return@synchronized false

            notifyAnimationEnd = animationState.isRunning
            animationState = AnimationState.STOPPED
            retainedFrame = frame
            bufferWindowStart = frame.index
            animationStartTime = null
            cancelAnimationJobsLocked()
            true
        }
        if (!didStop) return

        if (notifyAnimationEnd) onAnimationEnd?.invoke()
        invalidateTick++
    }

    /** Returns true if this image's animation is currently running. */
    fun isRunning(): Boolean {
        return synchronized(frameLock) { animationState.isRunning }
    }

    /**
     * Release this image's native resources.
     *
     * This method is idempotent. Once closed, this image cannot be restarted or drawn.
     */
    override fun close() {
        val shouldClose = synchronized(frameLock) {
            if (animationState == AnimationState.CLOSED) {
                false
            } else {
                animationState = AnimationState.CLOSED
                retainedFrame = null
                animationStartTime = null
                cancelAnimationJobsLocked()
                true
            }
        }
        if (!shouldClose) return

        coroutineScope.cancel()
        synchronized(decodeLock) {
            try {
                synchronized(frameLock) {
                    closeBitmaps()
                    bufferedFrames.fill(null)
                    lastDrawnFrameIndex = NO_FRAME
                }
            } finally {
                codec.close()
            }
        }
    }

    private fun closeBitmaps() {
        try {
            bufferedFrames.forEach { it?.image?.close() }
        } finally {
            workingBitmaps.close()
        }
    }

    override fun draw(canvas: Canvas) {
        // Read this state so Compose observes it and redraws when its value changes.
        @Suppress("UNUSED_VARIABLE")
        val invalidation = invalidateTick

        if (frameCount == 1) {
            canvas.drawFrame(0, null)
            return
        }

        when (synchronized(frameLock) { animationState }) {
            AnimationState.IDLE,
            AnimationState.STARTING,
            -> beginAnimation()
            AnimationState.RUNNING -> Unit
            AnimationState.STOPPED,
            AnimationState.FAILED,
            AnimationState.CLOSED,
            -> {
                canvas.drawRetainedFrame()
                return
            }
        }
        if (canvas.drawRetainedFrame()) return

        val startTime = synchronized(frameLock) { animationStartTime } ?: return
        val elapsedTimeMs = startTime.elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)
        val iteration = elapsedTimeMs / maxDurationMillis
        val isAnimationComplete = maxIterationCount in 1..iteration

        if (isAnimationComplete) {
            val lastFrameIndex = frameCount - 1
            if (canvas.drawFrame(lastFrameIndex, startTime)) stop(startTime)
            return
        }

        val frameIndex = frameIndexAt(elapsedTimeMs)
        if (!canvas.drawFrame(frameIndex, startTime)) return
        scheduleInvalidation(frameIndex, iteration, startTime)
    }

    internal val bufferedFrameCount: Int
        get() = synchronized(frameLock) { bufferedFrames.count { it != null } }

    private val hasDecodeFailed: Boolean
        get() = synchronized(frameLock) { animationState == AnimationState.FAILED }

    private fun frameIndexAt(elapsedTimeMs: Long): Int {
        val iterationElapsedTimeMs = elapsedTimeMs % maxDurationMillis
        var low = 0
        var high = cumulativeFrameDurationsMillis.lastIndex
        while (low < high) {
            val middle = (low + high) ushr 1
            if (iterationElapsedTimeMs < cumulativeFrameDurationsMillis[middle]) {
                high = middle
            } else {
                low = middle + 1
            }
        }
        return low
    }

    private fun beginAnimation() {
        val didBegin = synchronized(frameLock) {
            if (animationState != AnimationState.IDLE &&
                animationState != AnimationState.STARTING
            ) {
                false
            } else {
                animationState = AnimationState.RUNNING
                retainedFrame = null
                bufferWindowStart = 0
                animationStartTime = timeSource.markNow()
                invalidationFrameIndex = NO_FRAME
                invalidationIteration = -1L
                true
            }
        }
        if (didBegin) onAnimationStart?.invoke()
    }

    private fun stopOnDecodeFailure(startTime: TimeMark?) {
        val notifyAnimationEnd = synchronized(frameLock) {
            if (!canDecodeFramesLocked(startTime)) return
            val frame = findBufferedFrameLocked(lastDrawnFrameIndex)
                ?: lastBufferedFrameLocked()
                ?: return
            val wasRunning = animationState.isRunning
            animationState = AnimationState.FAILED
            retainedFrame = frame
            bufferWindowStart = frame.index
            animationStartTime = null
            cancelAnimationJobsLocked()
            wasRunning
        }
        if (notifyAnimationEnd) onAnimationEnd?.invoke()
    }

    private fun cancelAnimationJobsLocked() {
        invalidationJob?.cancel()
        invalidationJob = null
    }

    private fun Canvas.drawRetainedFrame(): Boolean {
        return synchronized(frameLock) {
            when (animationState) {
                AnimationState.STOPPED,
                AnimationState.FAILED,
                -> {
                    retainedFrame?.let { drawImage(it.image, left = 0f, top = 0f) }
                    true
                }
                AnimationState.CLOSED -> true
                AnimationState.IDLE,
                AnimationState.STARTING,
                AnimationState.RUNNING,
                -> false
            }
        }
    }

    /** Returns false if playback stopped or another draw superseded this frame. */
    private fun Canvas.drawFrame(frameIndex: Int, startTime: TimeMark?): Boolean {
        synchronized(frameLock) {
            if (canDecodeFramesLocked(startTime)) bufferWindowStart = frameIndex
        }
        while (true) {
            synchronized(frameLock) {
                // A concurrent draw can move the window while we decode. Retrying a frame
                // outside that window would spin forever because ensureFrame discards it.
                if (!canDecodeFramesLocked(startTime) || bufferWindowStart != frameIndex) {
                    val frame = retainedFrame ?: findBufferedFrameLocked(lastDrawnFrameIndex)
                    frame?.let { drawImage(it.image, left = 0f, top = 0f) }
                    return false
                }
                findBufferedFrameLocked(frameIndex)?.let { frame ->
                    drawImage(frame.image, left = 0f, top = 0f)
                    lastDrawnFrameIndex = frameIndex
                    return true
                }
            }

            try {
                ensureFrame(frameIndex, startTime)
            } catch (exception: Exception) {
                // A failure stops the current playback. If it was superseded, draw the fallback
                // above without failing the new playback.
                if (synchronized(frameLock) { animationStartTime === startTime }) throw exception
            }
        }
    }

    private fun scheduleInvalidation(frameIndex: Int, iteration: Long, startTime: TimeMark) {
        val job = synchronized(frameLock) {
            if (!animationState.isRunning || animationStartTime !== startTime) return
            if (invalidationFrameIndex == frameIndex &&
                invalidationIteration == iteration &&
                invalidationJob?.isActive == true
            ) {
                return
            }

            invalidationJob?.cancel()
            invalidationFrameIndex = frameIndex
            invalidationIteration = iteration
            // Register the job before dispatching it so a concurrent stop/close cannot miss it.
            coroutineScope.launch(start = CoroutineStart.LAZY) {
                // Decode time and dispatcher delays count toward the frame's duration. If decoding
                // crossed a loop boundary, the displayed frame is already due for replacement.
                val elapsedTimeMs = startTime.elapsedNow().inWholeMilliseconds.coerceAtLeast(0L)
                val delayMs = if (elapsedTimeMs / maxDurationMillis == iteration) {
                    cumulativeFrameDurationsMillis[frameIndex] - elapsedTimeMs % maxDurationMillis
                } else {
                    0L
                }
                delay(delayMs.coerceAtLeast(1L).milliseconds)
                synchronized(frameLock) {
                    if (animationState.isRunning && animationStartTime === startTime) invalidateTick++
                }
            }.also {
                invalidationJob = it
            }
        }
        job.start()
    }

    private fun ensureFrame(frameIndex: Int, startTime: TimeMark? = null) {
        try {
            synchronized(frameLock) {
                if (!shouldDecodeFrameLocked(frameIndex, startTime)) return
            }

            synchronized(decodeLock) {
                synchronized(frameLock) {
                    if (!shouldDecodeFrameLocked(frameIndex, startTime)) return
                }

                val decodedImage = decodeFrame(frameIndex)
                val replacedFrame = synchronized(frameLock) {
                    if (canDecodeFramesLocked(startTime) &&
                        isInBufferWindow(frameIndex, bufferWindowStart)
                    ) {
                        addBufferedFrameLocked(Frame(frameIndex, decodedImage))
                    } else {
                        Frame(frameIndex, decodedImage)
                    }
                }
                replacedFrame?.image?.close()
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            stopOnDecodeFailure(startTime)
            throw exception
        }
    }

    private fun canDecodeFramesLocked(startTime: TimeMark?): Boolean {
        // An in-flight decode can finish after stop() or even after a subsequent start().
        return animationState.canDecodeFrames && animationStartTime === startTime
    }

    private fun shouldDecodeFrameLocked(frameIndex: Int, startTime: TimeMark?): Boolean {
        return canDecodeFramesLocked(startTime) &&
            findBufferedFrameLocked(frameIndex) == null &&
            isInBufferWindow(frameIndex, bufferWindowStart)
    }

    private fun addBufferedFrameLocked(frame: Frame): Frame? {
        val replaced = if (bufferedFrames.all { it != null }) {
            val index = bufferedFrames.indexOfFirst {
                it != null && !isInBufferWindow(it.index, bufferWindowStart)
            }
            removeBufferedFrameLocked(index)
        } else {
            null
        }
        bufferedFrames[bufferedFrames.indexOfFirst { it == null }] = frame
        return replaced
    }

    private fun removeBufferedFrameLocked(index: Int): Frame? {
        val frame = bufferedFrames[index]
        // Preserve decode order so failure fallback can retain the newest valid frame.
        for (slot in index until bufferedFrames.lastIndex) {
            bufferedFrames[slot] = bufferedFrames[slot + 1]
        }
        bufferedFrames[bufferedFrames.lastIndex] = null
        return frame
    }

    private fun decodeFrame(frameIndex: Int): SkiaImage {
        codec.readPixels(
            bitmap = workingBitmaps.decode,
            frame = frameIndex,
            priorFrame = priorFrameFor(frameIndex),
        )
        lastDecodedFrameIndex = frameIndex

        return SkiaImage.makeFromBitmap(workingBitmaps.prepareOutput())
    }

    private fun priorFrameFor(frameIndex: Int): Int {
        if (frameIndex <= 0 || lastDecodedFrameIndex !in 0..<frameIndex) return NO_FRAME
        val requiredFrame = requiredFrameIndices[frameIndex]
        if (requiredFrame == NO_FRAME || lastDecodedFrameIndex < requiredFrame) return NO_FRAME
        return if (restorePreviousFrames[lastDecodedFrameIndex]) {
            NO_FRAME
        } else {
            lastDecodedFrameIndex
        }
    }

    private fun isInBufferWindow(
        frameIndex: Int,
        windowStart: Int,
        count: Int = bufferedFrames.size,
    ): Boolean {
        val distance = if (frameIndex >= windowStart) {
            frameIndex.toLong() - windowStart
        } else {
            frameCount.toLong() - windowStart + frameIndex
        }
        return distance < count
    }

    private fun findBufferedFrameLocked(frameIndex: Int): Frame? {
        return bufferedFrames.firstOrNull { it?.index == frameIndex }
    }

    private fun firstBufferedFrameLocked(): Frame? {
        return bufferedFrames.firstOrNull { it != null }
    }

    private fun lastBufferedFrameLocked(): Frame? {
        return bufferedFrames.lastOrNull { it != null }
    }

    private enum class AnimationState(
        val canDecodeFrames: Boolean,
        val isRunning: Boolean,
    ) {
        IDLE(canDecodeFrames = true, isRunning = false),
        STARTING(canDecodeFrames = true, isRunning = true),
        RUNNING(canDecodeFrames = true, isRunning = true),
        STOPPED(canDecodeFrames = false, isRunning = false),
        FAILED(canDecodeFrames = false, isRunning = false),
        CLOSED(canDecodeFrames = false, isRunning = false),
    }

    private class Frame(
        val index: Int,
        val image: SkiaImage,
    )
}

private const val NO_FRAME = -1
