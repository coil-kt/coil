package coil3.compose

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.ThreadContextElement
import kotlinx.coroutines.job

/**
 * A one-shot barrier that blocks a worker coroutine until [releaseAndWait] is called
 * from another thread, then waits for the worker's job to complete.
 */
@OptIn(ExperimentalAtomicApi::class)
internal class CoroutineBarrier : ThreadContextElement<Boolean> {
    override val key = object : CoroutineContext.Key<CoroutineBarrier> {}
    private val initialJob = AtomicReference<Job?>(null)
    private val start = CountDownLatch(1)
    private val finished = CountDownLatch(1)

    override fun updateThreadContext(context: CoroutineContext): Boolean {
        initialJob.compareAndSet(null, context.job)
        return start.await(10, TimeUnit.SECONDS)
    }

    override fun restoreThreadContext(context: CoroutineContext, oldState: Boolean) {
        // Nested jobs and suspensions can restore the thread context before the initial job ends.
        if (oldState && context.job === initialJob.load() && context.job.isCompleted) {
            finished.countDown()
        }
    }

    fun releaseAndWait() {
        start.countDown()
        check(finished.await(10, TimeUnit.SECONDS)) { "Timed out waiting for the coroutine" }
    }
}
