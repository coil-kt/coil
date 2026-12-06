package coil3.network.httpengine

import coil3.util.CoilUtils
import org.junit.Assume.assumeTrue
import org.junit.rules.ExternalResource

internal class HttpEngineTestRule : ExternalResource() {
    override fun before() {
        assumeTrue(
            "HttpEngine requires Android API 34 or S SDK Extension 7",
            CoilUtils.isHttpEngineAvailable(),
        )
    }
}
