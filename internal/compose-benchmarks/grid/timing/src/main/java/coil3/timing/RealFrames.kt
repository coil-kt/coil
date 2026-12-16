package coil3.timing

import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import androidx.benchmark.macro.*
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalMacrobenchmarkApi::class)
@RunWith(AndroidJUnit4::class)
class RealFrames {
    @get:Rule val rule = MacrobenchmarkRule()
    @Test fun measure() {
        val args = InstrumentationRegistry.getArguments()
        val pkg = "coil3.scrollbench."+args.getString("version")!!
        val mode = args.getString("scenario")!!
        var trial = args.getString("trial")!!.toInt()
        fun MacrobenchmarkScope.awaitLog(msg:String) {
            repeat(180) {
                if (device.executeShellCommand("logcat -d -s CoilPaired:I").contains("$msg $pkg $trial")) return
                Thread.sleep(100)
            }
            error("Missing $msg $pkg $trial")
        }
        rule.measureRepeated(
            packageName = pkg, metrics = listOf(FrameTimingMetric()),
            iterations = args.getString("loops")!!.toInt(),
            compilationMode = CompilationMode.Ignore(),
            setupBlock = {
                killProcess()
                trial++
                startActivityAndWait(Intent().setClassName(pkg,"scroll.bench.MainActivity")
                    .putExtra("trial",trial).putExtra("modes",mode).putExtra("manual",true)
                    .putExtra("warm",30).putExtra("steps",90))
                awaitLog("READY")
            },
            measureBlock = {
                device.executeShellCommand("am broadcast -a $pkg.GO -p $pkg")
                Thread.sleep(1500 + (mode.split("-").size - 1)*2150L)
                awaitLog("DONE")
            }
        )
    }
}
