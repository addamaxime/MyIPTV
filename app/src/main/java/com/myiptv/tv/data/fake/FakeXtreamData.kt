package com.myiptv.tv.data.fake

import okio.ByteString.Companion.encodeUtf8

/**
 * Données Xtream **entièrement fictives** (aucun vrai fournisseur), générées de façon déterministe.
 * Utilisées par le faux serveur de démo (build debug) et par les tests MockWebServer.
 *
 * [idOffset] décale les `category_id` / `stream_id` pour simuler un fournisseur qui régénère sa playlist.
 */
class FakeXtreamData(
    private val liveCount: Int = 5_000,
    private val vodCount: Int = 600,
    private val seriesCount: Int = 120,
    private val idOffset: Int = 0,
) {
    val liveCategoryNames = listOf(
        "France", "France | Sport", "France | Cinéma", "Belgique", "Suisse", "Canada", "Info",
        "Enfants", "Documentaires", "Musique", "Télé Réalité", "Régions", "|AR| Arabic", "XXX Adultes",
        "UK", "USA", "Espagne", "Italie", "Allemagne", "Portugal", "Afrique", "Événements",
    )
    private val vodCategoryNames = listOf("Films Action", "Films Comédie", "Films Drame", "Animation", "Science-Fiction", "VOD |AR|")
    private val seriesCategoryNames = listOf("Séries Policières", "Séries Comédie", "Séries Animées", "Mini-séries")

    private val channelBases = listOf(
        "Télé Matin", "Info Continue", "Ciné Classique", "Sport Énergie", "Musique Hits", "Découverte",
        "Nature & Animaux", "Histoire", "Chérie Ciné", "Gulli Junior", "Météo Régions", "Équipe Sport",
        "Arte Culture", "Comédie Plus", "Polar Séries", "Cuisine & Saveurs", "Auto Moto", "Voyage",
    )
    private val qualities = listOf("HD", "FHD", "SD", "4K")

    fun liveCategoryId(index: Int) = (100 + index + idOffset).toString()
    private fun vodCategoryId(index: Int) = (500 + index + idOffset).toString()
    private fun seriesCategoryId(index: Int) = (800 + index + idOffset).toString()
    fun liveStreamId(index: Int) = (10_000 + index + idOffset).toString()

    fun accountInfoJson(username: String, expDateSeconds: Long): String =
        """{"user_info":{"username":${q(username)},"password":"***","message":"Compte de démonstration","auth":1,""" +
            """"status":"Active","exp_date":"$expDateSeconds","is_trial":"0","active_cons":"0","created_at":"1700000000",""" +
            """"max_connections":"2","allowed_output_formats":["m3u8","ts"]},""" +
            """"server_info":{"url":"127.0.0.1","port":"18080","server_protocol":"http","timezone":"Europe/Paris"}}"""

    fun liveCategoriesJson(): String = categoriesJson(liveCategoryNames) { liveCategoryId(it) }
    fun vodCategoriesJson(): String = categoriesJson(vodCategoryNames) { vodCategoryId(it) }
    fun seriesCategoriesJson(): String = categoriesJson(seriesCategoryNames) { seriesCategoryId(it) }

    private fun categoriesJson(names: List<String>, id: (Int) -> String): String =
        names.mapIndexed { i, name -> """{"category_id":"${id(i)}","category_name":${q(name)},"parent_id":0}""" }
            .joinToString(",", "[", "]")

    /** Nom de la chaîne n° [index] (déterministe). */
    fun liveName(index: Int): String {
        val base = channelBases[index % channelBases.size]
        val quality = qualities[(index / channelBases.size) % qualities.size]
        return "$base ${index / channelBases.size + 1} $quality"
    }

    fun liveStreamsJson(): String {
        val sb = StringBuilder(liveCount * 260)
        sb.append('[')
        for (i in 0 until liveCount) {
            if (i > 0) sb.append(',')
            val category = liveCategoryId(i % liveCategoryNames.size)
            // Types volontairement mélangés (nombre / chaîne / null) comme sur les vrais panels.
            val num = if (i % 7 == 0) "\"${i + 1}\"" else (i + 1).toString()
            val epg = if (i % 5 == 0) "null" else q("chan${i}.fr")
            sb.append("""{"num":$num,"name":${q(liveName(i))},"stream_type":"live","stream_id":${liveStreamId(i)},""")
            sb.append(""""stream_icon":"","epg_channel_id":$epg,"added":"1700000000","category_id":"$category",""")
            sb.append(""""custom_sid":"","tv_archive":${if (i % 3 == 0) 1 else 0},"direct_source":"","tv_archive_duration":0}""")
        }
        sb.append(']')
        return sb.toString()
    }

    fun vodStreamsJson(): String = (0 until vodCount).joinToString(",", "[", "]") { i ->
        val category = vodCategoryId(i % vodCategoryNames.size)
        """{"num":${i + 1},"name":${q("Film démo ${i + 1}")},"stream_type":"movie","stream_id":${50_000 + i + idOffset},""" +
            """"stream_icon":"","rating":"${(i % 10)}.5","added":"1700000000","category_id":"$category",""" +
            """"container_extension":"${if (i % 2 == 0) "mp4" else "mkv"}","direct_source":""}"""
    }

    fun seriesJson(): String = (0 until seriesCount).joinToString(",", "[", "]") { i ->
        val category = seriesCategoryId(i % seriesCategoryNames.size)
        """{"num":${i + 1},"name":${q("Série démo ${i + 1}")},"series_id":${70_000 + i + idOffset},"cover":"",""" +
            """"plot":"Une série fictive.","rating":"7","category_id":"$category","last_modified":"1700000000"}"""
    }

    fun vodInfoJson(vodId: String): String =
        """{"info":{"name":${q("Film démo $vodId")},"plot":"Un film fictif de démonstration.","cast":"Acteur A, Actrice B",""" +
            """"director":"Réalisateur C","genre":"Démo","releasedate":"2024-01-01","duration":"01:42:00","rating":"7.5",""" +
            """"movie_image":"","backdrop_path":[]},"movie_data":{"stream_id":$vodId,"name":"Film","container_extension":"mp4"}}"""

    fun seriesInfoJson(seriesId: String): String {
        val seasons = (1..3).joinToString(",", "[", "]") { s -> """{"season_number":$s,"name":"Saison $s","cover":""}""" }
        val episodes = (1..3).joinToString(",", "{", "}") { s ->
            val list = (1..8).joinToString(",", "[", "]") { e ->
                """{"id":"${seriesId}${s}0$e","episode_num":$e,"title":${q("Épisode $e")},"container_extension":"mkv",""" +
                    """"info":{"duration_secs":2580,"plot":"Résumé fictif."},"season":$s}"""
            }
            "\"$s\":$list"
        }
        return """{"seasons":$seasons,"info":{"name":${q("Série démo $seriesId")},"plot":"Série fictive.","cover":"",""" +
            """"genre":"Démo","rating":"8"},"episodes":$episodes}"""
    }

    fun shortEpgJson(streamId: String, nowSeconds: Long): String {
        val start = nowSeconds - nowSeconds % 3600
        val items = (0 until 4).joinToString(",", "[", "]") { i ->
            val s = start + i * 3600
            """{"id":"$i","epg_id":"$streamId","title":"${b64("Programme ${i + 1}")}","lang":"fr",""" +
                """"start":"","end":"","description":"${b64("Description du programme ${i + 1}")}",""" +
                """"channel_id":"chan$streamId","start_timestamp":"$s","stop_timestamp":"${s + 3600}"}"""
        }
        return """{"epg_listings":$items}"""
    }

    private fun b64(text: String) = text.encodeUtf8().base64()

    companion object {
        /** Échappement JSON minimal. */
        fun q(text: String): String {
            val sb = StringBuilder(text.length + 2)
            sb.append('"')
            for (c in text) {
                when (c) {
                    '"' -> sb.append("\\\"")
                    '\\' -> sb.append("\\\\")
                    '\n' -> sb.append("\\n")
                    '\r' -> sb.append("\\r")
                    '\t' -> sb.append("\\t")
                    else -> if (c.code < 0x20) sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
                }
            }
            sb.append('"')
            return sb.toString()
        }
    }
}
