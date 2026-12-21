package com.myiptv.tv.data.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import com.myiptv.tv.core.text.FtsQuery
import com.myiptv.tv.core.text.NameNormalizer
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.toDomain
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.SearchResult
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.domain.model.StreamSort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/** Lectures du catalogue (groupes, chaînes, recherche). */
@Singleton
class CatalogRepository @Inject constructor(db: AppDatabase) {

    private val categoryDao = db.categoryDao()
    private val streamDao = db.streamDao()

    fun visibleCategories(accountId: Long, type: ContentType): Flow<List<Category>> =
        categoryDao.observeVisible(accountId, type).map { list -> list.map { it.toDomain() } }

    fun favoriteCategories(accountId: Long, type: ContentType): Flow<List<Category>> =
        categoryDao.observeFavorites(accountId, type).map { list -> list.map { it.toDomain() } }

    fun hiddenCategories(accountId: Long): Flow<List<Category>> =
        categoryDao.observeHidden(accountId).map { list -> list.map { it.toDomain() } }

    fun category(accountId: Long, type: ContentType, remoteId: String): Flow<Category?> =
        categoryDao.observeByRemote(accountId, type, remoteId).map { it?.toDomain() }

    suspend fun firstFavoriteCategory(accountId: Long, type: ContentType): Category? =
        categoryDao.firstFavorite(accountId, type)?.toDomain()

    /** Liste paginée (Paging 3) pour les gros groupes ; [sort] null = ordre du fournisseur. */
    fun streamsPaged(accountId: Long, type: ContentType, categoryRemoteId: String, sort: StreamSort?): Flow<PagingData<StreamItem>> =
        Pager(
            config = PagingConfig(pageSize = 60, prefetchDistance = 30, initialLoadSize = 120, enablePlaceholders = false),
            pagingSourceFactory = {
                if (sort == null) {
                    streamDao.pagingByCategory(accountId, type, categoryRemoteId)
                } else {
                    streamDao.pagingByCategorySorted(accountId, type, categoryRemoteId, sort.name)
                }
            },
        ).flow.map { data -> data.map { it.toDomain() } }

    suspend fun streamsOfCategory(accountId: Long, type: ContentType, categoryRemoteId: String): List<StreamItem> =
        withContext(Dispatchers.IO) {
            streamDao.listByCategory(accountId, type, categoryRemoteId).map { it.toDomain() }
        }

    suspend fun stream(id: Long): StreamItem? = streamDao.get(id)?.toDomain()

    fun count(accountId: Long, type: ContentType): Flow<Int> = streamDao.observeCount(accountId, type)

    /** Recherche instantanée, insensible à la casse et aux accents, par préfixe ; [categoryRemoteId] la limite à un groupe. */
    suspend fun search(
        accountId: Long,
        query: String,
        types: Set<ContentType>,
        categoryRemoteId: String? = null,
        limit: Int = 200,
    ): List<SearchResult> {
        val match = FtsQuery.build(query) ?: return emptyList()
        if (types.isEmpty()) return emptyList()
        val exact = NameNormalizer.normalize(query)
        return withContext(Dispatchers.IO) {
            streamDao.search(
                accountId = accountId,
                match = match,
                exact = exact,
                prefix = "$exact%",
                types = types.map { it.name },
                categoryRemoteId = categoryRemoteId,
                limit = limit,
            ).map { it.toDomain() }
        }
    }
}
