package com.myiptv.tv.data.remote.xmltv

import android.util.Xml
import com.myiptv.tv.data.db.AppDatabase
import com.myiptv.tv.data.db.EpgProgramEntity
import com.myiptv.tv.data.remote.await
import com.myiptv.tv.data.remote.xtream.XtreamErrorKind
import com.myiptv.tv.data.remote.xtream.XtreamException
import com.myiptv.tv.data.remote.xtream.XtreamUrls
import com.myiptv.tv.domain.model.Credentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Guide complet XMLTV (`xmltv.php`), lu en streaming avec XmlPullParser.
 * Seuls les programmes des chaînes présentes dans la playlist et compris dans une fenêtre
 * de -2 h à +36 h sont conservés (le fichier complet peut peser plus de 100 Mo).
 */
@Singleton
class XmltvImporter @Inject constructor(
    private val client: OkHttpClient,
    db: AppDatabase,
) {
    private val streamDao = db.streamDao()
    private val programDao = db.epgProgramDao()

    suspend fun import(accountId: Long, credentials: Credentials.Xtream, onProgress: (Int) -> Unit): Int =
        withContext(Dispatchers.IO) {
            val channels = streamDao.epgChannelIds(accountId).toHashSet()
            if (channels.isEmpty()) return@withContext 0
            val now = System.currentTimeMillis()
            val from = now - 2 * HOUR
            val to = now + 36 * HOUR

            val request = Request.Builder().url(XtreamUrls.xmltvUrl(credentials)).build()
            val response = client.newCall(request).await()
            response.use { resp ->
                if (!resp.isSuccessful) throw XtreamException(XtreamErrorKind.HTTP, "Guide XMLTV indisponible (HTTP ${resp.code}).")
                val body = resp.body ?: return@withContext 0

                programDao.deleteAccount(accountId)
                val parser = Xml.newPullParser()
                parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                parser.setInput(body.byteStream(), null)

                val batch = ArrayList<EpgProgramEntity>(BATCH)
                var count = 0
                var channel: String? = null
                var start = 0L
                var stop = 0L
                var title: String? = null
                var desc: String? = null
                var keep = false

                var event = parser.eventType
                while (event != XmlPullParser.END_DOCUMENT) {
                    when (event) {
                        XmlPullParser.START_TAG -> when (parser.name) {
                            "programme" -> {
                                channel = parser.getAttributeValue(null, "channel")
                                start = parseTime(parser.getAttributeValue(null, "start"))
                                stop = parseTime(parser.getAttributeValue(null, "stop"))
                                title = null
                                desc = null
                                keep = channel != null && channel in channels && stop > from && start < to && stop > start
                            }
                            "title" -> if (keep && title == null) title = parser.nextText()?.trim()
                            "desc" -> if (keep && desc == null) desc = parser.nextText()?.trim()
                        }
                        XmlPullParser.END_TAG -> if (parser.name == "programme" && keep) {
                            val ch = channel
                            val t = title
                            if (ch != null && !t.isNullOrEmpty()) {
                                batch.add(EpgProgramEntity(accountId = accountId, channelId = ch, startMs = start, endMs = stop, title = t, description = desc))
                                count++
                            }
                            keep = false
                            if (batch.size >= BATCH) {
                                programDao.insertAll(batch)
                                batch.clear()
                                onProgress(count)
                                currentCoroutineContext().ensureActive()
                            }
                        }
                    }
                    event = parser.next()
                }
                if (batch.isNotEmpty()) programDao.insertAll(batch)
                count
            }
        }

    /** Format XMLTV : `20240101120000 +0100` (fuseau facultatif, UTC par défaut). */
    private fun parseTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val value = raw.trim()
        val withZone = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
        withZone.parse(value, ParsePosition(0))?.let { return it.time }
        val noZone = SimpleDateFormat("yyyyMMddHHmmss", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }
        return noZone.parse(value.take(14), ParsePosition(0))?.time ?: 0L
    }

    private companion object {
        const val BATCH = 500
        const val HOUR = 60L * 60 * 1000
    }
}
