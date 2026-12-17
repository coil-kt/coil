package coil3.compose

import coil3.Image
import coil3.SingletonImageLoader
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.size.Size
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.ResourceEnvironment
import org.jetbrains.compose.resources.getDrawableResourceBytes
import org.jetbrains.compose.resources.getSystemResourceEnvironment

/**
 * Decode [resource] with the singleton image loader and use it when the request fails.
 * The resource format must be supported by the loader's registered decoders.
 */
suspend fun ImageRequest.Builder.error(
    resource: DrawableResource,
    environment: ResourceEnvironment = getSystemResourceEnvironment(),
): ImageRequest.Builder = error(loadDrawableResource(resource, environment))

/**
 * Decode [resource] with the singleton image loader and use it when the request's data is null.
 * The resource format must be supported by the loader's registered decoders.
 */
suspend fun ImageRequest.Builder.fallback(
    resource: DrawableResource,
    environment: ResourceEnvironment = getSystemResourceEnvironment(),
): ImageRequest.Builder = fallback(loadDrawableResource(resource, environment))

private suspend fun ImageRequest.Builder.loadDrawableResource(
    resource: DrawableResource,
    environment: ResourceEnvironment,
): Image {
    val context = build().context
    val request = ImageRequest.Builder(context)
        .data(getDrawableResourceBytes(environment, resource))
        .size(Size.ORIGINAL)
        .build()
    return when (val result = SingletonImageLoader.get(context).execute(request)) {
        is SuccessResult -> result.image
        is ErrorResult -> throw result.throwable
    }
}
