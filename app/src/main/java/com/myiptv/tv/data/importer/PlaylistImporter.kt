package com.myiptv.tv.data.importer

import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.core.text.NameNormalizer
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.CategoryEntity
import com.myiptv.tv.data.db.StreamEntity
import com.myiptv.tv.data.remote.m3u.M3uClient
import com.myiptv.tv.data.remote.m3u.M3uUrls
import com.myiptv.tv.data.remote.xmltv.XmltvImporter
import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.data.remote.xtream.XtreamErrorKind
import com.myiptv.tv.data.remote.xtream.XtreamException
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.repository.FavoritesRepository
import com.myiptv.tv.data.repository.GroupPrefsRepository
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.Credentials
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class ImportProgress(val step: String, val count: Int, val fraction: Float?)

/**
 * Import d'une playlist complète (Xtream ou M3U).
 *
 * - Parsing en streaming, insertion par lots de [BATCH_SIZE] lignes (une transaction par lot).
 * - Les données sont écrites dans une **nouvelle génération** invisible : l'interface continue
 *   d'afficher l'ancienne jusqu'à la bascule finale (atomique).
 * - Les préférences sont réappliquées avant la bascule : pas de groupe masqué qui « clignote ».
 * - Si les films ou les séries échouent, les données précédentes de ce type sont conservées.
 */
@Singleton
class PlaylistImporter @Inject constructor(
    private val db: AppDatabase,
    private val accounts: AccountRepository,
    private val api: XtreamApi,
    private val m3uClient: M3uClient,
    private val groupPrefs: GroupPrefsRepository,
    private val favorites: FavoritesRepository,
    private val settings: SettingsRepository,
    private val xmltv: XmltvImporter,
) {
    private val streamDao = db.streamDao()
    private val categoryDao = db.categoryDao()
    private val accountDao = db.accountDao()

    suspend fun import(accountId: Long, onProgress: (ImportProgress) -> Unit): Int = withContext(Dispatchers.IO) {
        val account = accountDao.get(accountId) ?: throw IllegalStateException("Compte introuvable")
        val oldGen = account.activeGen
        val newGen = oldGen + 1
        cleanupGeneration(accountId, newGen)

        var total = 0
        try {
            total = when (val credentials = accounts.credentials(accountId)) {
                is Credentials.Xtream -> importXtream(accountId, credentials, oldGen, newGen, onProgress)
                is Credentials.M3u -> importM3u(accountId, credentials, newGen, onProgress)
            }
            onProgress(ImportProgress("Finalisation…", total, 1f))
            categoryDao.updateCounts(accountId, newGen)
            groupPrefs.reapply(accountId, newGen)
            accountDao.swapGeneration(accountId, newGen, System.currentTimeMillis())
        } catch (e: Throwable) {
            withContext(NonCancellable) { cleanupGeneration(accountId, newGen) }
            throw e
        }

        // L'ancienne génération n'est plus visible : on la supprime.
        streamDao.deleteOtherGenerations(accountId, newGen)
        categoryDao.deleteOtherGenerations(accountId, newGen)
        favorites.resolveAfterRefresh(accountId)
        importGuideIfEnabled(accountId, total, onProgress)
        SafeLog.i(TAG, "Import terminé : $total éléments")
        total
    }

    /** Guide complet XMLTV (option des réglages) : un échec n'invalide pas l'import des chaînes. */
    private suspend fun importGuideIfEnabled(accountId: Long, total: Int, onProgress: (ImportProgress) -> Unit) {
        if (!settings.current().xmltvEnabled) return
        val credentials = accounts.credentials(accountId) as? Credentials.Xtream ?: return
        onProgress(ImportProgress("Guide des programmes…", total, null))
        try {
            val programs = xmltv.import(accountId, credentials) { n -> onProgress(ImportProgress("Guide des programmes…", n, null)) }
            SafeLog.i(TAG, "Guide XMLTV : $programs programmes")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            SafeLog.w(TAG, "Guide XMLTV indisponible", e)
        }
    }

    private suspend fun cleanupGeneration(accountId: Long, gen: Int) {
        streamDao.deleteGeneration(accountId, gen)
        categoryDao.deleteGeneration(accountId, gen)
    }

    // -----------------------------------------------------------------------------------------
    // Xtream
    // -----------------------------------------------------------------------------------------

    private suspend fun importXtream(
        accountId: Long,
        credentials: Credentials.Xtream,
        oldGen: Int,
        newGen: Int,
        onProgress: (ImportProgress) -> Unit,
    ): Int {
        onProgress(ImportProgress("Connexion au serveur…", 0, null))
        val info = try {
            api.accountInfo(credentials)
        } catch (e: XtreamException) {
            null
        }
        if (info != null) {
            if (!info.auth) throw XtreamException(XtreamErrorKind.AUTH, "Identifiants refusés par le serveur.")
            accounts.updateStatus(accountId, info)
        }

        var total = 0
        for (type in ContentType.values()) {
            val label = labelOf(type)
            try {
                total += importXtreamType(accountId, credentials, type, newGen, label, total, onProgress)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (type == ContentType.LIVE) throw e
                SafeLog.w(TAG, "Import « $label » impossible : conservation des données précédentes", e)
                streamDao.deleteGenerationType(accountId, newGen, type)
                categoryDao.deleteGenerationType(accountId, newGen, type)
                if (oldGen > 0) {
                    categoryDao.copyType(accountId, type, oldGen, newGen)
                    streamDao.copyType(accountId, type, oldGen, newGen)
                    total += streamDao.countGeneration(accountId, newGen, type)
                }
            }
        }
        return total
    }

    private suspend fun importXtreamType(
        accountId: Long,
        credentials: Credentials.Xtream,
        type: ContentType,
        gen: Int,
        label: String,
        base: Int,
        onProgress: (ImportProgress) -> Unit,
    ): Int {
        onProgress(ImportProgress("$label : catégories…", base, null))
        val remoteCategories = api.categories(credentials, type)
        val known = HashSet<String>()
        val categoryEntities = ArrayList<CategoryEntity>(remoteCategories.size)
        remoteCategories.forEachIndexed { index, c ->
            if (known.add(c.id)) {
                val name = c.name.trim().ifEmpty { "Catégorie ${c.id}" }
                categoryEntities.add(
                    CategoryEntity(
                        accountId = accountId,
                        gen = gen,
                        type = type,
                        remoteId = c.id,
                        name = name,
                        normName = NameNormalizer.normalize(name),
                        providerOrder = index,
                    ),
                )
            }
        }
        categoryDao.insertAll(categoryEntities)

        val missingCategories = LinkedHashSet<String>()
        val batch = ArrayList<StreamEntity>(BATCH_SIZE)
        var position = 0
        var fraction: Float? = null

        api.streams(
            credentials = credentials,
            type = type,
            onProgress = { read, length -> fraction = if (length > 0) (read.toFloat() / length).coerceIn(0f, 1f) else null },
        ) { item ->
            val categoryId = item.categoryId ?: UNCATEGORIZED
            if (categoryId !in known) missingCategories.add(categoryId)
            val name = item.name.trim().ifEmpty { "Sans nom" }
            batch.add(
                StreamEntity(
                    accountId = accountId,
                    gen = gen,
                    type = type,
                    remoteId = item.remoteId,
                    categoryRemoteId = categoryId,
                    name = name,
                    normName = NameNormalizer.normalize(name),
                    icon = item.icon,
                    num = item.num ?: (position + 1),
                    position = position,
                    epgChannelId = item.epgChannelId,
                    tvArchive = item.tvArchive,
                    containerExt = item.containerExt,
                    directUrl = null,
                    rating = item.rating,
                    added = item.added ?: 0L,
                ),
            )
            position++
            if (batch.size >= BATCH_SIZE) {
                streamDao.insertAll(batch)
                batch.clear()
                onProgress(ImportProgress("$label…", base + position, fraction))
            }
        }
        if (batch.isNotEmpty()) streamDao.insertAll(batch)

        if (missingCategories.isNotEmpty()) {
            categoryDao.insertAll(
                missingCategories.mapIndexed { index, id ->
                    val name = if (id == UNCATEGORIZED) "Sans catégorie" else "Autres ($id)"
                    CategoryEntity(
                        accountId = accountId,
                        gen = gen,
                        type = type,
                        remoteId = id,
                        name = name,
                        normName = NameNormalizer.normalize(name),
                        providerOrder = 100_000 + index,
                    )
                },
            )
        }
        onProgress(ImportProgress("$label…", base + position, 1f))
        return position
    }

    // -----------------------------------------------------------------------------------------
    // M3U
    // -----------------------------------------------------------------------------------------

    private suspend fun importM3u(
        accountId: Long,
        credentials: Credentials.M3u,
        gen: Int,
        onProgress: (ImportProgress) -> Unit,
    ): Int {
        onProgress(ImportProgress("Téléchargement de la playlist…", 0, null))
        val categories = LinkedHashMap<Pair<ContentType, String>, CategoryEntity>()
        val batch = ArrayList<StreamEntity>(BATCH_SIZE)
        var position = 0
        var fraction: Float? = null

        m3uClient.parse(
            url = credentials.url,
            onProgress = { read, length -> fraction = if (length > 0) (read.toFloat() / length).coerceIn(0f, 1f) else null },
        ) { entry ->
            val type = M3uUrls.guessType(entry.url)
            val groupName = entry.group?.trim()?.takeIf { it.isNotEmpty() } ?: "Sans catégorie"
            val groupNorm = NameNormalizer.normalize(groupName)
            val category = categories.getOrPut(type to groupNorm) {
                CategoryEntity(
                    accountId = accountId,
                    gen = gen,
                    type = type,
                    remoteId = groupNorm.ifEmpty { UNCATEGORIZED },
                    name = groupName,
                    normName = groupNorm,
                    providerOrder = categories.size,
                )
            }
            val name = entry.name.trim().ifEmpty { "Sans nom" }
            batch.add(
                StreamEntity(
                    accountId = accountId,
                    gen = gen,
                    type = type,
                    remoteId = M3uUrls.stableId(entry.url),
                    categoryRemoteId = category.remoteId,
                    name = name,
                    normName = NameNormalizer.normalize(name),
                    icon = entry.logo,
                    num = entry.channelNumber ?: (position + 1),
                    position = position,
                    epgChannelId = entry.tvgId,
                    tvArchive = false,
                    containerExt = M3uUrls.containerExtension(entry.url),
                    directUrl = M3uUrls.toTemplate(entry.url, credentials.username, credentials.password),
                    rating = null,
                    added = 0L,
                ),
            )
            position++
            if (batch.size >= BATCH_SIZE) {
                streamDao.insertAll(batch)
                batch.clear()
                onProgress(ImportProgress("Chaînes…", position, fraction))
            }
        }
        if (batch.isNotEmpty()) streamDao.insertAll(batch)
        categoryDao.insertAll(categories.values.toList())
        return position
    }

    private fun labelOf(type: ContentType) = when (type) {
        ContentType.LIVE -> "Chaînes"
        ContentType.VOD -> "Films"
        ContentType.SERIES -> "Séries"
    }

    companion object {
        const val BATCH_SIZE = 500
        const val UNCATEGORIZED = "__none__"
        private const val TAG = "Importer"
    }
}
