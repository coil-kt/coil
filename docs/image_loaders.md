# Image Loaders

`ImageLoader`s are [service objects](https://publicobject.com/2019/06/10/value-objects-service-objects-and-glue/) that execute [`ImageRequest`](image_requests.md)s. They handle caching, data fetching, image decoding, request management, memory management, and more.

Coil performs best when you create a single `ImageLoader` and share it throughout your app. This is because each `ImageLoader` has its own memory cache, disk cache, and `OkHttpClient`.

## Singleton

The default `io.coil-kt.coil3:coil` artifact comes with a singleton `ImageLoader`. Coil creates this `ImageLoader` lazily. It can be configured a number of ways:

```kotlin
// The setSafe method ensures that it won't overwrite an
// existing image loader that's been created.
SingletonImageLoader.setSafe {
    ImageLoader.Builder(context)
        .crossfade(true)
        .build()
}

// An alias of SingletonImageLoader.setSafe that's useful for
// Compose Multiplatform apps.
setSingletonImageLoaderFactory { context ->
    ImageLoader.Builder(context)
        .crossfade(true)
        .build()
}

// Should only be used in tests. If you call this method
// multiple times it will create multiple image loaders.
SingletonImageLoader.setUnsafe {
    ImageLoader.Builder(context)
        .crossfade(true)
        .build()
}

// On Android you can implement SingletonImageLoader.Factory on your
// Application class to have it create the singleton image loader.
class CustomApplication : SingletonImageLoader.Factory {
    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .crossfade(true)
            .build()
    }
}
```

**In all cases ensure the above methods should be invoked as soon as possible when your app starts (i.e. inside `Application.onCreate` or inside `MainActivity.onCreate` if your app is only a single `Activity`.)**

## Dependency injection

If you have a larger app or want to manage your own `ImageLoaders` you can depend on `io.coil-kt.coil3:coil-core` instead of `io.coil-kt.coil3:coil`.

This route makes scoping the lifecycle of a fake `ImageLoader` much easier and will overall make testing easier.

## Caching

Each `ImageLoader` keeps a memory cache of recently decoded `Bitmap`s as well as a disk cache for any images loaded from the Internet. Both can be configured when creating an `ImageLoader`:

```kotlin
val imageLoader = ImageLoader.Builder(context)
    .memoryCache {
        MemoryCache.Builder()
            .maxSizePercent(context, 0.25)
            .build()
    }
    .diskCache {
        DiskCache.Builder()
            .directory(context.cacheDir.resolve("image_cache"))
            .maxSizePercent(0.02)
            .build()
    }
    .build()
```

You can access items in the memory and disk caches using their keys, which are returned in an `ImageResult` after an image is loaded. The `ImageResult` is returned by `ImageLoader.execute` or in `ImageRequest.Listener.onSuccess` and `ImageRequest.Listener.onError`.

### Memory cache size

On Android, the memory cache's default max size is 20% of the app's available memory (`ActivityManager.memoryClass`, or `ActivityManager.largeMemoryClass` if the app sets `android:largeHeap`) and 15% on low-RAM devices. Because these values grow with the device's heap size, apps that only display a few images at a time can set a fixed size with `MemoryCache.Builder.maxSizeBytes` instead.

The memory cache holds strong references to recently loaded images up to its max size. It also holds weak references to images that were removed from the cache but are still referenced elsewhere (e.g. by an `ImageView` or `AsyncImage`). These weak references don't count towards the cache's size. Coil doesn't recycle bitmaps: removing an image from the memory cache lets the garbage collector free it once nothing else references it.

### Reducing memory usage in the background

On Android, `memoryCacheMaxSizePercentWhileInBackground` reduces the memory cache's max size while the app's UI isn't visible:

```kotlin
val imageLoader = ImageLoader.Builder(context)
    // Release the memory cache's strong references while the app is in the background.
    .memoryCacheMaxSizePercentWhileInBackground(0.0)
    .build()
```

`0.0` frees the most memory. A small value such as `0.25` keeps a few recently used images in memory so returning to the app quickly doesn't have to decode them again. The original max size is restored when one of the app's activities starts, and the memory cache is cleared if the app receives `TRIM_MEMORY_BACKGROUND`.
