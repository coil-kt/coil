import coil3.ComponentRegistry
import coil3.annotation.InternalCoilApi
import coil3.fetch.Fetcher
import coil3.util.mapNotNullIndices
import kotlin.experimental.ExperimentalObjCRefinement
import kotlin.native.HiddenFromObjC
import kotlin.reflect.KClass

// https://youtrack.jetbrains.com/issue/KT-85981
@InternalCoilApi
@OptIn(ExperimentalObjCRefinement::class)
@HiddenFromObjC
fun ComponentRegistry.Builder.addFetcherFactories(
    factory: () -> List<Pair<*, *>>,
) = addFetcherFactories {
    factory().mapNotNullIndices { (fetcher, type) ->
        if (fetcher is Fetcher.Factory<*> && type is KClass<*>) fetcher to type else null
    }
}
