package coil3.util

import coil3.PlatformContext
import coil3.request.ImageRequest

inline fun createRequest(
    context: PlatformContext,
    builder: ImageRequest.Builder.() -> Unit = {},
): ImageRequest = ImageRequest.Builder(context).data(Unit).apply(builder).build()
