package com.myiptv.tv.data

import com.myiptv.tv.data.remote.xtream.XtreamParser
import com.myiptv.tv.data.remote.xtream.XtreamUrls
import com.myiptv.tv.data.update.UpdateManager
import com.myiptv.tv.domain.model.Credentials
import com.squareup.moshi.JsonReader
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatchupAndUpdateTest {

    private fun reader(json: String) = JsonReader.of(Buffer().writeUtf8(json)).apply { isLenient = true }

    @Test
    fun `guide du replay avec titres base64 et has_archive`() {
        // "Journal" et "Film du soir" encodés en base64, comme le renvoie Xtream.
        val json = """{"epg_listings":[
            {"title":"Sm91cm5hbA==","start":"2026-11-27 20:00:00","start_timestamp":"1795809600","stop_timestamp":"1795811400","has_archive":1},
            {"title":"RmlsbSBkdSBzb2ly","start":"2026-11-27 21:00:00","start_timestamp":1795813200,"stop_timestamp":1795820400,"has_archive":0},
            {"title":"Sans début","start_timestamp":1,"stop_timestamp":2}
        ]}"""
        val programs = XtreamParser.parseArchiveEpg(reader(json))
        assertEquals(2, programs.size)
        assertEquals("Journal", programs[0].title)
        assertEquals("2026-11-27:20-00", programs[0].serverStart)
        assertEquals(30, programs[0].durationMinutes)
        assertEquals(true, programs[0].hasArchive)
        assertEquals("Film du soir", programs[1].title)
        assertEquals(false, programs[1].hasArchive)
    }

    @Test
    fun `format de debut timeshift`() {
        assertEquals("2026-01-05:07-30", XtreamParser.toTimeshiftStart("2026-01-05 07:30:00"))
        assertEquals("2026-01-05:07-30", XtreamParser.toTimeshiftStart("2026-01-05T07:30"))
        assertNull(XtreamParser.toTimeshiftStart("demain"))
    }

    @Test
    fun `url timeshift`() {
        val c = Credentials.Xtream("http://exemple.com:8080", "jean", "secret")
        assertEquals(
            "http://exemple.com:8080/timeshift/jean/secret/45/2026-11-27:20-00/123.ts",
            XtreamUrls.timeshiftUrl(c, "123", "2026-11-27:20-00", 45),
        )
    }

    @Test
    fun `release github avec apk`() {
        val json = """{"tag_name":"v0.3.0","name":"0.3.0","body":"Nouveautés","assets":[
            {"name":"notes.txt","browser_download_url":"https://x/notes.txt"},
            {"name":"MyIPTV-0.3.0.apk","browser_download_url":"https://x/MyIPTV-0.3.0.apk","size":123}
        ],"draft":false}"""
        val release = UpdateManager.parseRelease(reader(json))!!
        assertEquals("0.3.0", release.version)
        assertEquals("Nouveautés", release.notes)
        assertEquals("https://x/MyIPTV-0.3.0.apk", release.apkUrl)
    }

    @Test
    fun `release sans apk ignoree`() {
        val json = """{"tag_name":"v0.3.0","body":null,"assets":[]}"""
        assertNull(UpdateManager.parseRelease(reader(json)))
    }

    @Test
    fun `release dont le tag n'est pas une version ignoree`() {
        val json = """{"tag_name":"build-6","assets":[{"name":"app-debug.apk","browser_download_url":"https://x/app-debug.apk"}]}"""
        assertNull(UpdateManager.parseRelease(reader(json)))
    }

    @Test
    fun `comparaison des versions`() {
        assertTrue(UpdateManager.isNewer("0.2.1", "0.2.0"))
        assertTrue(UpdateManager.isNewer("0.10.0", "0.9.9"))
        assertTrue(UpdateManager.isNewer("v1.0", "0.9.0"))
        assertFalse(UpdateManager.isNewer("0.2.0", "0.2.0"))
        assertFalse(UpdateManager.isNewer("0.1.9", "0.2.0"))
    }
}
