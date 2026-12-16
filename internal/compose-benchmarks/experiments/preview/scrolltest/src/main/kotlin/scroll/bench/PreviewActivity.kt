package scroll.bench

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import coil3.compose.internal.measurePreviewHandler
import coil3.compose.internal.verifyPreviewHandler
import java.io.File

private const val COUNT = 2000
private const val WARM = 50
private const val STEPS = 120

class PreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trial = intent.getIntExtra("trial", 0)
        val reverse = intent.getBooleanExtra("reverse", false)
        val handler = AsyncImagePreviewHandler { _, _ -> error("Unexpected handler execution") }
        val alternate = AsyncImagePreviewHandler { _, _ -> error("Unexpected alternate execution") }
        val normal = LongArray(STEPS)
        val preview = LongArray(STEPS)
        val marker = Any()
        var verified = 0
        setContent {
            val step = remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                repeat(WARM + STEPS) { i -> withFrameNanos { step.intValue = i + 1 } }
                withFrameNanos { }
                check(verified >= WARM + STEPS)
                val data = File(getExternalFilesDir(null), "micro-$trial.csv")
                val tmp = File(getExternalFilesDir(null), "tmp-$trial")
                tmp.bufferedWriter().use { w ->
                    w.appendLine("frame,count,normal_ns,preview_ns,verified")
                    normal.indices.forEach { w.appendLine("$it,$COUNT,${normal[it]},${preview[it]},$verified") }
                }
                check(tmp.renameTo(data))
            }
            val index = step.intValue - WARM - 1
            for (pass in 0..1) {
                val inspect = (pass == 0) == reverse
                CompositionLocalProvider(
                    LocalInspectionMode provides inspect,
                    LocalAsyncImagePreviewHandler provides handler,
                ) {
                    val elapsed = measurePreviewHandler(if (inspect) handler else null, COUNT)
                    if (index in normal.indices) {
                        if (inspect) preview[index] = elapsed else normal[index] = elapsed
                    }
                }
            }
            val inspect = index % 2 == 0
            val selected = if (index % 4 == 0) handler else alternate
            CompositionLocalProvider(
                LocalInspectionMode provides inspect,
                LocalAsyncImagePreviewHandler provides selected,
            ) {
                verifyPreviewHandler(if (inspect) selected else null, marker)
                verified++
            }
        }
    }
}
