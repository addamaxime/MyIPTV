package com.myiptv.tv.domain

import com.myiptv.tv.core.text.NameNormalizer
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.prefs.CategoryKey
import com.myiptv.tv.domain.prefs.CategoryPreference
import com.myiptv.tv.domain.prefs.FavoriteResolver
import com.myiptv.tv.domain.prefs.PreferenceResolver
import com.myiptv.tv.domain.prefs.StreamKey
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferenceResolverTest {

    private val live = ContentType.LIVE

    private fun cat(id: Long, remoteId: String, name: String) =
        CategoryKey(id, live, remoteId, NameNormalizer.normalize(name))

    private fun pref(
        id: Long,
        name: String,
        remoteId: String?,
        hidden: Boolean = false,
        favorite: Boolean = false,
        favOrder: Int = 0,
        customName: String? = null,
    ) = CategoryPreference(id, live, NameNormalizer.normalize(name), remoteId, hidden, favorite, favOrder, customName)

    @Test
    fun `preferences reappliquees quand les category_id changent`() {
        // Avant : France=1, Sport=2. Le fournisseur régénère : France=41, Sport=42.
        val prefs = listOf(
            pref(1, "France", "1", favorite = true, favOrder = 1, customName = "Mes chaînes FR"),
            pref(2, "Sport", "2", hidden = true),
        )
        val after = listOf(cat(10, "41", "France"), cat(11, "42", "Sport"), cat(12, "43", "Info"))
        val result = PreferenceResolver.resolve(after, prefs, emptyList())

        val france = result.categories.first { it.categoryId == 10L }
        assertTrue(france.favorite)
        assertEquals(1, france.favOrder)
        assertEquals("Mes chaînes FR", france.customName)
        assertTrue(result.categories.first { it.categoryId == 11L }.hidden)
        assertFalse(result.categories.first { it.categoryId == 12L }.hidden)
        // La clé secondaire (category_id) est mise à jour.
        assertEquals(mapOf(1L to "41", 2L to "42"), result.remoteIdUpdates)
    }

    @Test
    fun `un identifiant reattribue a un autre groupe n herite pas des preferences`() {
        // « France » (id 5) était masqué ; après régénération, l'id 5 désigne « Sport ».
        val prefs = listOf(pref(1, "France", "5", hidden = true))
        val after = listOf(cat(10, "5", "Sport"), cat(11, "9", "France"))
        val result = PreferenceResolver.resolve(after, prefs, emptyList())
        assertFalse(result.categories.first { it.categoryId == 10L }.hidden)
        assertTrue(result.categories.first { it.categoryId == 11L }.hidden)
    }

    @Test
    fun `groupe renomme par le fournisseur retrouve par son category_id`() {
        val prefs = listOf(pref(1, "France HD", "7", hidden = true))
        val after = listOf(cat(10, "7", "France FHD"))
        val result = PreferenceResolver.resolve(after, prefs, emptyList())
        assertTrue(result.categories.single().hidden)
        assertEquals(mapOf(1L to "france fhd"), result.normNameUpdates)
    }

    @Test
    fun `regles de masquage par mot-cle insensibles a la casse et aux accents`() {
        val rules = listOf("xxx", "|ar|", "vod").map { NameNormalizer.normalize(it) }
        val after = listOf(
            cat(1, "1", "XXX Adultes"),
            cat(2, "2", "|AR| beIN"),
            cat(3, "3", "France"),
            cat(4, "4", "Films VOD"),
        )
        val result = PreferenceResolver.resolve(after, emptyList(), rules)
        assertEquals(listOf(true, true, false, true), result.categories.map { it.hidden })
        assertEquals("xxx", result.categories[0].hiddenByRule)
        assertNull(result.categories[2].hiddenByRule)
    }

    @Test
    fun `favori retrouve par nom quand le stream_id change`() = runTest {
        val keys = listOf(
            StreamKey(1, live, "101", "tf1 hd"),
            StreamKey(2, live, "102", "france 2"),
            StreamKey(3, live, "103", "disparue"),
        )
        val current = mapOf("201" to "tf1 hd", "102" to "france 2")
        val updates = FavoriteResolver.resolve(
            keys,
            exists = { _, remoteId -> remoteId in current },
            findRemoteIdByName = { _, name -> current.entries.firstOrNull { it.value == name }?.key },
        )
        assertEquals(mapOf(1L to "201"), updates)
    }
}
