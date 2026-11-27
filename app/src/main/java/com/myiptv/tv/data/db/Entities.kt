package com.myiptv.tv.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions
import androidx.room.Index
import androidx.room.PrimaryKey
import com.myiptv.tv.domain.model.AccountType
import com.myiptv.tv.domain.model.ContentType

/**
 * Compte IPTV. Les identifiants sont chiffrés (Android Keystore) : [usernameEnc] et [secretEnc]
 * (mot de passe Xtream ou URL M3U complète). [activeGen] désigne la génération de données visible.
 */
@Entity(tableName = "accounts")
data class AccountEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val type: AccountType,
    val serverUrl: String,
    val usernameEnc: String,
    val secretEnc: String,
    val isActive: Boolean = false,
    val activeGen: Int = 0,
    val lastRefreshAt: Long = 0,
    val status: String? = null,
    val expDate: Long? = null,
    val maxConnections: Int? = null,
    val activeConnections: Int? = null,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Groupe (catégorie). Les colonnes d'état sont dénormalisées depuis [CategoryPrefEntity] et les règles. */
@Entity(
    tableName = "categories",
    indices = [
        Index(value = ["accountId", "gen", "type", "remoteId"], unique = true),
        Index(value = ["accountId", "gen", "type", "isHidden", "isFavorite"]),
    ],
)
data class CategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val gen: Int,
    val type: ContentType,
    val remoteId: String,
    val name: String,
    val normName: String,
    val providerOrder: Int,
    val isHidden: Boolean = false,
    val isFavorite: Boolean = false,
    val favOrder: Int = 0,
    val customName: String? = null,
    val channelCount: Int = 0,
)

/** Chaîne live, film ou série. */
@Entity(
    tableName = "streams",
    indices = [
        Index(value = ["accountId", "gen", "type", "categoryRemoteId", "position"]),
        Index(value = ["accountId", "gen", "type", "remoteId"]),
    ],
)
data class StreamEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val gen: Int,
    val type: ContentType,
    val remoteId: String,
    val categoryRemoteId: String,
    val name: String,
    val normName: String,
    val icon: String?,
    val num: Int,
    val position: Int,
    val epgChannelId: String?,
    val tvArchive: Boolean,
    val containerExt: String?,
    val directUrl: String?,
    val rating: String?,
    val added: Long,
)

/**
 * Index plein texte FTS4 (« external content » sur `streams`, synchronisé par les triggers Room).
 * `remove_diacritics=1` est supporté par toutes les versions de SQLite d'Android (≥ API 21) ;
 * les accents sont de toute façon supprimés en amont par NameNormalizer.
 */
@Fts4(
    contentEntity = StreamEntity::class,
    tokenizer = FtsOptions.TOKENIZER_UNICODE61,
    tokenizerArgs = ["remove_diacritics=1"],
)
@Entity(tableName = "streams_fts")
data class StreamFtsEntity(
    @ColumnInfo(name = "normName") val normName: String,
)

/** Préférences d'un groupe, indexées par une clé stable : type + nom normalisé. */
@Entity(
    tableName = "category_prefs",
    indices = [Index(value = ["accountId", "type", "normName"], unique = true)],
)
data class CategoryPrefEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val type: ContentType,
    val normName: String,
    val remoteId: String?,
    val hidden: Boolean = false,
    val favorite: Boolean = false,
    val favOrder: Int = 0,
    val customName: String? = null,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Règle de masquage par mot-clé (globale, insensible à la casse et aux accents). */
@Entity(tableName = "hide_rules", indices = [Index(value = ["normKeyword"], unique = true)])
data class HideRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val keyword: String,
    val normKeyword: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "favorite_channels",
    indices = [Index(value = ["accountId", "type", "remoteId"], unique = true)],
)
data class FavoriteChannelEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val type: ContentType,
    val remoteId: String,
    val normName: String,
    val sortOrder: Int = 0,
    val addedAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "recents",
    indices = [Index(value = ["accountId", "type", "remoteId"], unique = true)],
)
data class RecentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val type: ContentType,
    val remoteId: String,
    val normName: String,
    val watchedAt: Long = System.currentTimeMillis(),
)

/** Reprise de lecture (films : remoteId = stream_id ; épisodes : remoteId = episode_id, parentId = series_id). */
@Entity(tableName = "playback_positions", primaryKeys = ["accountId", "type", "remoteId"])
data class PlaybackPositionEntity(
    val accountId: Long,
    val type: ContentType,
    val remoteId: String,
    val parentId: String?,
    val positionMs: Long,
    val durationMs: Long,
    val updatedAt: Long = System.currentTimeMillis(),
)

/** Programme du guide complet XMLTV. */
@Entity(
    tableName = "epg_programs",
    indices = [Index(value = ["accountId", "channelId", "startMs"])],
)
data class EpgProgramEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val accountId: Long,
    val channelId: String,
    val startMs: Long,
    val endMs: Long,
    val title: String,
    val description: String?,
)

/** Résultat de recherche : la chaîne + le nom d'affichage de son groupe. */
data class SearchRow(
    @Embedded val stream: StreamEntity,
    val categoryName: String,
)
