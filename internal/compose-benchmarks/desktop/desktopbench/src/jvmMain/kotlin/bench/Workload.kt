@file:OptIn(coil3.annotation.DelicateCoilApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package bench

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.asImage
import coil3.compose.*
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ImageInfo
import java.security.MessageDigest

class Workload(val mode: String) {
    private val context = PlatformContext.INSTANCE
    private val loader = ImageLoader.Builder(context).memoryCache {
        MemoryCache.Builder().maxSizeBytes(32L * 1024 * 1024).build()
    }.build()
    private var draws = 0L
    private var rows = 0L
    private var slots = 0L
    private var hits = 0L
    private var misses = 0L
    private var factories = 0
    private val models = List(112) { i ->
        val bitmap = Bitmap()
        check(bitmap.allocPixels(ImageInfo.makeN32Premul(192, 192)))
        bitmap.erase(java.awt.Color.HSBtoRGB((43 * i % 360) / 360f, .58f, .8f))
        bitmap.setImmutable()
        val key = "image$i"
        loader.memoryCache!![MemoryCache.Key(key)] = MemoryCache.Value(bitmap.asImage())
        ImageRequest.Builder(context).data(key).memoryCacheKey(key)
            .listener(onSuccess = { _, r ->
                if (r.dataSource == DataSource.MEMORY_CACHE) hits++ else misses++
            }, onError = { _, r -> misses++; throw r.throwable }).build()
    }
    private val placeholder = ColorPainter(Color.Gray)
    private val callback: (AsyncImagePainter.State.Success) -> Unit = {
        check(it.result.dataSource == DataSource.MEMORY_CACHE)
    }
    private val thumb = Modifier.size(64.dp).drawWithContent { draws++; drawContent() }
    private val tile = Modifier.size(60.dp).graphicsLayer().drawWithContent { draws++; drawContent() }
    private val list = LazyListState()
    private val tick = mutableIntStateOf(0)
    private val grid = mode == "grid" || mode == "churn" || mode == "defer"
    private val scene = ImageComposeScene(412, 924, Density(1f)) {
        setSingletonImageLoaderFactory { factories++; loader }
        if (grid) {
            Column {
                repeat(10) { y ->
                    Row {
                        repeat(6) { x ->
                            val i = 6*y + x
                            Box(Modifier.size(66.dp)) {
                                rows++
                                val phase = if (mode == "defer") 0 else tick.intValue
                                val index = if (mode == "churn") (i + 12 * (phase / 5) + 12 * (if (i % 5 < phase % 5) 1 else 0)) % models.size else i
                                AsyncImage(model = models[index], contentDescription = null, modifier = tile,
                                    placeholder = placeholder, onSuccess = callback)
                                val bar = Modifier.align(Alignment.BottomStart).size(58.dp, 4.dp)
                                if (mode == "defer") {
                                    Spacer(bar.drawBehind {
                                        drawRect(Color.Blue, alpha = .3f + .01f * ((tick.intValue + i) % 70))
                                    })
                                } else {
                                    Spacer(bar.graphicsLayer(alpha = .3f + .01f * ((phase + i) % 70))
                                        .background(Color.Blue))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize()) {
                items(models.size, key = { it }) { i ->
                    rows++
                    val alpha = if (mode == "plain") 1f else {
                        val y = (i - list.firstVisibleItemIndex) * 80 - list.firstVisibleItemScrollOffset
                        (y / 48f).coerceIn(.4f, 1f)
                    }
                    Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        when (mode) {
                            "sub" -> SubcomposeAsyncImage(model = models[i], contentDescription = null,
                                modifier = thumb, contentScale = ContentScale.Crop,
                                success = { slots++; SubcomposeAsyncImageContent() }, onSuccess = callback)
                            "painter" -> Image(painter = rememberAsyncImagePainter(model = models[i],
                                placeholder = placeholder, onSuccess = callback), contentDescription = null,
                                modifier = thumb, contentScale = ContentScale.Crop)
                            else -> AsyncImage(model = models[i], contentDescription = null, modifier = thumb,
                                contentScale = ContentScale.Crop,
                                placeholder = if (mode == "bare" || mode == "callback") null else placeholder,
                                onSuccess = if (mode == "bare" || mode == "placeholder") null else callback)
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
    val nanos = LongArray(80)
    private val step = if (mode == "fast") 160 else 24
    init {
        repeat(12) { render(false) }
        check(factories == 1 && misses == 0L && hits >= (if (grid) 60 else 12)) {
            "initial $mode: factories=$factories misses=$misses hits=$hits"
        }
        repeat(2) { motion(false) }
        motion(true)
        check(signatures.trim().split(" ").distinct().size >= 3) { "Static output: $mode" }
        println("PIXELS $mode $signatures")
        reset()
    }
    private fun motion(verify: Boolean) {
        repeat(80) { i ->
            val start = System.nanoTime()
            if (grid) {
                tick.intValue++
            } else {
                val delta = if (i < 40) step.toFloat() else -step.toFloat()
                check(list.dispatchRawDelta(delta) == delta)
            }
            render(verify && (i == 0 || i == 19 || i == 39 || i == 79))
            if (!grid) check(list.firstVisibleItemIndex * 80 + list.firstVisibleItemScrollOffset ==
                step * (if (i < 40) i+1 else 79-i))
            nanos[i] = System.nanoTime() - start
        }
    }
    fun cycle(): Long {
        motion(false)
        cycles++
        return rows + draws + hits + slots
    }
    fun reset() {
        draws = 0; rows = 0; hits = 0; slots = 0; cycles = 0
    }
    fun verify() {
        check(cycles > 0 && factories == 1 && misses == 0L)
        if (grid) {
            check(hits == (if (mode == "churn") cycles * 960L else 0L) && rows == (if (mode == "defer") 0L else cycles * 4800L)) {
                "$mode rows=$rows hits=$hits cycles=$cycles"
            }
        } else check(hits > 0 && rows > 0)
        if (mode == "sub") check(slots > 0)
        println("COUNTERS $mode $cycles $rows $draws $hits $slots $misses $factories")
    }
    fun close() {
        scene.close()
        SingletonImageLoader.reset()
        loader.shutdown()
    }
}
