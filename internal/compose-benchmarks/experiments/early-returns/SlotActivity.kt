package scroll.bench

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import coil3.asImage
import coil3.ImageLoader
import coil3.compose.*
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.delay

class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trial = intent.getIntExtra("trial", 0)
        val reverse = intent.getBooleanExtra("reverse", false)
        val loader = ImageLoader(this)
        loader.memoryCache!![MemoryCache.Key("image")] = MemoryCache.Value(android.graphics.Bitmap.createBitmap(48,48,android.graphics.Bitmap.Config.ARGB_8888).asImage())
        val model = ImageRequest.Builder(this).data("image").size(48,48).memoryCacheKey("image").build()
        val a=LongArray(120)
        val b=LongArray(120)
        val count=200
        setContent {
            SubcomposeAsyncImage(model=model, imageLoader=loader, contentDescription=null) {
                val step = remember { mutableIntStateOf(0) }
                LaunchedEffect(Unit) {
                    painter.state.first { it is AsyncImagePainter.State.Success }
                    delay(100)
                    repeat(170) { i -> withFrameNanos { step.intValue=i+1 } }
                    withFrameNanos { }
                    val data=File(getExternalFilesDir(null),"micro-$trial.csv")
                    val tmp=File(getExternalFilesDir(null),"tmp-$trial")
                    tmp.bufferedWriter().use { w ->
                        w.appendLine("frame,count,original,guard")
                        a.indices.forEach { w.appendLine("$it,$count,${a[it]},${b[it]}") }
                    }
                    check(tmp.renameTo(data))
                }
                val tick=step.intValue
                if(tick>0) {
                    val first=measureSlot(reverse,count,tick)
                    val second=measureSlot(!reverse,count,tick)
                    if (tick>50) {
                        a[tick-51]=if (reverse) second else first
                        b[tick-51]=if (reverse) first else second
                    }
                }
            }
        }
    }
}
