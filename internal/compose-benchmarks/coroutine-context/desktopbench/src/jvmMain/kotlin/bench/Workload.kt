@file:OptIn(coil3.annotation.DelicateCoilApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package bench

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.EventListener
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.compose.*
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo
import java.security.MessageDigest

class Workload(val mode: String) {
    private var draws = 0L
    private var rows = 0L
    private var slots = 0L
    private var hits = 0L
    private var misses = 0L
    private var factories = 0
    private val context = PlatformContext.INSTANCE
    private val loader = ImageLoader.Builder(context).memoryCache {
        MemoryCache.Builder().maxSizeBytes(32L * 1024 * 1024).build()
    }.eventListener(object : EventListener() {
        override fun onSuccess(request: ImageRequest, result: SuccessResult) {
            if (result.dataSource == DataSource.MEMORY_CACHE) hits++ else misses++
        }
        override fun onError(request: ImageRequest, result: ErrorResult) {
            misses++
            throw result.throwable
        }
    }).build()
    private val keys = List(112) { "https://example.com/$it.jpg" }
    private val models = keys.mapIndexed { i, key ->
        val bitmap = Bitmap()
        check(bitmap.allocPixels(ImageInfo.makeN32Premul(192, 192)))
        bitmap.erase(java.awt.Color.HSBtoRGB((43 * i % 360) / 360f, .58f, .8f))
        bitmap.setImmutable()
        loader.memoryCache!![MemoryCache.Key(key)] = MemoryCache.Value(bitmap.asImage())
        ImageRequest.Builder(context).data(key).memoryCacheKey(key).build()
    }
    private val copies = models.map { it.newBuilder().build() }
    private val strings = mode.endsWith("String")
    private val active: List<Any> = if (strings) keys else models
    private val list = LazyListState()
    private val tick = mutableIntStateOf(0)
    private val retained = mode.startsWith("reuse")
    private val change = mode.startsWith("change")
    private val fast = mode.startsWith("fast")
    private val focus = mode.startsWith("focus") || retained || change
    private val step = if (fast) 144f else 24f
    private val count = if (change) 8 else 96
    private val layer = Modifier.graphicsLayer().drawWithContent { draws++; drawContent() }
    private val fade = mode.startsWith("fade")
    private val thumb = Modifier.size(64.dp).drawWithContent { draws++; drawContent() }
    private val scene = ImageComposeScene(if (focus) 8 else 412, if (focus) 8 else 924, Density(1f)) {
        setSingletonImageLoaderFactory { factories++; loader }
        if (focus) {
            val phase = tick.intValue
            val inputs = if (mode.endsWith("Equal") && phase % 2 == 1) copies else active
            Box {
                Box(if (retained) layer else Modifier) {
                    repeat(count) { i ->
                        rows++
                        val model = inputs[if (change) i + (phase % 2) * count else i]
                        AsyncImage(model, null)
                    }
                }
                Spacer(Modifier.size(2.dp).background(Color.Blue.copy(alpha = .3f + .01f * (phase % 70))))
            }
        } else {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                items(active.size, key = { it }) { i ->
                    rows++
                    val alpha = if (fade) {
                        val y = (i - list.firstVisibleItemIndex) * 80 - list.firstVisibleItemScrollOffset
                        (y / 48f).coerceIn(.4f, 1f)
                    } else 1f
                    Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(thumb, propagateMinConstraints = true) {
                            val model = active[i]
                            AsyncImage(model, null)
                        }
                        BasicText("Image $i", Modifier.padding(start = 16.dp).graphicsLayer(alpha = alpha))
                    }
                }
            }
        }
    }
    private var time = 0L
    private var cycles = 0
    private var signatures = ""
    private fun render(sample: Boolean) {
        time += 16_666_667L
        scene.render(time).use { frame ->
            if (sample) {
                frame.encodeToData()!!.use { data ->
                    val hash = MessageDigest.getInstance("SHA-256").digest(data.bytes)
                    signatures += java.util.HexFormat.of().formatHex(hash) + " "
                }
            }
        }
    }
    init {
        repeat(12) { render(false) }
        check(factories == 1 && misses == 0L && hits >= (if (focus) count else 12)) {
            "initial $mode: factories=$factories misses=$misses hits=$hits"
        }
        repeat(2) { motion(false) }
        motion(true)
        check(signatures.trim().split(" ").distinct().size >= 3)
        println("PIXELS $mode $signatures")
        reset()
    }
    private fun motion(verify: Boolean) {
        repeat(80) { i ->
            if (focus) tick.intValue++ else {
                val delta = if (i < 40) step else -step
                check(list.dispatchRawDelta(delta) == delta)
            }
            render(verify && (i == 0 || i == 19 || i == 39 || i == 79))
            if (!focus) check(list.firstVisibleItemIndex * 80 + list.firstVisibleItemScrollOffset ==
                step.toInt() * (if (i < 40) i+1 else 79-i))
        }
    }
    fun cycle(): Long {
        motion(false)
        cycles++
        return rows + draws + hits
    }
    fun reset() {
        draws = 0; rows = 0; hits = 0; slots = 0; cycles = 0
    }
    fun verify() {
        check(cycles > 0 && factories == 1 && misses == 0L)
        if (change) check(hits == 640L * cycles && rows == hits)
        else if (focus) check(hits == 0L && rows == cycles * 7680L)
        else check(hits > 0 && rows > 0)
        if (retained) check(draws == 0L) { "unexpected layer redraws $draws" }
        println("COUNTERS $mode $cycles $rows $draws $hits $slots $misses $factories")
    }
    fun close() {
        scene.close()
        SingletonImageLoader.reset()
        loader.shutdown()
    }
}
