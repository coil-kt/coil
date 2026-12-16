# Getting Started

## Compose UI

A typical Compose UI project will want to import:

```kotlin
implementation("io.coil-kt.coil3:coil-compose:3.7.0")
implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
```

After that's imported you can load images from the network using `AsyncImage`:

```kotlin
AsyncImage(
    model = "https://example.com/image.jpg",
    contentDescription = null,
)
```

!!! Note
    OkHttp supports Android and desktop JVM. For shared networking code that also targets iOS or the web, see [Ktor network engines](network.md#ktor-network-engines).

## Android Views

If you use Android Views instead of Compose UI import:

```kotlin
implementation("io.coil-kt.coil3:coil:3.7.0")
implementation("io.coil-kt.coil3:coil-network-okhttp:3.7.0")
```

After that's imported you can load images from the network using the `ImageView.load` extension function:

```kotlin
imageView.load("https://example.com/image.jpg")
```

## Swift

The `coil` and `coil-core` modules export their APIs to Swift. Build the experimental Swift package from the repository root on a Mac with Xcode installed.

```shell
./gradlew :coil:assembleReleaseSwiftPackage
```

In Xcode, add `coil/build/swift/Release` as a local package and select the `Coil` product. The package supports arm64 devices and simulators on iOS 18.5+ and tvOS 18.5+, and Apple silicon Macs on macOS 26+.

```swift
import Coil
import Foundation

let url = URL(string: "https://example.com/image.jpg")!
let image = try await ImageLoader.shared.image(from: url)

let request = ImageRequest(url: url, size: CGSize(width: 120, height: 120), scale: .fill)
let thumbnail = try await ImageLoader.shared.image(for: request)
```

The loader returns a `UIImage` on iOS and tvOS or an `NSImage` on macOS. It accepts network, file, and data URLs. Network requests use Ktor's Darwin engine. Loading failures throw an error and cancelling the Swift task cancels the request.

Sizes are in pixels. Both scale modes preserve the aspect ratio. The default `.fit` keeps the whole image within the requested size. Use `.fill` to cover the requested size and crop the result in your view.

For more options, `makeBuilder()` gives you the Kotlin builders exported by `CoilCore`. You can pass a built request directly to the loader.

```swift
let loader = ImageLoader.makeBuilder().build()
let customRequest = try ImageRequest(url: url).makeBuilder()
    .memoryCacheKey(key: "avatar")
    .build()
let avatar = try await loader.image(for: customRequest)
```

!!! Note
    Swift export cannot represent the nested generic types in `Extras.Builder` and `ComponentRegistry.Builder.addFetcherFactories`. These declarations are hidden from Swift and Objective-C. They remain available in Kotlin.

## Configuring the singleton ImageLoader

By default, Coil includes a singleton `ImageLoader`. The `ImageLoader` executes incoming `ImageRequest`s by fetching, decoding, caching, and returning the result. You don't need to configure your `ImageLoader`; if you don't Coil will create the singleton `ImageLoader` with the default configuration.

You can configure it a number of ways (**choose only one**):

- Call `setSingletonImageLoaderFactory` near the entrypoint to your app (the root `@Composable` of your app). **This works best for Compose Multiplatform apps.**

```kotlin
setSingletonImageLoaderFactory { context ->
    ImageLoader.Builder(context)
        .crossfade(true)
        .build()
}
```

- Implement `SingletonImageLoader.Factory` on your [`Application`](https://developer.android.com/reference/android/app/Application) in Android. **This works best for Android apps.**

```kotlin
class CustomApplication : Application(), SingletonImageLoader.Factory {
    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .crossfade(true)
            .build()
    }
}
```

- Call `SingletonImageLoader.setSafe` near the entrypoint to your app (e.g. in `Application.onCreate` on Android). This is the most flexible.

```kotlin
SingletonImageLoader.setSafe { context ->
    ImageLoader.Builder(context)
        .crossfade(true)
        .build()
}
```

!!! Note
    If you are writing a library that depends on Coil you should NOT get/set the singleton `ImageLoader`. Instead, you should depend on `io.coil-kt.coil3:coil-core`, create your own `ImageLoader`, and pass it around manually. If you set the singleton `ImageLoader` in your library you could be overwriting the `ImageLoader` set by the app using your library if they also use Coil.

## Images

To support multiplatform rendering, Coil 3.x uses a custom `coil3.Image` class. It replaces Android's `Drawable`, but is fully interoperable with it:

```kotlin
val drawable = image.asDrawable(resources)
val image = drawable.asImage()
```

Coil also defines a `coil3.Bitmap` class, which is a type alias for `android.graphics.Bitmap` on Android or `org.jetbrains.skia.Bitmap` on non-Android platforms:

```kotlin
val bitmap = image.toBitmap()
val image = bitmap.asImage()
```

It's also interoperable with Compose UI's `Painter` class. This extension function requires importing the `coil-compose-core` artifact:

```kotlin
val painter = image.asPainter(LocalPlatformContext.current)
```

!!! Note
    `Painter`s can't be converted to `Image`s as painters can only be rendered inside a composition whereas `Image`s must be able to be rendered on any `Canvas`.

## Artifacts

Here's a list of the main artifacts Coil has published to `mavenCentral()`:

* `io.coil-kt.coil3:coil`: The default artifact which depends on `io.coil-kt.coil3:coil-core`. It includes a singleton `ImageLoader` and related extension functions.
* `io.coil-kt.coil3:coil-core`: A subset of `io.coil-kt.coil3:coil` which **does not** include the singleton `ImageLoader` and related extension functions.
* `io.coil-kt.coil3:coil-compose`: The default [Compose UI](https://www.jetbrains.com/compose-multiplatform/) artifact which depends on `io.coil-kt.coil3:coil` and `io.coil-kt.coil3:coil-compose-core`. It includes overloads for `AsyncImage`, `rememberAsyncImagePainter`, and `SubcomposeAsyncImage` that use the singleton `ImageLoader`.
* `io.coil-kt.coil3:coil-compose-core`: A subset of `io.coil-kt.coil3:coil-compose` which does not include functions that depend on the singleton `ImageLoader`.
* `io.coil-kt.coil3:coil-network-core` provides `NetworkClient` and `NetworkFetcher` for integrating a custom networking library. See [Network Images](network.md).
* `io.coil-kt.coil3:coil-network-okhttp`: Includes support for fetching images from the network using [OkHttp](https://github.com/square/okhttp).
* `io.coil-kt.coil3:coil-network-ktor2`: Includes support for fetching images from the network using [Ktor 2](https://github.com/ktorio/ktor).
* `io.coil-kt.coil3:coil-network-ktor3`: Includes support for fetching images from the network using [Ktor 3](https://github.com/ktorio/ktor).
* `io.coil-kt.coil3:coil-network-httpengine`: Includes support for fetching images from the network using Android's [HttpEngine](https://developer.android.com/reference/android/net/http/HttpEngine). Requires Android API 34 or higher, or S SDK Extension 7 or higher on Android API 31–33.
* `io.coil-kt.coil3:coil-network-cache-control`: Includes support for respecting [`Cache-Control` headers](https://developer.mozilla.org/en-US/docs/Web/HTTP/Headers/Cache-Control) when fetching images from the network.
* `io.coil-kt.coil3:coil-gif`: Includes two [decoders](/coil/api/coil-core/coil3.decode/-decoder) to support decoding GIFs. See [GIFs](gifs.md) for more details.
* `io.coil-kt.coil3:coil-svg`: Includes a [decoder](/coil/api/coil-core/coil3.decode/-decoder) to support decoding SVGs. See [SVGs](svgs.md) for more details.
* `io.coil-kt.coil3:coil-video`: Includes a [decoder](/coil/api/coil-core/coil3.decode/-decoder) to support decoding frames from [any of Android's supported video formats](https://developer.android.com/guide/topics/media/media-formats#video-codecs). See [videos](videos.md) for more details.
* `io.coil-kt.coil3:coil-test`: Includes classes to support testing. See [testing](testing.md) for more details.
* `io.coil-kt.coil3:coil-lint` provides Coil's Android lint checks. The Android variant of `coil-core` bundles these checks automatically.
* `io.coil-kt.coil3:coil-bom`: Includes a [bill of materials](https://docs.gradle.org/7.2/userguide/platforms.html#sub:bom_import). Importing `coil-bom` allows you to depend on other Coil artifacts without specifying a version.
* `io.coil-kt.coil3:coil-version-catalog` provides type-safe Gradle dependency aliases for Coil libraries. Import it in `settings.gradle` or `settings.gradle.kts`. See [Gradle version catalogs](https://docs.gradle.org/current/userguide/version_catalogs.html).
