package com.myiptv.tv.core

import com.myiptv.tv.core.text.FtsQuery
import com.myiptv.tv.core.text.NameNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameNormalizerTest {

    @Test
    fun `minuscules sans accents et espaces réduits`() {
        assertEquals("tele matin", NameNormalizer.normalize("  Télé   MATIN "))
        assertEquals("francais", NameNormalizer.normalize("Français"))
        assertEquals("equipe tv", NameNormalizer.normalize("ÉQUIPE TV"))
    }

    @Test
    fun `ligatures et lettres speciales`() {
        assertEquals("coeur", NameNormalizer.normalize("Cœur"))
        assertEquals("strasse", NameNormalizer.normalize("Straße"))
        assertEquals("ostergard", NameNormalizer.normalize("Østergård"))
    }

    @Test
    fun `ponctuation conservee pour les regles mais pas pour les mots`() {
        assertEquals("|ar| bein sports", NameNormalizer.normalize("|AR| beIN Sports"))
        assertEquals(listOf("ar", "bein", "sports"), NameNormalizer.tokens("|AR| beIN Sports"))
    }

    @Test
    fun `entrees vides`() {
        assertEquals("", NameNormalizer.normalize(null))
        assertEquals("", NameNormalizer.normalize(""))
        assertEquals(emptyList<String>(), NameNormalizer.tokens("  -- "))
    }

    @Test
    fun `requete FTS par prefixe sans accents`() {
        assertEquals("tele*", FtsQuery.build("Télé"))
        assertEquals("tf1* hd*", FtsQuery.build("TF1 HD"))
        assertEquals("canal*", FtsQuery.build("\"canal\"*"))
        assertNull(FtsQuery.build("   "))
        assertNull(FtsQuery.build("*\"()"))
    }

    @Test
    fun `la recherche tele trouve Tele`() {
        // Même normalisation côté index et côté requête : « tele » est un préfixe du nom indexé.
        val indexed = NameNormalizer.normalize("Télé Matin HD")
        val tokens = FtsQuery.build("tele")!!.split(' ').map { it.removeSuffix("*") }
        val indexedTokens = NameNormalizer.tokens(indexed)
        tokens.forEach { t -> assert(indexedTokens.any { it.startsWith(t) }) }
    }
}
