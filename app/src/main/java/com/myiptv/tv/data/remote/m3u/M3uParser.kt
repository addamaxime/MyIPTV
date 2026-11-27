package com.myiptv.tv.data.remote.m3u

import okio.BufferedSource

data class M3uEntry(
    val name: String,
    val tvgId: String?,
    val tvgName: String?,
    val logo: String?,
    val group: String?,
    val channelNumber: Int?,
    val url: String,
)

/**
 * Parser M3U/M3U8 « étendu » lu **ligne par ligne** (jamais tout le fichier en mémoire).
 * Gère `#EXTINF` (attributs tvg-id, tvg-name, tvg-logo, group-title, tvg-chno), `#EXTGRP`,
 * BOM UTF-8, fins de ligne CRLF et titres contenant des virgules.
 */
object M3uParser {

    private val ATTRIBUTE = Regex("([A-Za-z0-9_-]+)\\s*=\\s*\"([^\"]*)\"")

    suspend fun parse(source: BufferedSource, onEntry: suspend (M3uEntry) -> Unit): Int {
        var pendingInfo: String? = null
        var pendingGroup: String? = null
        var count = 0
        var first = true
        while (true) {
            var line = source.readUtf8Line() ?: break
            if (first) {
                line = line.removePrefix("\uFEFF")
                first = false
            }
            line = line.trim()
            if (line.isEmpty()) continue
            when {
                line.startsWith("#EXTINF", ignoreCase = true) -> {
                    pendingInfo = line
                    pendingGroup = null
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> pendingGroup = line.substring(8).trim()
                line.startsWith("#") -> Unit
                else -> {
                    val info = pendingInfo
                    if (info != null) {
                        onEntry(parseEntry(info, pendingGroup, line))
                        count++
                    }
                    pendingInfo = null
                    pendingGroup = null
                }
            }
        }
        return count
    }

    internal fun parseEntry(info: String, extGroup: String?, url: String): M3uEntry {
        val attributes = HashMap<String, String>()
        val separator = titleSeparatorIndex(info)
        val header = if (separator >= 0) info.substring(0, separator) else info
        for (match in ATTRIBUTE.findAll(header)) {
            attributes[match.groupValues[1].lowercase()] = match.groupValues[2].trim()
        }
        val title = if (separator >= 0) info.substring(separator + 1).trim() else ""
        val tvgName = attributes["tvg-name"]?.takeIf { it.isNotEmpty() }
        val name = title.ifEmpty { tvgName ?: url.substringAfterLast('/') }
        return M3uEntry(
            name = name,
            tvgId = attributes["tvg-id"]?.takeIf { it.isNotEmpty() },
            tvgName = tvgName,
            logo = attributes["tvg-logo"]?.takeIf { it.isNotEmpty() },
            group = attributes["group-title"]?.takeIf { it.isNotEmpty() } ?: extGroup?.takeIf { it.isNotEmpty() },
            channelNumber = attributes["tvg-chno"]?.toIntOrNull(),
            url = url,
        )
    }

    /** Position de la première virgule hors guillemets (séparateur attributs / titre). */
    private fun titleSeparatorIndex(info: String): Int {
        var inQuotes = false
        for (i in info.indices) {
            when (info[i]) {
                '"' -> inQuotes = !inQuotes
                ',' -> if (!inQuotes) return i
            }
        }
        return -1
    }
}
