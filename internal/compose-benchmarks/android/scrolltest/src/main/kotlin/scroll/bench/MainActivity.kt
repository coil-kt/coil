package scroll.bench

import android.content.*
import android.graphics.Bitmap
import android.os.*
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import coil3.*
import coil3.compose.*
import coil3.decode.DataSource
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import java.io.File

class MainActivity : ComponentActivity() {
    val metrics = ArrayList<LongArray>(2600)
    val worker = HandlerThread("Frames")
    lateinit var loader: ImageLoader
    var draws = 0
    var rows = 0
    var hits = 0
    var misses = 0
    var factories = 0
    var slots = 0
    val start = CompletableDeferred<Unit>()
    val trigger = object: BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { start.complete(Unit) }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        worker.start()
        val handler = Handler(worker.looper)
        val listener = Window.OnFrameMetricsAvailableListener { _, f, dropped ->
            fun m(k: Int) = f.getMetric(k)
            metrics.add(longArrayOf(
                m(FrameMetrics.VSYNC_TIMESTAMP), m(FrameMetrics.INTENDED_VSYNC_TIMESTAMP),
                m(FrameMetrics.INPUT_HANDLING_DURATION), m(FrameMetrics.ANIMATION_DURATION),
                m(FrameMetrics.LAYOUT_MEASURE_DURATION), m(FrameMetrics.DRAW_DURATION),
                m(FrameMetrics.SYNC_DURATION), m(FrameMetrics.COMMAND_ISSUE_DURATION),
                m(FrameMetrics.TOTAL_DURATION), m(FrameMetrics.DEADLINE),
                m(FrameMetrics.GPU_DURATION), dropped.toLong()
            ))
        }
        window.addOnFrameMetricsAvailableListener(listener, handler)
        loader = ImageLoader.Builder(this).memoryCache {
            MemoryCache.Builder().maxSizeBytes(32L*1024*1024).build()
        }.build()
        val models = List(112) { i ->
            val bitmap = Bitmap.createBitmap(192,192,Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(android.graphics.Color.HSVToColor(floatArrayOf((i*43%360).toFloat(),0.58f,0.8f)))
            val key = "image$i"
            loader.memoryCache!![MemoryCache.Key(key)] = MemoryCache.Value(bitmap.asImage())
            ImageRequest.Builder(this).data(key).memoryCacheKey(key)
                .listener(onSuccess = { _,r -> if (r.dataSource == DataSource.MEMORY_CACHE) hits++ else misses++ },
                    onError = { _,_ -> misses++ }).build()
        }
        val placeholder = ColorPainter(Color.Gray)
        val callback: (AsyncImagePainter.State.Success)->Unit = { if (it.result.dataSource != DataSource.MEMORY_CACHE) error("cache miss") }
        val thumb = Modifier.size(64.dp).drawWithContent { draws++; drawContent() }
        val tile = Modifier.size(60.dp).graphicsLayer().drawWithContent { draws++; drawContent() }
        val trial = intent.getIntExtra("trial",0)
        val modes = intent.getStringExtra("modes")!!.split("-")
        val manual = intent.getBooleanExtra("manual",false)
        if (manual) registerReceiver(trigger, IntentFilter(packageName+".GO"), Context.RECEIVER_EXPORTED)
        val n = intent.getIntExtra("steps",100)
        val warm = intent.getIntExtra("warm",40)
        val step = 24f * resources.displayMetrics.density
        val out = getExternalFilesDir(null)!!
        val summaries = mutableListOf<String>()
        val stamps = LongArray(n*modes.size)
        val positions = IntArray(stamps.size)
        var which by mutableIntStateOf(0)
        setContent {
            setSingletonImageLoaderFactory { factories++; loader }
            key(which) {
                val mode = modes[which]
                val grid = mode=="grid"
                val list = rememberLazyListState()
                val tick = remember { mutableIntStateOf(0) }
                if (grid) {
                    Column {
                        repeat(10) { y ->
                            Row {
                                repeat(6) { x ->
                                    val i = 6*y+x
                                    Box(Modifier.size(66.dp)) {
                                        rows++
                                        val phase = tick.intValue
                                        AsyncImage(model=models[i],contentDescription=null,modifier=tile,
                                            placeholder=placeholder,onSuccess=callback)
                                        Spacer(Modifier.align(Alignment.BottomStart).size(58.dp,4.dp)
                                            .graphicsLayer(alpha = 0.3f + 0.01f*((phase+i)%70)).background(Color.Blue))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(state=list,modifier=Modifier.fillMaxSize()) {
                        items(models.size,key={it}) { i ->
                            rows++
                            val alpha = if (mode=="plain") 1f else {
                                val y = (i-list.firstVisibleItemIndex)*80*resources.displayMetrics.density-list.firstVisibleItemScrollOffset
                                (y/(2*step)).coerceIn(0.4f,1f)
                            }
                            Row(Modifier.fillMaxWidth().height(80.dp).padding(horizontal=12.dp),
                                verticalAlignment=Alignment.CenterVertically) {
                                when (mode) {
                                    "sub" -> SubcomposeAsyncImage(model=models[i], contentDescription=null,
                                        modifier=thumb,contentScale=ContentScale.Crop,
                                        success={ slots++; SubcomposeAsyncImageContent() },onSuccess=callback)
                                    "painter" -> Image(painter=rememberAsyncImagePainter(model=models[i],
                                        placeholder=placeholder,onSuccess=callback),contentDescription=null,
                                        modifier=thumb,contentScale=ContentScale.Crop)
                                    else -> AsyncImage(model=models[i],contentDescription=null,modifier=thumb,
                                        contentScale=ContentScale.Crop,
                                        placeholder=if(mode=="bare" || mode=="callback") null else placeholder,
                                        onSuccess=if(mode=="bare" || mode=="placeholder") null else callback)
                                }
                                BasicText("Image $i",Modifier.padding(start=16.dp).graphicsLayer(alpha=alpha))
                            }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    val offset = which*n
                    suspend fun motion(count:Int, measured:Boolean) {
                        if (grid) {
                            repeat(count) { i ->
                                withFrameNanos { time ->
                                    tick.intValue++
                                    if (measured) {
                                        stamps[offset+i] = time
                                        positions[offset+i] = tick.intValue
                                    }
                                }
                            }
                            return
                        }
                        list.scroll {
                            repeat(count) { i ->
                                withFrameNanos { time ->
                                    run {
                                        val delta = if(i<count/2) step else -step
                                        check(scrollBy(delta)==delta)
                                    }
                                    if(measured) {
                                        stamps[offset+i]=time
                                        positions[offset+i]=list.firstVisibleItemIndex*210+list.firstVisibleItemScrollOffset
                                    }
                                }
                            }
                        }
                    }
                    delay(if(which==0) 350 else 85)
                    motion(warm,false)
                    delay(100)
                    check(list.firstVisibleItemIndex==0 && list.firstVisibleItemScrollOffset==0)
                    if(manual) {
                        Log.i("CoilPaired","READY $packageName $trial")
                        start.await()
                    }
                    draws=0; rows=0; hits=0; slots=0
                    Trace.beginAsyncSection("measured-$mode",trial)
                    motion(n,true)
                    Trace.endAsyncSection("measured-$mode",trial)
                    delay(95)
                    check(factories==1 && misses==0)
                    summaries.add("$mode,$draws,$rows,$slots,$hits,$misses,$factories")
                    if(which+1<modes.size) which++ else {
                        window.removeOnFrameMetricsAvailableListener(listener)
                        handler.post {
                            val events = metrics.associateBy { it[0] }
                            File(out,"frames-$trial.csv").bufferedWriter().use { w ->
                                w.appendLine("mode,n,pos,stamp,vsync,intended,input,anim,layout,draw,sync,command,total,deadline,gpu,dropped")
                                stamps.forEachIndexed { i,t ->
                                    w.appendLine("${modes[i/n]},${i%n},${positions[i]},$t,"+(events[t]?.joinToString(",")?:""))
                                }
                            }
                            File(out,"counts-$trial.csv").writeText("mode,draws,rows,slots,hits,misses,factories\n"+summaries.joinToString("\n")+"\n")
                            Log.i("CoilPaired","DONE $packageName $trial ${stamps.count { it in events }}/${stamps.size} hz=${display?.refreshRate}")
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() {
        super.onDestroy()
        if(intent.getBooleanExtra("manual",false)) unregisterReceiver(trigger)
        loader.shutdown()
        worker.quitSafely()
    }
}
