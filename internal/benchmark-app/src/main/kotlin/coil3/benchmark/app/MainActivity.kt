package coil3.benchmark.app

import android.os.Bundle
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock.elapsedRealtimeNanos
import android.system.Os
import android.system.OsConstants
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.ViewGroup
import android.view.Window
import android.widget.ImageView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.dispose
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.target
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private const val ROW_DP = 120
private const val STEPS = 60
private const val COLUMNS = 2

class MainActivity : ComponentActivity() {
    private val loaded = mutableSetOf<Int>()
    private var pending = 0
    private val rowHeight get() = (ROW_DP * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Both UIs share this cold path. Select the UI only after both clocks stop.
        val cpuStart = Debug.threadCpuTimeNanos()
        val start = elapsedRealtimeNanos()
        val loader = ImageLoader.Builder(applicationContext)
            .memoryCache { MemoryCache.Builder().maxSizeBytes(6L * 1024 * 1024).build() }
            .build()
        val creationNs = elapsedRealtimeNanos() - start
        val creationCpuNs = Debug.threadCpuTimeNanos() - cpuStart
        check(cpuStart >= 0 && creationCpuNs > 0)

        val files = listOf("normal.jpg", "normal_small.jpg", "normal_grayscale.jpg")
        val requests = List(100) { index ->
            ImageRequest.Builder(this)
                .data("file:///android_asset/${files[index % files.size]}")
                .size(resources.displayMetrics.widthPixels / COLUMNS, rowHeight)
                .memoryCacheKey("image-$index")
                .listener(
                    onStart = { pending++ },
                    onCancel = { pending-- },
                    onError = { _, result -> throw result.throwable },
                    onSuccess = { _, _ ->
                        loaded += index
                        pending--
                    },
                )
                .build()
        }
        val scroll = if (intent.getBooleanExtra("compose", false)) {
            composeGrid(loader, requests)
        } else {
            viewGrid(loader, requests)
        }
        lifecycleScope.launch {
            val visible = window.decorView.run {
                nextFrame()
                (height / rowHeight).coerceAtLeast(1) * COLUMNS
            }
            withTimeout(15_000) {
                while (loaded.size < visible || pending != 0) nextFrame()
            }
            delay(500)
            measure(creationNs, creationCpuNs, scroll)
        }
    }

    private fun composeGrid(loader: ImageLoader, requests: List<ImageRequest>): (Int) -> Int {
        val state = LazyGridState()
        setContent {
            LazyVerticalGrid(columns = GridCells.Fixed(COLUMNS), state = state) {
                items(requests.size, key = { it }) { index ->
                    AsyncImage(
                        model = requests[index],
                        imageLoader = loader,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().height(ROW_DP.dp),
                    )
                }
            }
        }
        return { delta ->
            state.dispatchRawDelta(delta.toFloat())
            state.firstVisibleItemIndex / COLUMNS * rowHeight + state.firstVisibleItemScrollOffset
        }
    }

    private fun viewGrid(loader: ImageLoader, requests: List<ImageRequest>): (Int) -> Int {
        val list = RecyclerView(this)
        val layout = GridLayoutManager(this, COLUMNS)
        list.layoutManager = layout
        list.adapter = object : RecyclerView.Adapter<Holder>() {
            override fun getItemCount() = requests.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
                val image = ImageView(parent.context)
                image.scaleType = ImageView.ScaleType.CENTER_CROP
                image.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    rowHeight,
                )
                return Holder(image)
            }

            override fun onBindViewHolder(holder: Holder, position: Int) {
                holder.request = requests[position]
            }

            override fun onViewAttachedToWindow(holder: Holder) {
                loader.enqueue(holder.request.newBuilder().target(holder.image).build())
            }

            override fun onViewDetachedFromWindow(holder: Holder) {
                holder.image.dispose()
            }
        }
        setContentView(list)
        return { delta ->
            list.scrollBy(0, delta)
            val index = layout.findFirstVisibleItemPosition()
            index / COLUMNS * rowHeight - checkNotNull(layout.findViewByPosition(index)).top
        }
    }

    private class Holder(image: ImageView) : RecyclerView.ViewHolder(image) {
        val image get() = itemView as ImageView
        lateinit var request: ImageRequest
    }

    private suspend fun measure(
        creationNs: Long,
        creationCpuNs: Long,
        scroll: (Int) -> Int,
    ) {
        val thread = HandlerThread("Frame samples").apply { start() }
        val handler = Handler(thread.looper)
        val frames = mutableMapOf<Long, LongArray>()
        var droppedReports = 0
        val listener = Window.OnFrameMetricsAvailableListener { _, frame, dropped ->
            droppedReports += dropped
            val time = frame.getMetric(FrameMetrics.VSYNC_TIMESTAMP)
            frames[time] = longArrayOf(
                frame.getMetric(FrameMetrics.TOTAL_DURATION),
                frame.getMetric(FrameMetrics.DEADLINE),
                frame.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) +
                    frame.getMetric(FrameMetrics.ANIMATION_DURATION) +
                    frame.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                    frame.getMetric(FrameMetrics.DRAW_DURATION),
            )
        }
        window.addOnFrameMetricsAvailableListener(listener, handler)
        val initialPss = pssKb()
        // Sample only during motion. Reading statm avoids a full memory dump on every frame.
        val pageKb = Os.sysconf(OsConstants._SC_PAGESIZE) / 1024
        var peakRss = 0L
        val sampler = object : Runnable {
            override fun run() {
                val pages = File("/proc/self/statm").readText().split(' ')[1].toLong()
                peakRss = maxOf(peakRss, pages * pageKb)
                handler.postDelayed(this, 100)
            }
        }
        // Keep the synchronous PSS query out of the first measured frame.
        repeat(2) { nextFrame() }
        handler.post(sampler)
        val stamps = LongArray(STEPS * 2)
        val step = rowHeight / 3
        for (i in stamps.indices) {
            stamps[i] = nextFrame()
            val offset = scroll(if (i < STEPS) step else -step)
            val expected = step * minOf(i + 1, stamps.lastIndex - i)
            check(offset == expected) { "Step $i reached $offset instead of $expected" }
        }
        handler.removeCallbacks(sampler)
        withTimeout(15_000) {
            while (pending != 0) nextFrame()
        }
        delay(500)
        window.removeOnFrameMetricsAvailableListener(listener)
        val finalPss = pssKb()
        val count = loaded.size
        val indices = loaded.toList()
        handler.post {
            val motion = frames.filterKeys { it in stamps.first()..stamps.last() }
            val result = JSONObject()
                .put("indices", JSONArray(indices))
                .put("creationNs", creationNs)
                .put("creationCpuNs", creationCpuNs)
                .put("droppedReports", droppedReports)
                .put("initialPssKb", initialPss)
                .put("finalPssKb", finalPss)
                .put("peakRssKb", peakRss)
                .put("loaded", count)
                .put("steps", stamps.size)
                .put("motionNs", stamps.last() - stamps.first())
                .put("frames", JSONArray(motion.values.map { JSONArray(it.take(2)) }))
                .put("uiNs", JSONArray(motion.values.map { it[2] }))
            val dir = checkNotNull(getExternalFilesDir(null))
            val tmp = File(dir, "pending")
            tmp.writeText(result.toString())
            check(tmp.renameTo(File(dir, "result.json")))
            thread.quitSafely()
        }
    }

    private fun pssKb() = Debug.MemoryInfo().apply { Debug.getMemoryInfo(this) }.totalPss

    private suspend fun nextFrame(): Long = suspendCancellableCoroutine { continuation ->
        Choreographer.getInstance().postFrameCallback { continuation.resume(it) }
    }
}
