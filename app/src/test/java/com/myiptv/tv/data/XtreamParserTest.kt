package com.myiptv.tv.data

import com.myiptv.tv.data.fake.FakeXtreamData
import com.myiptv.tv.data.remote.xtream.RemoteStream
import com.myiptv.tv.data.remote.xtream.XtreamParser
import com.myiptv.tv.data.remote.xtream.XtreamUrls
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import com.myiptv.tv.domain.model.StreamFormat
import com.squareup.moshi.JsonReader
import kotlinx.coroutines.test.runTest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class XtreamParserTest {

    private fun reader(json: String) = JsonReader.of(Buffer().writeUtf8(json)).apply { isLenient = true }

    @Test
    fun `infos du compte avec types melanges`() {
        val json = """{"user_info":{"username":"demo","auth":1,"status":"Active","exp_date":"1795305600",
            "is_trial":"0","active_cons":0,"max_connections":"2","allowed_output_formats":["m3u8","ts"]},
            "server_info":{"url":"x","port":8080}}"""
        val info = XtreamParser.parseAccountInfo(reader(json))
        assertTrue(info.auth)
        assertEquals("Active", info.status)
        assertEquals(1795305600L, info.expDate)
        assertEquals(2, info.maxConnections)
        assertEquals(listOf("m3u8", "ts"), info.allowedFormats)
    }

    @Test
    fun `compte refuse`() {
        assertFalse(XtreamParser.parseAccountInfo(reader("""{"user_info":{"auth":0}}""")).auth)
        assertFalse(XtreamParser.parseAccountInfo(reader("""[]""")).auth)
        assertNull(XtreamParser.parseAccountInfo(reader("""{"user_info":{"auth":1,"status":"Active","exp_date":null}}""")).expDate)
    }

    @Test
    fun `liste de chaines en streaming avec champs heterogenes`() = runTest {
        val json = """[
            {"num":1,"name":"TF1 HD","stream_id":101,"stream_icon":"http://l/1.png","epg_channel_id":"tf1.fr","category_id":"5","tv_archive":1},
            {"num":"2","name":"France 2","stream_id":"102","stream_icon":null,"epg_channel_id":null,"category_id":null,"tv_archive":"0","extra":{"a":[1,2]}},
            {"name":"Sans id"},
            "pas un objet"
        ]"""
        val out = ArrayList<RemoteStream>()
        val count = XtreamParser.parseStreams(reader(json), ContentType.LIVE) { out.add(it) }
        assertEquals(2, count)
        assertEquals("101", out[0].remoteId)
        assertEquals("tf1.fr", out[0].epgChannelId)
        assertTrue(out[0].tvArchive)
        assertEquals(2, out[1].num)
        assertNull(out[1].categoryId)
        assertNull(out[1].icon)
        assertFalse(out[1].tvArchive)
    }

    @Test
    fun `series identifiees par series_id et cover`() = runTest {
        val json = """[{"name":"Série A","series_id":900,"cover":"http://c/a.jpg","category_id":"3","last_modified":"1700000000"}]"""
        val out = ArrayList<RemoteStream>()
        XtreamParser.parseStreams(reader(json), ContentType.SERIES) { out.add(it) }
        assertEquals("900", out.single().remoteId)
        assertEquals("http://c/a.jpg", out.single().icon)
        assertEquals(1700000000L, out.single().added)
    }

    @Test
    fun `guide court decode le base64`() {
        val json = FakeXtreamData().shortEpgJson("101", 1_700_000_000L)
        val entries = XtreamParser.parseShortEpg(reader(json))
        assertEquals(4, entries.size)
        assertEquals("Programme 1", entries[0].title)
        assertEquals("Description du programme 1", entries[0].description)
        assertTrue(entries[0].startMs < entries[1].startMs)
    }

    @Test
    fun `fiche serie avec episodes en objet`() {
        val info = XtreamParser.parseSeriesInfo(reader(FakeXtreamData().seriesInfoJson("70001")))
        assertEquals(3, info.seasons.size)
        assertEquals(8, info.episodes[1]?.size)
        assertEquals("Épisode 1", info.episodes[1]?.first()?.title)
        assertEquals("mkv", info.episodes[2]?.first()?.containerExt)
    }

    @Test
    fun `fiche film avec info vide en tableau`() {
        val info = XtreamParser.parseVodInfo(reader("""{"info":[],"movie_data":{"stream_id":5,"container_extension":"mkv"}}"""))
        assertEquals("mkv", info.containerExt)
        assertNull(info.plot)
    }

    @Test
    fun `normalisation de l adresse du serveur`() {
        assertEquals("http://exemple.com:8080", XtreamUrls.normalizeServer("exemple.com:8080/"))
        assertEquals("http://exemple.com:8080", XtreamUrls.normalizeServer(" http://exemple.com:8080/player_api.php?username=a "))
        assertNull(XtreamUrls.normalizeServer(""))
        val parsed = XtreamUrls.parseCredentialsUrl("http://exemple.com:8080/get.php?username=jean&password=secret&type=m3u_plus")
        assertEquals("http://exemple.com:8080", parsed?.server)
        assertEquals("jean", parsed?.username)
        assertEquals("secret", parsed?.password)
    }

    @Test
    fun `URLs de lecture`() {
        val c = Credentials.Xtream("http://exemple.com:8080", "jean", "secret")
        assertEquals("http://exemple.com:8080/live/jean/secret/101.ts", XtreamUrls.liveUrl(c, "101", StreamFormat.TS))
        assertEquals("http://exemple.com:8080/live/jean/secret/101.m3u8", XtreamUrls.liveUrl(c, "101", StreamFormat.HLS))
        assertEquals("http://exemple.com:8080/movie/jean/secret/5.mkv", XtreamUrls.movieUrl(c, "5", "mkv"))
        assertEquals("http://exemple.com:8080/series/jean/secret/9.mp4", XtreamUrls.episodeUrl(c, "9", null))
    }
}
