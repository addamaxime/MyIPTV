package com.myiptv.tv.data.remote.xtream

import com.myiptv.tv.domain.model.AccountStatusInfo
import com.myiptv.tv.domain.model.CatchupProgram
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.EpgEntry
import com.myiptv.tv.domain.model.Episode
import com.myiptv.tv.domain.model.Season
import com.myiptv.tv.domain.model.SeriesInfo
import com.myiptv.tv.domain.model.VodInfo
import com.squareup.moshi.JsonReader
import okio.ByteString.Companion.decodeBase64

/**
 * Parsing **en streaming** des réponses Xtream avec [JsonReader] : les listes de plusieurs dizaines
 * de Mo ne sont jamais chargées entièrement en mémoire, chaque élément est transmis au fur et à mesure.
 */
object XtreamParser {

    // -----------------------------------------------------------------------------------------
    // Compte
    // -----------------------------------------------------------------------------------------

    fun parseAccountInfo(reader: JsonReader): AccountStatusInfo {
        var auth: Boolean? = null
        var status: String? = null
        var expDate: Long? = null
        var maxConnections: Int? = null
        var activeConnections: Int? = null
        var isTrial = false
        var formats: List<String> = emptyList()
        var sawUserInfo = false

        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return AccountStatusInfo(false, null, null, null, null, false, emptyList())
        }
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "user_info" -> {
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    sawUserInfo = true
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "auth" -> auth = reader.nextBooleanLenient()
                            "status" -> status = reader.nextNonBlankString()
                            "exp_date" -> expDate = reader.nextLongLenient()?.takeIf { it > 0 }
                            "max_connections" -> maxConnections = reader.nextIntLenient()
                            "active_cons" -> activeConnections = reader.nextIntLenient()
                            "is_trial" -> isTrial = reader.nextBooleanLenient()
                            "allowed_output_formats" -> formats = reader.nextStringList()
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        // Certains panels n'envoient pas « auth » : la présence de user_info avec un statut suffit.
        val authenticated = auth ?: (sawUserInfo && status != null)
        return AccountStatusInfo(authenticated, status, expDate, maxConnections, activeConnections, isTrial, formats)
    }

    // -----------------------------------------------------------------------------------------
    // Catégories
    // -----------------------------------------------------------------------------------------

    fun parseCategories(reader: JsonReader): List<RemoteCategory> {
        val out = ArrayList<RemoteCategory>()
        if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
            reader.skipValue()
            return out
        }
        reader.beginArray()
        while (reader.hasNext()) {
            if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                reader.skipValue()
                continue
            }
            var id: String? = null
            var name: String? = null
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "category_id" -> id = reader.nextNonBlankString()
                    "category_name" -> name = reader.nextNonBlankString()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
            if (id != null) out.add(RemoteCategory(id, name ?: "Catégorie $id"))
        }
        reader.endArray()
        return out
    }

    // -----------------------------------------------------------------------------------------
    // Listes de chaînes / films / séries
    // -----------------------------------------------------------------------------------------

    /** Lit la liste élément par élément ; retourne le nombre d'éléments transmis à [onItem]. */
    suspend fun parseStreams(
        reader: JsonReader,
        type: ContentType,
        onItem: suspend (RemoteStream) -> Unit,
    ): Int {
        var count = 0
        when (reader.peek()) {
            JsonReader.Token.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) {
                    val item = readStream(reader, type)
                    if (item != null) {
                        onItem(item)
                        count++
                    }
                }
                reader.endArray()
            }
            JsonReader.Token.BEGIN_OBJECT -> {
                // Quelques panels renvoient un objet { "id": {...}, ... } au lieu d'un tableau.
                reader.beginObject()
                while (reader.hasNext()) {
                    reader.nextName()
                    val item = readStream(reader, type)
                    if (item != null) {
                        onItem(item)
                        count++
                    }
                }
                reader.endObject()
            }
            else -> reader.skipValue()
        }
        return count
    }

    private fun readStream(reader: JsonReader, type: ContentType): RemoteStream? {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return null
        }
        var remoteId: String? = null
        var name: String? = null
        var icon: String? = null
        var categoryId: String? = null
        var epgChannelId: String? = null
        var tvArchive = false
        var num: Int? = null
        var containerExt: String? = null
        var rating: String? = null
        var added: Long? = null

        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "stream_id" -> if (type != ContentType.SERIES) remoteId = reader.nextNonBlankString() else reader.skipValue()
                "series_id" -> if (type == ContentType.SERIES) remoteId = reader.nextNonBlankString() else reader.skipValue()
                "name" -> name = reader.nextNonBlankString()
                "title" -> if (name == null) name = reader.nextNonBlankString() else reader.skipValue()
                "stream_icon", "cover" -> {
                    val value = reader.nextNonBlankString()
                    if (icon == null) icon = value
                }
                "category_id" -> categoryId = reader.nextNonBlankString()
                "epg_channel_id" -> epgChannelId = reader.nextNonBlankString()
                "tv_archive" -> tvArchive = reader.nextBooleanLenient()
                "num" -> num = reader.nextIntLenient()
                "container_extension" -> containerExt = reader.nextNonBlankString()
                "rating" -> rating = reader.nextNonBlankString()
                "added", "last_modified" -> {
                    val value = reader.nextLongLenient()
                    if (added == null) added = value
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val id = remoteId ?: return null
        return RemoteStream(
            remoteId = id,
            name = name ?: "Sans nom",
            icon = icon,
            categoryId = categoryId,
            epgChannelId = epgChannelId,
            tvArchive = tvArchive,
            num = num,
            containerExt = containerExt,
            rating = rating?.takeIf { it != "0" && it != "0.0" },
            added = added,
        )
    }

    // -----------------------------------------------------------------------------------------
    // Guide court (titres et descriptions en base64)
    // -----------------------------------------------------------------------------------------

    fun parseShortEpg(reader: JsonReader): List<EpgEntry> {
        val out = ArrayList<EpgEntry>()
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return out
        }
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() != "epg_listings" || reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
                reader.skipValue()
                continue
            }
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                var title: String? = null
                var description: String? = null
                var start: Long? = null
                var end: Long? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "title" -> title = reader.nextNonBlankString()
                        "description" -> description = reader.nextNonBlankString()
                        "start_timestamp" -> start = reader.nextLongLenient()
                        "stop_timestamp", "end_timestamp" -> end = reader.nextLongLenient()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                if (title != null && start != null && end != null) {
                    out.add(
                        EpgEntry(
                            title = decodeBase64Text(title),
                            description = description?.let { decodeBase64Text(it) }?.takeIf { it.isNotBlank() },
                            startMs = start * 1000,
                            endMs = end * 1000,
                        ),
                    )
                }
            }
            reader.endArray()
        }
        reader.endObject()
        return out.sortedBy { it.startMs }
    }

    /**
     * Guide complet d'une chaîne (`get_simple_data_table`), passé compris : sert au catch-up.
     * Le champ `start` (heure du serveur, « 2024-05-01 20:00:00 ») est conservé pour l'URL timeshift.
     */
    fun parseArchiveEpg(reader: JsonReader): List<CatchupProgram> {
        val out = ArrayList<CatchupProgram>()
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return out
        }
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() != "epg_listings" || reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
                reader.skipValue()
                continue
            }
            reader.beginArray()
            while (reader.hasNext()) {
                if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                    reader.skipValue()
                    continue
                }
                var title: String? = null
                var description: String? = null
                var startText: String? = null
                var start: Long? = null
                var end: Long? = null
                var hasArchive: Boolean? = null
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "title" -> title = reader.nextNonBlankString()
                        "description" -> description = reader.nextNonBlankString()
                        "start" -> startText = reader.nextNonBlankString()
                        "start_timestamp" -> start = reader.nextLongLenient()
                        "stop_timestamp", "end_timestamp" -> end = reader.nextLongLenient()
                        "has_archive" -> hasArchive = reader.nextBooleanLenient()
                        else -> reader.skipValue()
                    }
                }
                reader.endObject()
                val serverStart = startText?.let { toTimeshiftStart(it) }
                if (title != null && start != null && end != null && serverStart != null) {
                    out.add(
                        CatchupProgram(
                            title = decodeBase64Text(title),
                            description = description?.let { decodeBase64Text(it) }?.takeIf { it.isNotBlank() },
                            startMs = start * 1000,
                            endMs = end * 1000,
                            serverStart = serverStart,
                            hasArchive = hasArchive,
                        ),
                    )
                }
            }
            reader.endArray()
        }
        reader.endObject()
        return out.sortedBy { it.startMs }
    }

    /** « 2024-05-01 20:00:00 » → « 2024-05-01:20-00 » (format du chemin timeshift Xtream). */
    fun toTimeshiftStart(serverTime: String): String? {
        val match = Regex("""^(\d{4}-\d{2}-\d{2})[ T](\d{2}):(\d{2})""").find(serverTime.trim()) ?: return null
        val (date, hour, minute) = match.destructured
        return "$date:$hour-$minute"
    }

    /** Décode le base64 Xtream ; renvoie le texte d'origine s'il n'est pas en base64. */
    fun decodeBase64Text(value: String): String {
        val decoded = value.decodeBase64()?.utf8() ?: return value
        // Garde-fou : un texte décodé contenant des caractères de contrôle n'était pas du base64.
        return if (decoded.any { it.code < 0x09 || it == '�' }) value else decoded.trim()
    }

    // -----------------------------------------------------------------------------------------
    // Fiches détaillées
    // -----------------------------------------------------------------------------------------

    fun parseVodInfo(reader: JsonReader): VodInfo {
        var name: String? = null
        var plot: String? = null
        var cast: String? = null
        var director: String? = null
        var genre: String? = null
        var releaseDate: String? = null
        var duration: String? = null
        var rating: String? = null
        var poster: String? = null
        var backdrop: String? = null
        var containerExt: String? = null

        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return VodInfo(null, null, null, null, null, null, null, null, null, null, null)
        }
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "info" -> {
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "name", "o_name" -> {
                                val v = reader.nextNonBlankString()
                                if (name == null) name = v
                            }
                            "plot", "description" -> {
                                val v = reader.nextNonBlankString()
                                if (plot == null) plot = v
                            }
                            "cast", "actors" -> {
                                val v = reader.nextNonBlankString()
                                if (cast == null) cast = v
                            }
                            "director" -> director = reader.nextNonBlankString()
                            "genre" -> genre = reader.nextNonBlankString()
                            "releasedate", "release_date" -> {
                                val v = reader.nextNonBlankString()
                                if (releaseDate == null) releaseDate = v
                            }
                            "duration" -> duration = reader.nextNonBlankString()
                            "rating" -> rating = reader.nextNonBlankString()
                            "movie_image", "cover_big" -> {
                                val v = reader.nextNonBlankString()
                                if (poster == null) poster = v
                            }
                            "backdrop_path" -> backdrop = reader.nextStringOrFirstOfArray()
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                "movie_data" -> {
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "container_extension" -> containerExt = reader.nextNonBlankString()
                            "name" -> {
                                val v = reader.nextNonBlankString()
                                if (name == null) name = v
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        return VodInfo(name, plot, cast, director, genre, releaseDate, duration, rating, poster, backdrop, containerExt)
    }

    fun parseSeriesInfo(reader: JsonReader): SeriesInfo {
        var name: String? = null
        var plot: String? = null
        var cover: String? = null
        var backdrop: String? = null
        var genre: String? = null
        var cast: String? = null
        var rating: String? = null
        var releaseDate: String? = null
        val seasons = ArrayList<Season>()
        val episodes = LinkedHashMap<Int, MutableList<Episode>>()

        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return SeriesInfo(null, null, null, null, null, null, null, null, emptyList(), emptyMap())
        }
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "info" -> {
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "name" -> name = reader.nextNonBlankString()
                            "plot" -> plot = reader.nextNonBlankString()
                            "cover" -> cover = reader.nextNonBlankString()
                            "backdrop_path" -> backdrop = reader.nextStringOrFirstOfArray()
                            "genre" -> genre = reader.nextNonBlankString()
                            "cast" -> cast = reader.nextNonBlankString()
                            "rating" -> rating = reader.nextNonBlankString()
                            "releaseDate", "release_date" -> {
                                val v = reader.nextNonBlankString()
                                if (releaseDate == null) releaseDate = v
                            }
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                "seasons" -> {
                    if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginArray()
                    while (reader.hasNext()) {
                        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                            reader.skipValue()
                            continue
                        }
                        var number: Int? = null
                        var seasonName: String? = null
                        reader.beginObject()
                        while (reader.hasNext()) {
                            when (reader.nextName()) {
                                "season_number" -> number = reader.nextIntLenient()
                                "name" -> seasonName = reader.nextNonBlankString()
                                else -> reader.skipValue()
                            }
                        }
                        reader.endObject()
                        if (number != null) seasons.add(Season(number, seasonName ?: "Saison $number"))
                    }
                    reader.endArray()
                }
                "episodes" -> readEpisodes(reader, episodes)
                else -> reader.skipValue()
            }
        }
        reader.endObject()

        val sortedEpisodes = episodes.toSortedMap().mapValues { (_, list) -> list.sortedBy { it.number } }
        // On ne garde que les saisons qui ont des épisodes ; on complète celles absentes de « seasons ».
        val knownSeasons = seasons.associateBy { it.number }
        val finalSeasons = sortedEpisodes.keys.map { n -> knownSeasons[n] ?: Season(n, "Saison $n") }
        return SeriesInfo(name, plot, cover, backdrop, genre, cast, rating, releaseDate, finalSeasons, sortedEpisodes)
    }

    /** `episodes` est soit un objet { "1": [...], "2": [...] }, soit un tableau de tableaux. */
    private fun readEpisodes(reader: JsonReader, out: MutableMap<Int, MutableList<Episode>>) {
        when (reader.peek()) {
            JsonReader.Token.BEGIN_OBJECT -> {
                reader.beginObject()
                while (reader.hasNext()) {
                    val seasonKey = reader.nextName().toIntOrNull()
                    readEpisodeArray(reader, seasonKey, out)
                }
                reader.endObject()
            }
            JsonReader.Token.BEGIN_ARRAY -> {
                reader.beginArray()
                while (reader.hasNext()) readEpisodeArray(reader, null, out)
                reader.endArray()
            }
            else -> reader.skipValue()
        }
    }

    private fun readEpisodeArray(reader: JsonReader, seasonKey: Int?, out: MutableMap<Int, MutableList<Episode>>) {
        if (reader.peek() != JsonReader.Token.BEGIN_ARRAY) {
            reader.skipValue()
            return
        }
        reader.beginArray()
        while (reader.hasNext()) {
            val episode = readEpisode(reader, seasonKey) ?: continue
            out.getOrPut(episode.season) { ArrayList() }.add(episode)
        }
        reader.endArray()
    }

    private fun readEpisode(reader: JsonReader, seasonKey: Int?): Episode? {
        if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
            reader.skipValue()
            return null
        }
        var id: String? = null
        var number: Int? = null
        var season: Int? = null
        var title: String? = null
        var ext: String? = null
        var plot: String? = null
        var image: String? = null
        var duration: Int? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id" -> id = reader.nextNonBlankString()
                "episode_num" -> number = reader.nextIntLenient()
                "season" -> season = reader.nextIntLenient()
                "title" -> title = reader.nextNonBlankString()
                "container_extension" -> ext = reader.nextNonBlankString()
                "info" -> {
                    if (reader.peek() != JsonReader.Token.BEGIN_OBJECT) {
                        reader.skipValue()
                        continue
                    }
                    reader.beginObject()
                    while (reader.hasNext()) {
                        when (reader.nextName()) {
                            "plot" -> plot = reader.nextNonBlankString()
                            "movie_image" -> image = reader.nextNonBlankString()
                            "duration_secs" -> duration = reader.nextIntLenient()
                            else -> reader.skipValue()
                        }
                    }
                    reader.endObject()
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val episodeId = id ?: return null
        val seasonNumber = season ?: seasonKey ?: 1
        val episodeNumber = number ?: 0
        return Episode(
            id = episodeId,
            season = seasonNumber,
            number = episodeNumber,
            title = title ?: "Épisode $episodeNumber",
            containerExt = ext,
            plot = plot,
            image = image,
            durationSecs = duration,
        )
    }
}
