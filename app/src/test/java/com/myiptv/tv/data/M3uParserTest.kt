package com.myiptv.tv.data

import com.myiptv.tv.data.remote.m3u.M3uEntry
import com.myiptv.tv.data.remote.m3u.M3uParser
import com.myiptv.tv.data.remote.m3u.M3uUrls
import com.myiptv.tv.domain.model.ContentType
import kotlinx.coroutines.test.runTest
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uParserTest {

    private val playlist = "﻿#EXTM3U x-tvg-url=\"http://epg.exemple/guide.xml\"\r\n" +
        "#EXTINF:-1 tvg-id=\"tf1.fr\" tvg-name=\"TF1 HD\" tvg-logo=\"http://logo/tf1.png\" group-title=\"France\",TF1 HD\r\n" +
        "http://exemple.com:8080/jean/secret/101\r\n" +
        "\r\n" +
        "#EXTINF:-1 tvg-id=\"\" group-title=\"Sport, Live\",beIN Sports 1, le direct\n" +
        "#EXTVLCOPT:http-user-agent=Test\n" +
        "http://exemple.com:8080/jean/secret/202.ts\n" +
        "#EXTINF:-1,Sans groupe\n" +
        "#EXTGRP:Divers\n" +
        "http://autre.exemple/flux.m3u8\n" +
        "#EXTINF:0 tvg-name=\"Film\" group-title=\"VOD\",\n" +
        "http://exemple.com:8080/movie/jean/secret/555.mkv\n"

    private suspend fun parseAll(text: String): List<M3uEntry> {
        val out = ArrayList<M3uEntry>()
        M3uParser.parse(Buffer().writeUtf8(text)) { out.add(it) }
        return out
    }

    @Test
    fun `parse les attributs et le titre`() = runTest {
        val entries = parseAll(playlist)
        assertEquals(4, entries.size)
        val tf1 = entries[0]
        assertEquals("TF1 HD", tf1.name)
        assertEquals("tf1.fr", tf1.tvgId)
        assertEquals("http://logo/tf1.png", tf1.logo)
        assertEquals("France", tf1.group)
        assertEquals("http://exemple.com:8080/jean/secret/101", tf1.url)
    }

    @Test
    fun `virgules dans les attributs et le titre`() = runTest {
        val bein = parseAll(playlist)[1]
        assertEquals("Sport, Live", bein.group)
        assertEquals("beIN Sports 1, le direct", bein.name)
        assertNull(bein.tvgId)
    }

    @Test
    fun `EXTGRP et titre vide`() = runTest {
        val entries = parseAll(playlist)
        assertEquals("Divers", entries[2].group)
        assertEquals("Film", entries[3].name)
    }

    @Test
    fun `gabarit d URL sans identifiants`() {
        val template = M3uUrls.toTemplate("http://exemple.com:8080/jean/secret/101", "jean", "secret")
        assertEquals("http://exemple.com:8080/{u}/{p}/101", template)
        assertEquals("http://exemple.com:8080/jean/secret/101", M3uUrls.fromTemplate(template, "jean", "secret"))
        val query = M3uUrls.toTemplate("http://h/play?username=jean&password=secret&id=1", "jean", "secret")
        assertEquals("http://h/play?username={u}&password={p}&id=1", query)
    }

    @Test
    fun `type et identifiant stable`() {
        assertEquals(ContentType.VOD, M3uUrls.guessType("http://h/movie/u/p/555.mkv"))
        assertEquals(ContentType.LIVE, M3uUrls.guessType("http://h/u/p/101"))
        assertEquals("101", M3uUrls.stableId("http://h/u/p/101"))
        assertEquals("202", M3uUrls.stableId("http://h/u/p/202.ts"))
        val hashed = M3uUrls.stableId("http://autre.exemple/flux.m3u8")
        assertEquals(16, hashed.length)
        assertEquals(hashed, M3uUrls.stableId("http://autre.exemple/flux.m3u8"))
        assertEquals("mkv", M3uUrls.containerExtension("http://h/movie/u/p/555.mkv"))
    }
}
