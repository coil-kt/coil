package coil3.compose.internal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.layout.ContentScale
import coil3.compose.ConstraintsSizeResolver
import coil3.request.ImageRequest
import coil3.size.SizeResolver

@Composable
fun measureRequest(model: Any, sized: Boolean, saved: Array<ImageRequest?>, initial: Boolean): Long {
    val start = System.nanoTime()
    if (sized) {
        repeat(saved.size) { i ->
            val r = requestOfWithSizeResolver(model, ContentScale.Crop)
            if (initial) saved[i] = r else check(r === saved[i])
        }
    } else {
        repeat(saved.size) { i ->
            val r = requestOf(model)
            if (initial) saved[i] = r else check(r === saved[i])
        }
    }
    return System.nanoTime() - start
}

@Composable
fun verifySwitch(model: Any, scale: ContentScale, custom: ImageRequest, nextMarker: () -> Any): Any {
    val direct = requestOf(model)
    if (model is ImageRequest) check(direct === model) else check(direct.data == model)
    val sized = requestOfWithSizeResolver(model, scale)
    check(sized.data == direct.data)
    when {
        model === custom -> check(sized === custom)
        scale == ContentScale.None -> check(sized.sizeResolver === SizeResolver.ORIGINAL)
        else -> check(sized.sizeResolver is ConstraintsSizeResolver)
    }
    return remember { nextMarker() }
}
