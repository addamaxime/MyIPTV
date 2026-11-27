package com.myiptv.tv.core

import com.myiptv.tv.core.log.LogSanitizer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class LogSanitizerTest {

    @After
    fun tearDown() = LogSanitizer.clearSecrets()

    @Test
    fun `masque les identifiants dans le chemin des URLs de lecture`() {
        assertEquals(
            "http://exemple.com:8080/live/***/***/123.ts",
            LogSanitizer.sanitize("http://exemple.com:8080/live/jean/s3cret/123.ts"),
        )
        assertEquals(
            "http://h/movie/***/***/9.mkv",
            LogSanitizer.sanitize("http://h/movie/jean/s3cret/9.mkv"),
        )
        assertEquals(
            "http://h/series/***/***/77.mp4",
            LogSanitizer.sanitize("http://h/series/jean/s3cret/77.mp4"),
        )
    }

    @Test
    fun `masque les parametres de requete`() {
        val out = LogSanitizer.sanitize("http://h/player_api.php?username=jean&password=s3cret&action=get_live_streams")
        assertEquals("http://h/player_api.php?username=***&password=***&action=get_live_streams", out)
    }

    @Test
    fun `masque les secrets enregistres partout`() {
        LogSanitizer.registerSecret("MonMotDePasse42")
        val out = LogSanitizer.sanitize("Erreur sur http://h:80/jean/MonMotDePasse42/123 (MonMotDePasse42)")
        assertFalse(out.contains("MonMotDePasse42"))
    }

    @Test
    fun `decrit les exceptions sans fuite`() {
        val error = IOException("Unable to connect to http://h/live/jean/s3cret/1.ts", IOException("password=s3cret"))
        val out = LogSanitizer.describe(error)
        assertFalse(out.contains("s3cret"))
        assertTrue(out.contains("IOException"))
    }

    @Test
    fun `texte sans identifiant inchange`() {
        assertEquals("Lecture démarrée", LogSanitizer.sanitize("Lecture démarrée"))
        assertEquals("null", LogSanitizer.sanitize(null))
    }
}
