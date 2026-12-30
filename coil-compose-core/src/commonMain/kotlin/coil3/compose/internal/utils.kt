@file:Suppress("NOTHING_TO_INLINE")

package coil3.compose.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isUnspecified
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.fastCoerceIn
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImageModelEqualityDelegate
import coil3.compose.AsyncImagePainter.Companion.DefaultTransform
import coil3.compose.AsyncImagePainter.State
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.ConstraintsSizeResolver
import coil3.compose.LocalAsyncImageModelEqualityDelegate
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.NullRequestDataException
import coil3.size.Dimension
import coil3.size.Scale
import coil3.size.Size as CoilSize
import coil3.size.SizeResolver
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.CoroutineContext
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineDispatcher

/** Create an [ImageRequest] from the [model]. */
@Composable
internal fun requestOf(model: Any?): ImageRequest {
    // Do not refactor this. It's written carefully to optimize Compose's generated code.
    if (model is ImageRequest) {
        return model
    }

    val context = LocalPlatformContext.current
    return remember(context, model) {
        ImageRequest.Builder(context)
            .data(model)
            .build()
    }
}

/** Create an [ImageRequest] with a not-null [SizeResolver] from the [model]. */
@Composable
internal fun requestOfWithSizeResolver(
    model: Any?,
    contentScale: ContentScale,
): ImageRequest {
    // Do not refactor this. It's written carefully to optimize Compose's generated code.
    if (model is ImageRequest && model.defined.sizeResolver != null) {
        return model
    }

    if (model is ImageRequest) {
        val sizeResolver = rememberSizeResolver(contentScale)
        return remember(model, sizeResolver) {
            model.newBuilder()
                .size(sizeResolver)
                .build()
        }
    }

    val context = LocalPlatformContext.current
    val sizeResolver = rememberSizeResolver(contentScale)
    return remember(context, model, sizeResolver) {
        ImageRequest.Builder(context)
            .data(model)
            .size(sizeResolver)
            .build()
    }
}

@Composable
private fun rememberSizeResolver(contentScale: ContentScale): SizeResolver {
    val isNone = contentScale == ContentScale.None
    return remember(isNone) {
        if (isNone) {
            SizeResolver.ORIGINAL
        } else {
            ConstraintsSizeResolver()
        }
    }
}

@Composable
internal fun transformOf(
    placeholder: Painter?,
    error: Painter?,
    fallback: Painter?,
): (State) -> State {
    if (placeholder == null && error == null && fallback == null) {
        return DefaultTransform
    }

    // Wrap the painters so a new painter (e.g. after a light/dark mode change) is drawn without
    // changing the painter's state or restarting the request.
    val placeholderPainter = rememberForwardingPainter(placeholder)
    val errorPainter = rememberForwardingPainter(error)
    val fallbackPainter = rememberForwardingPainter(fallback)
    return remember(placeholderPainter, errorPainter, fallbackPainter) {
        { state ->
            when (state) {
                is State.Loading -> state.withPainter(placeholderPainter)
                is State.Error -> if (state.result.throwable is NullRequestDataException) {
                    state.withPainter(fallbackPainter)
                } else {
                    state.withPainter(errorPainter)
                }
                else -> state
            }
        }
    }
}

private fun State.Loading.withPainter(painter: ForwardingPainter): State {
    return if (painter.painter != null) copy(painter = painter) else this
}

private fun State.Error.withPainter(painter: ForwardingPainter): State {
    return if (painter.painter != null) copy(painter = painter) else this
}

@Composable
internal fun onStateOf(
    onLoading: ((State.Loading) -> Unit)?,
    onSuccess: ((State.Success) -> Unit)?,
    onError: ((State.Error) -> Unit)?,
): ((State) -> Unit)? {
    return if (onLoading != null || onSuccess != null || onError != null) {
        { state ->
            when (state) {
                is State.Loading -> onLoading?.invoke(state)
                is State.Success -> onSuccess?.invoke(state)
                is State.Error -> onError?.invoke(state)
                is State.Empty -> {}
            }
        }
    } else {
        null
    }
}

@Composable
@ReadOnlyComposable
internal inline fun AsyncImageState(
    model: Any?,
    imageLoader: ImageLoader,
) = AsyncImageState(model, LocalAsyncImageModelEqualityDelegate.current, imageLoader)

/** Wrap [AsyncImage]'s unstable arguments to make them stable. */
@Stable
internal class AsyncImageState(
    val model: Any?,
    val modelEqualityDelegate: AsyncImageModelEqualityDelegate,
    val imageLoader: ImageLoader,
) {

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        return other is AsyncImageState &&
            modelEqualityDelegate == other.modelEqualityDelegate &&
            modelEqualityDelegate.equals(model, other.model) &&
            imageLoader == other.imageLoader
    }

    override fun hashCode(): Int {
        var result = modelEqualityDelegate.hashCode()
        result = 31 * result + modelEqualityDelegate.hashCode(model)
        result = 31 * result + imageLoader.hashCode()
        return result
    }
}

@Stable
internal fun ContentScale.toScale() = when (this) {
    ContentScale.Fit, ContentScale.Inside -> Scale.FIT
    else -> Scale.FILL
}

@Stable
internal fun Constraints.toSize(): CoilSize {
    return CoilSize(maxWidth.toDimension(), maxHeight.toDimension())
}

@Stable
internal fun CoilSize.toSize() = Size(
    width = width.let { if (it is Dimension.Pixels) it.px.toFloat() else Float.POSITIVE_INFINITY },
    height = height.let { if (it is Dimension.Pixels) it.px.toFloat() else Float.POSITIVE_INFINITY },
)

@Stable
internal fun Size.toSizeOrNull() = when {
    isUnspecified -> CoilSize.ORIGINAL
    isPositive -> CoilSize(width.toDimension(), height.toDimension())
    else -> null
}

private fun Int.toDimension(): Dimension {
    return if (this != Int.MAX_VALUE) Dimension(this) else Dimension.Undefined
}

private fun Float.toDimension(): Dimension {
    return if (isFinite()) Dimension(roundToInt()) else Dimension.Undefined
}

// fastCoerceIn tolerates inverted constraints (min > max); coerceIn would throw. See #3459.
internal fun Constraints.constrainWidth(width: Float) =
    width.fastCoerceIn(minWidth.toFloat(), maxWidth.toFloat())

internal fun Constraints.constrainHeight(height: Float) =
    height.fastCoerceIn(minHeight.toFloat(), maxHeight.toFloat())

internal inline fun Float.takeOrElse(block: () -> Float) = if (isFinite()) this else block()

internal fun Size.toIntSize() = IntSize(width.roundToInt(), height.roundToInt())

internal val Size.isPositive get() = width >= 0.5 && height >= 0.5

internal val CoroutineContext.dispatcher: CoroutineDispatcher?
    get() = get(ContinuationInterceptor) as? CoroutineDispatcher

@ReadOnlyComposable
@Composable
internal fun previewHandler(): AsyncImagePreviewHandler? {
    // Do not refactor this. It's written carefully to optimize Compose's generated code.
    if (!LocalInspectionMode.current) return null
    return LocalAsyncImagePreviewHandler.current
}

internal val UseMinConstraintsMeasurePolicy = MeasurePolicy { _, constraints ->
    layout(constraints.minWidth, constraints.minHeight) {}
}

internal val ZeroConstraints = Constraints(maxWidth = 0, maxHeight = 0)

internal fun validateRequest(request: ImageRequest) {
    when (request.data) {
        is ImageRequest.Builder -> unsupportedData(
            name = "ImageRequest.Builder",
            description = "Did you forget to call ImageRequest.Builder.build()?",
        )
        is ImageBitmap -> unsupportedData("ImageBitmap")
        is ImageVector -> unsupportedData("ImageVector")
        is Painter -> unsupportedData("Painter")
    }
    validateRequestProperties(request)
}

private fun unsupportedData(
    name: String,
    description: String = "If you wish to display this $name, use androidx.compose.foundation.Image.",
): Nothing = throw IllegalArgumentException("Unsupported type: $name. $description")

/** Validate platform-specific properties of an [ImageRequest]. */
internal expect fun validateRequestProperties(request: ImageRequest)
