package com.myiptv.tv.data.repository

import androidx.room.withTransaction
import com.myiptv.tv.core.log.LogSanitizer
import com.myiptv.tv.core.security.CredentialCipher
import com.myiptv.tv.data.db.AccountEntity
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.toDomain
import com.myiptv.tv.data.remote.m3u.M3uClient
import com.myiptv.tv.data.remote.xtream.XtreamApi
import com.myiptv.tv.data.remote.xtream.XtreamErrorKind
import com.myiptv.tv.data.remote.xtream.XtreamException
import com.myiptv.tv.data.remote.xtream.XtreamUrls
import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.AccountStatusInfo
import com.myiptv.tv.domain.model.AccountType
import com.myiptv.tv.domain.model.Credentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/** Données saisies par l'utilisateur (télécommande ou téléphone). */
sealed interface AccountInput {
    data class Xtream(val server: String, val username: String, val password: String) : AccountInput {
        override fun toString() = "Xtream(server=$server, username=***, password=***)"
    }

    data class M3u(val url: String) : AccountInput {
        override fun toString() = "M3u(url=***)"
    }
}

/** Résultat d'un test de connexion réussi ; [input] est la version normalisée des données. */
data class ConnectionTest(val input: AccountInput, val info: AccountStatusInfo?, val message: String)

@Singleton
class AccountRepository @Inject constructor(
    private val db: AppDatabase,
    private val cipher: CredentialCipher,
    private val api: XtreamApi,
    private val m3uClient: M3uClient,
) {
    private val dao = db.accountDao()
    private val credentialCache = ConcurrentHashMap<Long, Credentials>()

    val activeAccount: Flow<Account?> = dao.observeActive().map { it?.toDomain() }.distinctUntilChanged()
    val accounts: Flow<List<Account>> = dao.observeAll().map { list -> list.map { it.toDomain() } }

    suspend fun getActive(): Account? = dao.getActive()?.toDomain()
    suspend fun get(id: Long): Account? = dao.get(id)?.toDomain()

    /** Identifiants déchiffrés (mis en cache en mémoire uniquement). */
    suspend fun credentials(accountId: Long): Credentials {
        credentialCache[accountId]?.let { return it }
        return withContext(Dispatchers.IO) {
            val entity = dao.get(accountId) ?: throw IllegalStateException("Compte introuvable")
            val credentials = when (entity.type) {
                AccountType.XTREAM -> Credentials.Xtream(
                    server = entity.serverUrl,
                    username = cipher.decrypt(entity.usernameEnc),
                    password = cipher.decrypt(entity.secretEnc),
                )
                AccountType.M3U -> {
                    val url = cipher.decrypt(entity.secretEnc)
                    val parsed = url.toHttpUrlOrNull()
                    Credentials.M3u(url, parsed?.queryParameter("username"), parsed?.queryParameter("password"))
                }
            }
            registerSecrets(credentials)
            credentialCache[accountId] = credentials
            credentials
        }
    }

    // -----------------------------------------------------------------------------------------
    // Test de connexion
    // -----------------------------------------------------------------------------------------

    suspend fun testConnection(input: AccountInput): ConnectionTest = when (input) {
        is AccountInput.Xtream -> testXtream(input)
        is AccountInput.M3u -> {
            val url = input.url.trim()
            if (url.isEmpty()) throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse de la playlist requise.")
            val parsed = XtreamUrls.parseCredentialsUrl(url)
            if (parsed != null) {
                // Une URL « get.php?username=…&password=… » est une URL Xtream : on profite de l'API complète.
                try {
                    val test = testXtream(AccountInput.Xtream(parsed.server, parsed.username, parsed.password))
                    test.copy(message = "URL Xtream détectée — ${test.message}")
                } catch (e: XtreamException) {
                    if (e.kind == XtreamErrorKind.AUTH || e.kind == XtreamErrorKind.ACCOUNT) throw e
                    probeM3u(url)
                }
            } else {
                probeM3u(url)
            }
        }
    }

    private suspend fun probeM3u(url: String): ConnectionTest {
        val normalized = if (url.contains("://")) url else "http://$url"
        LogSanitizer.registerSecret(normalized.toHttpUrlOrNull()?.queryParameter("password"))
        m3uClient.probe(normalized)
        return ConnectionTest(AccountInput.M3u(normalized), null, "Playlist M3U valide")
    }

    private suspend fun testXtream(input: AccountInput.Xtream): ConnectionTest {
        val server = XtreamUrls.normalizeServer(input.server)
            ?: throw XtreamException(XtreamErrorKind.INVALID_URL, "Adresse du serveur invalide.")
        val username = input.username.trim()
        val password = input.password.trim()
        if (username.isEmpty() || password.isEmpty()) {
            throw XtreamException(XtreamErrorKind.AUTH, "Nom d'utilisateur et mot de passe requis.")
        }
        val credentials = Credentials.Xtream(server, username, password)
        registerSecrets(credentials)
        val info = try {
            api.accountInfo(credentials)
        } catch (e: XtreamException) {
            if (e.kind == XtreamErrorKind.PARSE) {
                throw XtreamException(XtreamErrorKind.AUTH, "Identifiants refusés ou serveur incompatible.", e)
            }
            throw e
        }
        if (!info.auth) throw XtreamException(XtreamErrorKind.AUTH, "Identifiants refusés par le serveur.")
        val status = info.status
        if (status != null && !status.equals("Active", ignoreCase = true)) {
            throw XtreamException(XtreamErrorKind.ACCOUNT, "Compte ${statusLabel(status)}.")
        }
        return ConnectionTest(AccountInput.Xtream(server, username, password), info, successMessage(info))
    }

    // -----------------------------------------------------------------------------------------
    // Enregistrement / gestion
    // -----------------------------------------------------------------------------------------

    /** Enregistre le compte (chiffré) et le rend actif. */
    suspend fun save(test: ConnectionTest, name: String?): Long = withContext(Dispatchers.IO) {
        val cleanName = name?.trim()?.takeIf { it.isNotEmpty() }
        val entity = when (val input = test.input) {
            is AccountInput.Xtream -> AccountEntity(
                name = cleanName ?: hostOf(input.server),
                type = AccountType.XTREAM,
                serverUrl = input.server,
                usernameEnc = cipher.encrypt(input.username),
                secretEnc = cipher.encrypt(input.password),
                status = test.info?.status,
                expDate = test.info?.expDate,
                maxConnections = test.info?.maxConnections,
                activeConnections = test.info?.activeConnections,
            )
            is AccountInput.M3u -> AccountEntity(
                name = cleanName ?: hostOf(input.url),
                type = AccountType.M3U,
                serverUrl = originOf(input.url),
                usernameEnc = cipher.encrypt(""),
                secretEnc = cipher.encrypt(input.url),
            )
        }
        db.withTransaction {
            val id = dao.insert(entity)
            dao.setActive(id)
            id
        }
    }

    suspend fun setActive(id: Long) = dao.setActive(id)

    suspend fun rename(id: Long, name: String) {
        val entity = dao.get(id) ?: return
        val clean = name.trim()
        if (clean.isNotEmpty()) dao.update(entity.copy(name = clean))
    }

    /** Supprime le compte et toutes ses données ; active un autre compte s'il en reste. */
    suspend fun delete(id: Long) = withContext(Dispatchers.IO) {
        db.withTransaction {
            val wasActive = dao.get(id)?.isActive == true
            db.streamDao().deleteAccount(id)
            db.categoryDao().deleteAccount(id)
            db.categoryPrefDao().deleteAccount(id)
            db.favoriteDao().deleteAccount(id)
            db.recentDao().deleteAccount(id)
            db.playbackPositionDao().deleteAccount(id)
            db.epgProgramDao().deleteAccount(id)
            dao.delete(id)
            if (wasActive) dao.all().firstOrNull()?.let { dao.setActive(it.id) }
        }
        credentialCache.remove(id)
    }

    /** Met à jour statut / date d'expiration / connexions depuis le serveur. */
    suspend fun refreshStatus(id: Long): AccountStatusInfo? {
        val credentials = credentials(id) as? Credentials.Xtream ?: return null
        val info = api.accountInfo(credentials)
        dao.updateStatus(id, info.status, info.expDate, info.maxConnections, info.activeConnections)
        return info
    }

    suspend fun updateStatus(id: Long, info: AccountStatusInfo) =
        dao.updateStatus(id, info.status, info.expDate, info.maxConnections, info.activeConnections)

    private fun registerSecrets(credentials: Credentials) {
        when (credentials) {
            is Credentials.Xtream -> {
                LogSanitizer.registerSecret(credentials.username)
                LogSanitizer.registerSecret(credentials.password)
            }
            is Credentials.M3u -> {
                LogSanitizer.registerSecret(credentials.username)
                LogSanitizer.registerSecret(credentials.password)
            }
        }
    }

    companion object {
        fun formatDate(epochSeconds: Long): String =
            SimpleDateFormat("dd/MM/yyyy", Locale.FRANCE).format(Date(epochSeconds * 1000))

        fun successMessage(info: AccountStatusInfo): String =
            info.expDate?.let { "Connecté — expire le ${formatDate(it)}" } ?: "Connecté — sans date d'expiration"

        fun statusLabel(status: String): String = when (status.lowercase(Locale.ROOT)) {
            "active" -> "actif"
            "expired" -> "expiré"
            "banned" -> "banni"
            "disabled" -> "désactivé"
            else -> status
        }

        private fun hostOf(url: String): String = url.toHttpUrlOrNull()?.host ?: "Mon compte"

        private fun originOf(url: String): String =
            url.toHttpUrlOrNull()?.let { "${it.scheme}://${it.host}:${it.port}" } ?: ""
    }
}
