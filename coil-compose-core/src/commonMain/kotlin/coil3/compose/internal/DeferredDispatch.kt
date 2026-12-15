package coil3.compose.internal

import kotlin.coroutines.Continuation
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.startCoroutine
import kotlinx.atomicfu.atomic
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.launch

/**
 * Launch [block] and defer dispatching until the context's [CoroutineDispatcher] changes.
 */
internal fun CoroutineScope.launchWithDeferredDispatch(
    block: suspend CoroutineScope.() -> Unit,
): Job {
    val originalDispatcher = when (val interceptor = coroutineContext[ContinuationInterceptor]) {
        null -> Dispatchers.Unconfined
        is CoroutineDispatcher -> interceptor
        else -> InterceptorDispatcher(interceptor)
    }
    if (originalDispatcher == Dispatchers.Unconfined) {
        return launch(
            context = Dispatchers.Unconfined,
            start = CoroutineStart.UNDISPATCHED,
            block = block,
        )
    } else {
        return CoroutineScope(DeferredDispatchCoroutineContext(coroutineContext)).launch(
            context = DeferredDispatchCoroutineDispatcher(originalDispatcher),
            start = CoroutineStart.UNDISPATCHED,
            block = block,
        )
    }
}

/**
 * Compose UI tests wrap their dispatcher in a [ContinuationInterceptor]. Resume through that
 * interceptor after a dispatcher change, while still resolving layout constraints immediately.
 */
private class InterceptorDispatcher(
    private val interceptor: ContinuationInterceptor,
) : CoroutineDispatcher() {
    override fun dispatch(context: CoroutineContext, block: Runnable) {
        val completion = Continuation<Unit>(context + interceptor) { it.getOrThrow() }
        suspend { block.run() }.startCoroutine(completion)
    }
}

/**
 * A special [CoroutineContext] implementation that automatically enables
 * [DeferredDispatchCoroutineDispatcher] dispatching if the context's [CoroutineDispatcher] changes.
 */
private class DeferredDispatchCoroutineContext(
    context: CoroutineContext,
) : ForwardingCoroutineContext(context) {

    override fun newContext(
        old: CoroutineContext,
        new: CoroutineContext,
    ): ForwardingCoroutineContext {
        val oldDispatcher = old.dispatcher
        val newDispatcher = new.dispatcher
        if (oldDispatcher is DeferredDispatchCoroutineDispatcher && oldDispatcher != newDispatcher) {
            oldDispatcher.unconfined = false
        }

        return DeferredDispatchCoroutineContext(new)
    }
}

/**
 * A [CoroutineDispatcher] that delegates to [Dispatchers.Unconfined] while [unconfined] is true
 * and [delegate] when [unconfined] is false.
 */
private class DeferredDispatchCoroutineDispatcher(
    private val delegate: CoroutineDispatcher,
) : CoroutineDispatcher() {
    private val _unconfined = atomic(true)
    var unconfined by _unconfined

    private val currentDispatcher: CoroutineDispatcher
        get() = if (_unconfined.value) Dispatchers.Unconfined else delegate

    override fun isDispatchNeeded(context: CoroutineContext): Boolean {
        return currentDispatcher.isDispatchNeeded(context)
    }

    override fun limitedParallelism(parallelism: Int, name: String?): CoroutineDispatcher {
        return currentDispatcher.limitedParallelism(parallelism, name)
    }

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        currentDispatcher.dispatch(context, block)
    }

    @InternalCoroutinesApi
    override fun dispatchYield(context: CoroutineContext, block: Runnable) {
        currentDispatcher.dispatchYield(context, block)
    }

    override fun toString(): String {
        return "DeferredDispatchCoroutineDispatcher(delegate=$delegate)"
    }
}
