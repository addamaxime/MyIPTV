package com.myiptv.tv

import androidx.paging.PagingSource
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.myiptv.tv.core.text.NameNormalizer
import com.myiptv.tv.data.db.AccountEntity
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.CategoryEntity
import com.myiptv.tv.data.db.StreamEntity
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.domain.model.AccountType
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamSort
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Recherche FTS4 réelle (SQLite de l'appareil) : accents, casse, préfixe, groupes masqués. */
@RunWith(AndroidJUnit4::class)
class SearchDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var catalog: CatalogRepository
    private var accountId = 0L

    @Before
    fun setUp() = runTest {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()
        catalog = CatalogRepository(db)
        accountId = db.accountDao().insert(
            AccountEntity(name = "Test", type = AccountType.M3U, serverUrl = "", usernameEnc = "", secretEnc = "", isActive = true, activeGen = 1),
        )
        db.categoryDao().insertAll(
            listOf(
                CategoryEntity(accountId = accountId, gen = 1, type = ContentType.LIVE, remoteId = "1", name = "France", normName = "france", providerOrder = 0),
                CategoryEntity(accountId = accountId, gen = 1, type = ContentType.LIVE, remoteId = "2", name = "Masqué", normName = "masque", providerOrder = 1, isHidden = true),
            ),
        )
        val names = listOf("Télé Matin HD" to "1", "TF1 HD" to "1", "Équipe TV" to "1", "Télé Cachée" to "2")
        db.streamDao().insertAll(
            names.mapIndexed { i, (name, cat) ->
                StreamEntity(
                    accountId = accountId, gen = 1, type = ContentType.LIVE, remoteId = "$i", categoryRemoteId = cat,
                    name = name, normName = NameNormalizer.normalize(name), icon = null, num = i, position = i,
                    epgChannelId = null, tvArchive = false, containerExt = null, directUrl = null, rating = null, added = 0,
                )
            },
        )
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun rechercheSansAccentsNiCasse() = runTest {
        val results = catalog.search(accountId, "tele", setOf(ContentType.LIVE))
        assertEquals(listOf("Télé Matin HD"), results.map { it.item.name })
        assertEquals("France", results.single().categoryName)
    }

    @Test
    fun rechercheParPrefixeEtPlusieursMots() = runTest {
        assertEquals("TF1 HD", catalog.search(accountId, "tf", setOf(ContentType.LIVE)).first().item.name)
        assertEquals("Équipe TV", catalog.search(accountId, "EQUIPE t", setOf(ContentType.LIVE)).single().item.name)
    }

    @Test
    fun triDesFilms() = runTest {
        val ratings = listOf("Bravo" to "7.5", "alpha" to "", "Élan" to "10", "Delta" to "8,2", "Charlie" to null, "Zoulou" to "0")
        db.streamDao().insertAll(
            ratings.mapIndexed { i, (name, rating) ->
                StreamEntity(
                    accountId = accountId, gen = 1, type = ContentType.VOD, remoteId = "v$i", categoryRemoteId = "10",
                    name = name, normName = NameNormalizer.normalize(name), icon = null, num = i, position = i,
                    epgChannelId = null, tvArchive = false, containerExt = null, directUrl = null, rating = rating, added = 0,
                )
            },
        )
        suspend fun names(sort: StreamSort): List<String> {
            val source = db.streamDao().pagingByCategorySorted(accountId, ContentType.VOD, "10", sort.name)
            val page = source.load(PagingSource.LoadParams.Refresh(null, 20, false)) as PagingSource.LoadResult.Page
            return page.data.map { it.name }
        }
        assertEquals(listOf("Élan", "Delta", "Bravo", "alpha", "Charlie", "Zoulou"), names(StreamSort.RATING_DESC))
        assertEquals(listOf("Bravo", "Delta", "Élan", "alpha", "Charlie", "Zoulou"), names(StreamSort.RATING_ASC))
        assertEquals(listOf("alpha", "Bravo", "Charlie", "Delta", "Élan", "Zoulou"), names(StreamSort.NAME_ASC))
        assertEquals(listOf("Zoulou", "Élan", "Delta", "Charlie", "Bravo", "alpha"), names(StreamSort.NAME_DESC))
    }

    @Test
    fun rechercheDansUnSeulGroupe() = runTest {
        // Même identifiant de groupe pour les films et les séries : le type doit les départager.
        val titles = listOf(
            Triple(ContentType.VOD, "10", "Matrix"),
            Triple(ContentType.VOD, "11", "Matrix Reloaded"),
            Triple(ContentType.SERIES, "10", "Matrix la série"),
        )
        db.categoryDao().insertAll(
            titles.mapIndexed { i, (type, cat, _) ->
                CategoryEntity(accountId = accountId, gen = 1, type = type, remoteId = cat, name = "G$i", normName = "g$i", providerOrder = i)
            },
        )
        db.streamDao().insertAll(
            titles.mapIndexed { i, (type, cat, name) ->
                StreamEntity(
                    accountId = accountId, gen = 1, type = type, remoteId = "t$i", categoryRemoteId = cat,
                    name = name, normName = NameNormalizer.normalize(name), icon = null, num = i, position = i,
                    epgChannelId = null, tvArchive = false, containerExt = null, directUrl = null, rating = null, added = 0,
                )
            },
        )
        suspend fun names(type: ContentType, group: String?) =
            catalog.search(accountId, "matrix", setOf(type), group).map { it.item.name }
        assertEquals(listOf("Matrix"), names(ContentType.VOD, "10"))
        assertEquals(listOf("Matrix la série"), names(ContentType.SERIES, "10"))
        assertEquals(2, names(ContentType.VOD, null).size)
    }

    @Test
    fun groupesMasquesExclus() = runTest {
        assertTrue(catalog.search(accountId, "cachee", setOf(ContentType.LIVE)).isEmpty())
    }
}
