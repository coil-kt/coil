package scroll.bench

import android.graphics.Bitmap
import android.os.*
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.ImageLoader
import coil3.asImage
import coil3.compose.*
import androidx.compose.foundation.Image
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import kotlinx.coroutines.delay
import java.io.File

class MainActivity : ComponentActivity() {
    private val metrics = ArrayList<LongArray>(1500)
    private val worker = HandlerThread("Metrics")
    private lateinit var loader: ImageLoader
    private var draws = 0
    private var hits = 0
    private var misses = 0
    private var rows = 0
    private var creations = 0
    private val factoryA: (android.content.Context) -> ImageLoader = { creations++; loader }
    private val factoryB: (android.content.Context) -> ImageLoader = { creations++; loader }


    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        worker.start()
        val handler = Handler(worker.looper)
        val listener = Window.OnFrameMetricsAvailableListener { _, f, dropped ->
            fun metric(key: Int) = f.getMetric(key)
            metrics.add(longArrayOf(
                metric(FrameMetrics.VSYNC_TIMESTAMP), metric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
                metric(FrameMetrics.INPUT_HANDLING_DURATION), metric(FrameMetrics.ANIMATION_DURATION),
                metric(FrameMetrics.LAYOUT_MEASURE_DURATION), metric(FrameMetrics.DRAW_DURATION),
                metric(FrameMetrics.SYNC_DURATION), metric(FrameMetrics.COMMAND_ISSUE_DURATION),
                metric(FrameMetrics.TOTAL_DURATION), metric(FrameMetrics.DEADLINE),
                metric(FrameMetrics.GPU_DURATION), dropped.toLong()
            ))
        }
        window.addOnFrameMetricsAvailableListener(listener, handler)
        loader = ImageLoader.Builder(this).memoryCache {
            MemoryCache.Builder().maxSizeBytes(32L*1024*1024).build()
        }.build()
        val mode = intent.getStringExtra("mode")!!
        val trial = intent.getIntExtra("trial",0)
        if (mode == "batch") {
            window.removeOnFrameMetricsAvailableListener(listener)
            batch(trial)
            return
        }
        val models = List(128) { i ->
            val bitmap = Bitmap.createBitmap(192, 192, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.HSVToColor(floatArrayOf((i*43%360).toFloat(), 0.5f, 0.8f)))
            val key = "image$i"
            loader.memoryCache!![MemoryCache.Key(key)] = MemoryCache.Value(bitmap.asImage())
            ImageRequest.Builder(this).data(key).memoryCacheKey(key).build()
        }
        val placeholder = ColorPainter(Color.LightGray)
        val thumb = Modifier.size(64.dp).drawWithContent { draws++; drawContent() }
        val reactive = mode != "plain"
        var nanos = 0L
        var slots = 0
        val onSuccess: (AsyncImagePainter.State.Success) -> Unit = {
            if (it.result.dataSource == DataSource.MEMORY_CACHE) hits++ else misses++
        }
        val onError: (AsyncImagePainter.State.Error) -> Unit = { misses++ }
        var setupNanos = 0L
        var firstNs = -1L
        var setups = 0
        var measuring = false
        val costs = LongArray(256)
        val clocks = LongArray(256)
        val step = 24f * resources.displayMetrics.density
        setContent {
            val state = rememberLazyListState()
            val offset = if (reactive) state.firstVisibleItemScrollOffset else 0
            val factory = if (mode == "change" && offset % 2 != 0) factoryB else factoryA
            val t0 = System.nanoTime()
            setSingletonImageLoaderFactory(factory)
            val elapsed = System.nanoTime() - t0
            if (firstNs == -1L) {
                firstNs = elapsed
                check(creations == 0)
            }
            if (measuring) {
                costs[setups] = elapsed
                val start = System.nanoTime()
                val end = System.nanoTime()
                clocks[setups] = end - start
                setupNanos += elapsed
                setups++
            }
            LazyColumn(state = state, modifier = Modifier.fillMaxSize()) {
                items(models.size, key = { it }) { i ->
                    rows++
                    val alpha = if (reactive) {
                        val y = (i - state.firstVisibleItemIndex) * 80 * resources.displayMetrics.density -
                            state.firstVisibleItemScrollOffset
                        (y / (2 * step)).coerceIn(0.4f, 1f)
                    } else 1f
                    Row(
                        Modifier.fillMaxWidth().height(80.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val start = System.nanoTime()
                        when (mode) {
                            "plain", "ready", "change" -> AsyncImage(
                                model = models[i], contentDescription = null,
                                modifier = thumb, contentScale = ContentScale.Crop,
                                placeholder = placeholder, onSuccess = onSuccess, onError = onError
                            )
                            else -> AsyncImage(
                                model = models[i], contentDescription = null, imageLoader = loader,
                                modifier = thumb, contentScale = ContentScale.Crop,
                                placeholder = placeholder, onSuccess = onSuccess, onError = onError
                            )
                        }
                        nanos += System.nanoTime() - start
                        BasicText("Image $i", Modifier.padding(start = 16.dp).graphicsLayer(alpha = alpha))
                    }
                }
            }
            LaunchedEffect(Unit) {
                delay(200)
                val stamps = LongArray(120)
                val indices = IntArray(120)
                val offsets = IntArray(120)
                state.scroll {
                    repeat(40) { n -> withFrameNanos { scrollBy(if (n < 20) step else -step) } }
                }
                delay(100)
                check(state.firstVisibleItemIndex == 0 && state.firstVisibleItemScrollOffset == 0)
                draws = 0; hits = 0; rows = 0; nanos = 0L; slots = 0; setups = 0; setupNanos = 0L
                check(creations == if (mode == "lazy") 0 else 1)
                measuring = true
                state.scroll {
                    repeat(120) { n ->
                        withFrameNanos { time ->
                            stamps[n] = time
                            val delta = if (n < 60) step else -step
                            check(scrollBy(delta) == delta)
                            indices[n] = state.firstVisibleItemIndex
                            offsets[n] = state.firstVisibleItemScrollOffset
                        }
                    }
                }
                delay(160)
                window.removeOnFrameMetricsAvailableListener(listener)
                measuring = false
                check(creations == if (mode == "lazy") 0 else 1)
                if (mode != "lazy") check(SingletonImageLoader.get(this@MainActivity) === loader)
                val count = "firstNs=$firstNs creations=$creations ns=$nanos setups=$setups setupNs=$setupNanos slots=$slots draws=$draws rows=$rows hits=$hits misses=$misses peak=${indices[59]} end=${indices.last()}"
                handler.post {
                    val out = File(getExternalFilesDir(null), "result-$trial.csv")
                    File(getExternalFilesDir(null), "cost-$trial.csv").bufferedWriter().use { w ->
                        w.appendLine("n,ns,clock")
                        repeat(setups) { i -> w.appendLine("$i,${costs[i]},${clocks[i]}") }
                    }
                    val events = metrics.associateBy { it[0] }
                    out.bufferedWriter().use { w ->
                        w.appendLine("n,index,offset,stamp,vsync,intended,input,anim,layout,draw,sync,command,total,deadline,gpu,dropped")
                        stamps.forEachIndexed { n, t ->
                            val f = events[t]
                            w.appendLine("$n,${indices[n]},${offsets[n]},$t," + (f?.joinToString(",") ?: ""))
                        }
                    }
                    val match = stamps.count { it in events }
                    Log.i("CoilRestartTest", "$packageName trial=$trial mode=$mode $count match=$match metrics=${metrics.size} hz=${display?.refreshRate} first=${stamps[0]} near=${events.keys.minByOrNull { kotlin.math.abs(it - stamps[0]) }}")
                }
            }
        }
    }
    private fun batch(trial: Int) {
        val n = 1000
        val stable = LongArray(120)
        val changing = LongArray(120)
        val reversed = intent.getBooleanExtra("reverse", false)
        setContent {
            val step = remember { mutableIntStateOf(0) }
            setSingletonImageLoaderFactory(factoryA)
            check(SingletonImageLoader.get(this@MainActivity) === loader)
            LaunchedEffect(Unit) {
                repeat(160) { i -> withFrameNanos { step.intValue = i+1 } }
                withFrameNanos { }
                check(creations == 1)
                val tmp = File(getExternalFilesDir(null), "tmp-$trial")
                tmp.bufferedWriter().use { w ->
                    w.appendLine("frame,count,stable_ns,changing_ns")
                    stable.indices.forEach { w.appendLine("$it,$n,${stable[it]},${changing[it]}") }
                }
                check(tmp.renameTo(File(getExternalFilesDir(null), "batch-$trial.csv")))
            }
            val i = step.intValue
            val other = if (i % 2 == 0) factoryA else factoryB
            val x: Long
            val y: Long
            if (reversed) {
                y = timed(other, n)
                x = timed(factoryA, n)
            } else {
                x = timed(factoryA, n)
                y = timed(other, n)
            }
            if (i > 40) {
                stable[i-41] = x
                changing[i-41] = y
            }
        }
    }

    @Composable
    private fun timed(factory: (android.content.Context) -> ImageLoader, count: Int): Long {
        val start = System.nanoTime()
        repeat(count) { setSingletonImageLoaderFactory(factory) }
        return System.nanoTime() - start
    }

    override fun onDestroy() {
        super.onDestroy()
        loader.shutdown()
        worker.quitSafely()
    }
}
