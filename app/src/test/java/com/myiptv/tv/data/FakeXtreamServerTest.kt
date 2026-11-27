package com.myiptv.tv.data

import com.myiptv.tv.data.fake.FakeXtreamData
import com.myiptv.tv.data.remote.xtream.RemoteStream
import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.data.remote.xtream.XtreamErrorKind
import com.myiptv.tv.data.remote.xtream.XtreamException
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

/** Faux serveur Xtream (MockWebServer) avec ~5 000 chaînes fictives. */
class FakeXtreamServerTest {

    private lateinit var server: MockWebServer
    private val data = FakeXtreamData(liveCount = 5_000)
    private val api = XtreamApi(OkHttpClient())

    private val dispatcher = object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            val url = request.requestUrl ?: return MockResponse().setResponseCode(400)
            if (url.encodedPath != "/player_api.php") return MockResponse().setResponseCode(404)
            if (url.queryParameter("username") != USER || url.queryParameter("password") != PASS) {
                return json("""{"user_info":{"auth":0}}""")
            }
            return when (url.queryParameter("action")) {
                null -> json(data.accountInfoJson(USER, EXP))
                "get_live_categories" -> json(data.liveCategoriesJson())
                "get_live_streams" -> json(data.liveStreamsJson())
                "get_vod_categories" -> json(data.vodCategoriesJson())
                "get_vod_streams" -> json(data.vodStreamsJson())
                "get_series_categories" -> json(data.seriesCategoriesJson())
                "get_series" -> json(data.seriesJson())
                "get_short_epg" -> json(data.shortEpgJson(url.queryParameter("stream_id") ?: "0", 1_700_000_000L))
                else -> json("[]")
            }
        }
    }

    private fun json(body: String) = MockResponse().setHeader("Content-Type", "application/json").setBody(body)

    private fun credentials(pass: String = PASS) =
        Credentials.Xtream(server.url("/").toString().trimEnd('/'), USER, pass)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = dispatcher
        server.start()
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun `infos du compte et expiration`() = runTest {
        val info = api.accountInfo(credentials())
        assertTrue(info.auth)
        assertEquals(EXP, info.expDate)
        assertEquals(2, info.maxConnections)
    }

    @Test
    fun `mauvais mot de passe detecte`() = runTest {
        val info = api.accountInfo(credentials("faux"))
        assertTrue(!info.auth)
    }

    @Test
    fun `5000 chaines lues en streaming`() = runTest {
        val categories = api.categories(credentials(), ContentType.LIVE)
        assertEquals(data.liveCategoryNames.size, categories.size)
        var count = 0
        var last: RemoteStream? = null
        val total = api.streams(credentials(), ContentType.LIVE) { item ->
            count++
            last = item
        }
        assertEquals(5_000, total)
        assertEquals(5_000, count)
        assertEquals(data.liveName(4_999), last?.name)
    }

    @Test
    fun `serveur non Xtream`() = runTest {
        val c = Credentials.Xtream(server.url("/autre").toString().trimEnd('/'), USER, PASS)
        try {
            api.accountInfo(c)
            fail("Une erreur était attendue")
        } catch (e: XtreamException) {
            assertEquals(XtreamErrorKind.NOT_XTREAM, e.kind)
        }
    }

    private companion object {
        const val USER = "demo"
        const val PASS = "demo-pass"
        const val EXP = 1_795_305_600L
    }
}
