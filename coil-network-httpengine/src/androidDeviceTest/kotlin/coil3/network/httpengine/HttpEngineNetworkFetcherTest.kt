package coil3.network.httpengine

import android.net.http.HttpEngine
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.network.ConcurrentRequestStrategy
import coil3.network.NetworkFetcher
import coil3.request.Options
import coil3.test.utils.AbstractNetworkFetcherTest
import coil3.test.utils.context
import coil3.toUri
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.assertIs
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import okio.ByteString
import org.junit.Rule
import org.junit.rules.TestRule
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HttpEngineNetworkFetcherTest : AbstractNetworkFetcherTest() {

    @get:Rule
    val requiresHttpEngine: TestRule = HttpEngineTestRule()

    private lateinit var server: MockWebServer

    // Let JUnit inspect the fields without resolving HttpEngine before the rule runs.
    private lateinit var engine: Lazy<HttpEngine>

    @BeforeTest
    override fun before() {
        super.before()
        server = MockWebServer().apply { start() }
        engine = lazyOf(HttpEngine.Builder(context).build())
    }

    @AfterTest
    override fun after() {
        try {
            super.after()
        } finally {
            try {
                engine.value.shutdown()
            } finally {
                server.shutdown()
            }
        }
    }

    override fun url(path: String): String {
        return server.url(path).toString()
    }

    override fun newFetcher(
        path: String,
        responseBody: ByteString,
        options: Options,
        concurrentRequestStrategy: ConcurrentRequestStrategy,
    ): NetworkFetcher {
        server.enqueue(MockResponse().setBody(Buffer().write(responseBody)))
        val factory = HttpEngineNetworkFetcherFactory(
            httpEngine = engine.value,
            concurrentRequestStrategy = { concurrentRequestStrategy },
        )
        return assertIs(factory.create(url(path).toUri(), options, imageLoader))
    }
}
