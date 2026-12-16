package scroll.bench

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import java.io.File

private const val COUNT = 2000
private const val WARM = 50
private const val STEPS = 120

@ReadOnlyComposable
@Composable
private fun original(): AsyncImagePreviewHandler? {
    return if (LocalInspectionMode.current) {
        LocalAsyncImagePreviewHandler.current
    } else {
        null
    }
}

@ReadOnlyComposable
@Composable
private fun early(): AsyncImagePreviewHandler? {
    if (!LocalInspectionMode.current) return null
    return LocalAsyncImagePreviewHandler.current
}

@Composable
private fun timeOriginal(expected: AsyncImagePreviewHandler?): Long {
    val start = System.nanoTime()
    repeat(COUNT) { check(original() === expected) }
    return System.nanoTime() - start
}

@Composable
private fun timeEarly(expected: AsyncImagePreviewHandler?): Long {
    val start = System.nanoTime()
    repeat(COUNT) { check(early() === expected) }
    return System.nanoTime() - start
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val trial = intent.getIntExtra("trial", 0)
        val inspection = intent.getBooleanExtra("inspection", false)
        val reverse = intent.getBooleanExtra("reverse", false)
        val handler = AsyncImagePreviewHandler { _, _ -> error("Should only read the handler") }
        val expected = if (inspection) handler else null
        val a = LongArray(STEPS)
        val b = LongArray(STEPS)
        setContent {
            val step = remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                repeat(WARM + STEPS) { i -> withFrameNanos { step.intValue = i + 1 } }
                withFrameNanos { }
                val data = File(getExternalFilesDir(null), "micro-$trial.csv")
                val tmp = File(getExternalFilesDir(null), "tmp-$trial")
                tmp.bufferedWriter().use { w ->
                    w.appendLine("frame,count,original_ns,early_ns")
                    a.indices.forEach { w.appendLine("$it,$COUNT,${a[it]},${b[it]}") }
                }
                check(tmp.renameTo(data))
            }
            CompositionLocalProvider(
                LocalInspectionMode provides inspection,
                LocalAsyncImagePreviewHandler provides handler,
            ) {
                val index = step.intValue - WARM - 1
                val t1: Long
                val t2: Long
                if (reverse) {
                    t2 = timeEarly(expected)
                    t1 = timeOriginal(expected)
                } else {
                    t1 = timeOriginal(expected)
                    t2 = timeEarly(expected)
                }
                if (index in a.indices) {
                    a[index] = t1
                    b[index] = t2
                }
            }
        }
    }
}
