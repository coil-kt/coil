# GIFs

Coil supports animated GIFs and WebP images on Android, JVM desktop, and supported native
targets. Animated HEIF images are also supported on Android 30 and above.

To add GIF support, import the extension library:

```kotlin
implementation("io.coil-kt.coil3:coil-gif:3.7.0")
```

And that's it! The `ImageLoader` will automatically detect any animated images using their file headers and decode them correctly.

## Platform Support

| Decoder | Platforms | Formats |
|---------|-----------|---------|
| `AnimatedImageDecoder` | Android 28+ | GIF, WebP, HEIF (API 30+) |
| `GifDecoder` | Android (all versions) | GIF only |
| `AnimatedSkiaImageDecoder` | JVM desktop, iOS, macOS, tvOS, Linux native | GIF, WebP |

## Usage

To register the decoder manually, add the platform's factory to your image loader.

```kotlin
val imageLoader = ImageLoader.Builder(context)
    .components {
        add(AnimatedImageDecoderFactory())
    }
    .build()
```

## Transformations

To transform the pixel data of each frame of an animated image, see [AnimatedTransformation](/coil/api/coil-gif/coil3.gif/-animated-transformation).

## Notes

- `GifDecoder` supports all Android API levels but is slower than `AnimatedImageDecoder`.
- `AnimatedImageDecoder` is powered by Android's [ImageDecoder](https://developer.android.com/reference/android/graphics/ImageDecoder) API (API 28+) and supports animated WebP and HEIF (API 30+).
- `AnimatedSkiaImageDecoder` uses Skia for decoding. It buffers up to `bufferedFramesCount` decoded frames (two by default) and prefetches upcoming frames after a draw. Single-frame GIFs are decoded to a `BitmapImage` and release the encoded data immediately.
- On JVM desktop and Kotlin/Native, playback starts on the first draw. Compose observes frame changes automatically. Outside Compose, schedule redraws yourself.
- On JVM desktop and Kotlin/Native, the decoder reuses frame pixels. Use `image.toBitmap()` to keep an independent copy of the current animated frame.
- JavaScript and WebAssembly targets are not supported.
