package coil3.gif

object AnimatedImageDecoderUtils {

    /**
     * Pass to [repeatCount] to repeat the animation indefinitely.
     */
    const val REPEAT_INFINITE = -1

    /**
     * Pass to [repeatCount] to repeat according to the file's encoded LoopCount metadata.
     *
     * Supported by `AnimatedImageDecoder` and `AnimatedSkiaImageDecoder`. The legacy Android
     * `GifDecoder` used below API 28 cannot read loop counts and repeats indefinitely.
     */
    const val ENCODED_LOOP_COUNT = -2
}
