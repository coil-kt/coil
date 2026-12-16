package scroll.bench

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.layout.ContentScale
import coil3.compose.internal.measureRequest
import coil3.compose.internal.verifySwitch
import coil3.request.ImageRequest
import java.io.File

private const val COUNT = 500
private const val WARM = 50
private const val STEPS = 120

class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trial = intent.getIntExtra("trial", 0)
        val shift = intent.getIntExtra("shift", 0)
        val raw = "raw"
        val plain = ImageRequest.Builder(this).data("plain").build()
        val custom = ImageRequest.Builder(this).data("custom").size(128,128).build()
        val models = listOf(raw,plain,raw,plain,custom)
        val results = Array(5) { LongArray(STEPS) }
        val saved = Array(5) { arrayOfNulls<ImageRequest>(COUNT) }
        var verified = 0
        var markers = 0
        val marker = Any()
        setContent {
            val step = remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                repeat(WARM + STEPS) { i -> withFrameNanos { step.intValue = i + 1 } }
                withFrameNanos { }
                check(verified >= WARM + STEPS && markers == 1)
                val data = File(getExternalFilesDir(null), "micro-$trial.csv")
                val tmp = File(getExternalFilesDir(null), "tmp-$trial")
                tmp.bufferedWriter().use { w ->
                    w.appendLine("frame,count,raw,request,sizedRaw,sizedRequest,explicit,verified")
                    results.first().indices.forEach { i ->
                        w.appendLine("$i,$COUNT," + results.joinToString(",") { it[i].toString() } + ",$verified")
                    }
                }
                check(tmp.renameTo(data))
            }
            val frame = step.intValue
            for (pass in 0..4) {
                val k = (pass + shift) % 5
                val elapsed = measureRequest(models[k], k>=2, saved[k], frame==0)
                if (frame>WARM) results[k][frame-WARM-1]=elapsed
            }
            val selected = listOf(raw,plain,custom)[frame%3]
            val scale = if (frame%2==0) ContentScale.None else ContentScale.Crop
            check(verifySwitch(selected,scale,custom) { markers++; marker } === marker)
            verified++
        }
    }
}
