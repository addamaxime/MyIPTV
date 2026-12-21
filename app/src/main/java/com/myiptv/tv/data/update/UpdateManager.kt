package com.myiptv.tv.data.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.myiptv.tv.BuildConfig
import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.remote.await
import com.squareup.moshi.JsonReader
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/** Version publiée sur GitHub (dernière « release » avec un APK en pièce jointe). */
data class AppRelease(val version: String, val notes: String?, val apkUrl: String)

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val release: AppRelease) : UpdateState
    data class Downloading(val release: AppRelease, val fraction: Float) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/**
 * Mise à jour sans passer par un store : lit la dernière release GitHub de [BuildConfig.UPDATE_REPO],
 * télécharge l'APK dans le cache puis ouvre l'installateur Android.
 * L'APK doit être signé avec la même clé que la version installée.
 */
@Singleton
class UpdateManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val client: OkHttpClient,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    /** [silent] : vérification automatique au démarrage, sans message d'erreur si GitHub est injoignable. */
    suspend fun check(silent: Boolean) {
        val current = _state.value
        if (current is UpdateState.Checking || current is UpdateState.Downloading) return
        _state.value = UpdateState.Checking
        _state.value = try {
            val release = fetchLatest()
            if (release != null && isNewer(release.version, BuildConfig.VERSION_NAME)) {
                UpdateState.Available(release)
            } else {
                UpdateState.UpToDate
            }
        } catch (e: CancellationException) {
            // Écran quitté pendant la vérification : sans cela, l'état resterait « Vérification… ».
            _state.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            SafeLog.w(TAG, "Vérification des mises à jour impossible", e)
            if (silent) UpdateState.Idle else UpdateState.Failed("Vérification impossible : ${e.message ?: "erreur réseau"}")
        }
    }

    /** « Plus tard » ou fermeture du message : la proposition revient au prochain démarrage. */
    fun dismiss() {
        if (_state.value !is UpdateState.Downloading) _state.value = UpdateState.Idle
    }

    /** Téléchargement annulé par l'utilisateur. */
    fun onDownloadCancelled() {
        _state.value = UpdateState.Idle
    }

    /** Télécharge l'APK puis ouvre l'installateur. */
    suspend fun downloadAndInstall(release: AppRelease) {
        if (!canInstallPackages()) {
            openInstallPermissionSettings()
            _state.value = UpdateState.Failed(
                "Autorisez MyIPTV à installer des applications, puis relancez la mise à jour. " +
                    "Sur Fire TV : Paramètres › Ma Fire TV › Options pour les développeurs › " +
                    "Installer des applications inconnues › MyIPTV.",
            )
            return
        }
        _state.value = UpdateState.Downloading(release, 0f)
        try {
            val apk = download(release)
            _state.value = UpdateState.Available(release)
            launchInstaller(apk)
        } catch (e: CancellationException) {
            _state.value = UpdateState.Idle
            throw e
        } catch (e: Exception) {
            SafeLog.w(TAG, "Téléchargement de la mise à jour impossible", e)
            _state.value = UpdateState.Failed("Téléchargement impossible : ${e.message ?: "erreur réseau"}")
        }
    }

    private suspend fun fetchLatest(): AppRelease? = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("https://api.github.com/repos/${BuildConfig.UPDATE_REPO}/releases/latest")
            .header("Accept", "application/vnd.github+json")
            .build()
        client.newCall(request).await().use { response ->
            // 404 : aucune release publiée (ou dépôt privé, inaccessible sans jeton).
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) throw IOException("GitHub a répondu HTTP ${response.code}")
            val body = response.body ?: throw IOException("Réponse vide")
            parseRelease(JsonReader.of(body.source()))
        }
    }

    private suspend fun download(release: AppRelease): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, UPDATE_DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val target = File(dir, "MyIPTV-${release.version}.apk")
        val request = Request.Builder().url(release.apkUrl).build()
        client.newCall(request).await().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val body = response.body ?: throw IOException("Réponse vide")
            val total = body.contentLength()
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read = 0L
                    var lastReported = 0f
                    while (true) {
                        ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        read += n
                        if (total > 0) {
                            val fraction = read.toFloat() / total
                            if (fraction - lastReported >= 0.02f) {
                                lastReported = fraction
                                _state.value = UpdateState.Downloading(release, fraction)
                            }
                        }
                    }
                }
            }
        }
        target
    }

    private fun launchInstaller(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun canInstallPackages(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    private fun openInstallPermissionSettings() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            SafeLog.w(TAG, "Réglage « sources inconnues » introuvable", e)
        }
    }

    companion object {
        private const val TAG = "Update"
        private const val UPDATE_DIR = "updates"
        private val VERSION_TAG = Regex("""\d+(\.\d+)*([-+].*)?""")

        /** Lit `tag_name`, `body` et le premier asset `.apk` d'une release GitHub. */
        fun parseRelease(reader: JsonReader): AppRelease? {
            var tag: String? = null
            var notes: String? = null
            var apkUrl: String? = null
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "tag_name" -> tag = reader.nextStringOrNull()
                    "body" -> notes = reader.nextStringOrNull()
                    "assets" -> {
                        reader.beginArray()
                        while (reader.hasNext()) {
                            var name: String? = null
                            var url: String? = null
                            reader.beginObject()
                            while (reader.hasNext()) {
                                when (reader.nextName()) {
                                    "name" -> name = reader.nextStringOrNull()
                                    "browser_download_url" -> url = reader.nextStringOrNull()
                                    else -> reader.skipValue()
                                }
                            }
                            reader.endObject()
                            if (apkUrl == null && url != null && name?.endsWith(".apk", ignoreCase = true) == true) apkUrl = url
                        }
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            // Seul un tag « v1.2.3 » est une version : « build-6 » (anciens builds automatiques) serait
            // sinon comparé comme 0.6 et proposé comme mise à jour.
            val version = tag?.trim()?.removePrefix("v")?.removePrefix("V")?.takeIf { VERSION_TAG.matches(it) } ?: return null
            return AppRelease(version, notes?.trim()?.takeIf { it.isNotEmpty() }, apkUrl ?: return null)
        }

        /** Compare deux versions « 1.2.3 » numériquement, segment par segment. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.removePrefix("v").split('.', '-', '+').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }

        private fun JsonReader.nextStringOrNull(): String? =
            if (peek() == JsonReader.Token.NULL) nextNull<String>() else nextString()
    }
}
