package com.myiptv.tv.data.repository

import android.database.sqlite.SQLiteConstraintException
import androidx.room.withTransaction
import com.myiptv.tv.core.text.NameNormalizer
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.CategoryPrefEntity
import com.myiptv.tv.data.db.HideRuleEntity
import com.myiptv.tv.data.db.toDomain
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.HideRule
import com.myiptv.tv.domain.prefs.CategoryKey
import com.myiptv.tv.domain.prefs.CategoryPreference
import com.myiptv.tv.domain.prefs.PreferenceResolver
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.Collections
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Préférences des groupes (masqué, favori, ordre, renommage) et règles de masquage par mot-clé.
 * Les préférences sont stockées à part et réappliquées sur les catégories après chaque modification
 * et après chaque rafraîchissement de la playlist.
 */
@Singleton
class GroupPrefsRepository @Inject constructor(private val db: AppDatabase) {

    private val categoryDao = db.categoryDao()
    private val prefDao = db.categoryPrefDao()
    private val ruleDao = db.hideRuleDao()
    private val accountDao = db.accountDao()

    val rules: Flow<List<HideRule>> = ruleDao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun setHidden(category: Category, hidden: Boolean) =
        updatePref(category) { it.copy(hidden = hidden) }

    suspend fun setFavorite(category: Category, favorite: Boolean) {
        val order = if (favorite) prefDao.maxFavOrder(category.accountId, category.type) + 1 else 0
        updatePref(category) { it.copy(favorite = favorite, favOrder = order) }
    }

    /** Retire tous les groupes favoris du compte (les autres préférences sont conservées). */
    suspend fun clearFavorites(accountId: Long) {
        db.withTransaction {
            prefDao.clearFavorites(accountId)
            reapply(accountId)
        }
    }

    suspend fun rename(category: Category, newName: String?) {
        val clean = newName?.trim()?.takeIf { it.isNotEmpty() && it != category.originalName }
        updatePref(category) { it.copy(customName = clean) }
    }

    /** Monte (up = true) ou descend un groupe favori dans l'ordre d'affichage. */
    suspend fun moveFavorite(category: Category, up: Boolean) {
        db.withTransaction {
            val favorites = prefDao.favorites(category.accountId, category.type).toMutableList()
            val index = favorites.indexOfFirst { it.normName == category.normName }
            if (index < 0) return@withTransaction
            val target = if (up) index - 1 else index + 1
            if (target !in favorites.indices) return@withTransaction
            Collections.swap(favorites, index, target)
            favorites.forEachIndexed { i, pref -> prefDao.updateFavOrder(pref.id, i + 1) }
            reapply(category.accountId)
        }
    }

    suspend fun addRule(keyword: String): Boolean {
        val clean = keyword.trim()
        val normalized = NameNormalizer.normalize(clean)
        if (normalized.isEmpty()) return false
        ruleDao.insert(HideRuleEntity(keyword = clean, normKeyword = normalized))
        reapplyAllAccounts()
        return true
    }

    suspend fun deleteRule(id: Long) {
        ruleDao.delete(id)
        reapplyAllAccounts()
    }

    private suspend fun reapplyAllAccounts() {
        for (account in accountDao.all()) reapply(account.id)
    }

    /**
     * Recalcule l'état (masqué / favori / ordre / nom) de toutes les catégories d'une génération.
     * [gen] = null : génération active.
     */
    suspend fun reapply(accountId: Long, gen: Int? = null) {
        db.withTransaction {
            val generation = gen ?: accountDao.get(accountId)?.activeGen ?: return@withTransaction
            val categories = categoryDao.listGeneration(accountId, generation)
            val prefs = prefDao.all(accountId)
            val rules = ruleDao.all().map { it.normKeyword }
            val resolution = PreferenceResolver.resolve(
                categories = categories.map { CategoryKey(it.id, it.type, it.remoteId, it.normName) },
                preferences = prefs.map {
                    CategoryPreference(it.id, it.type, it.normName, it.remoteId, it.hidden, it.favorite, it.favOrder, it.customName)
                },
                normalizedRules = rules,
            )
            categoryDao.resetState(accountId, generation)
            for (r in resolution.categories) {
                if (r.hidden || r.favorite || r.customName != null) {
                    categoryDao.applyState(r.categoryId, r.hidden, r.favorite, r.favOrder, r.customName)
                }
            }
            resolution.remoteIdUpdates.forEach { (prefId, remoteId) -> prefDao.updateRemoteId(prefId, remoteId) }
            resolution.normNameUpdates.forEach { (prefId, normName) ->
                try {
                    prefDao.updateNormName(prefId, normName)
                } catch (_: SQLiteConstraintException) {
                    // Une préférence existe déjà sous ce nom : on garde l'existante.
                }
            }
        }
    }

    private suspend fun updatePref(category: Category, transform: (CategoryPrefEntity) -> CategoryPrefEntity) {
        db.withTransaction {
            val existing = prefDao.find(category.accountId, category.type, category.normName)
            val base = existing ?: CategoryPrefEntity(
                accountId = category.accountId,
                type = category.type,
                normName = category.normName,
                remoteId = category.remoteId,
            )
            val updated = transform(base).copy(remoteId = category.remoteId, updatedAt = System.currentTimeMillis())
            if (existing == null) prefDao.insert(updated) else prefDao.update(updated)
            reapply(category.accountId)
        }
    }
}
