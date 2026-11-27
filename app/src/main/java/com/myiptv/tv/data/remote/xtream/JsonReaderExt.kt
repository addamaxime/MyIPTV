package com.myiptv.tv.data.remote.xtream

import com.squareup.moshi.JsonReader

/*
 * Les panels Xtream sont très peu rigoureux : un même champ peut être une chaîne, un nombre,
 * un booléen, null… voire un tableau. Ces extensions lisent n'importe quel type sans lever d'exception.
 */

internal fun JsonReader.nextStringLenient(): String? = when (peek()) {
    JsonReader.Token.NULL -> {
        nextNull<Unit>()
        null
    }
    JsonReader.Token.STRING, JsonReader.Token.NUMBER -> nextString()
    JsonReader.Token.BOOLEAN -> nextBoolean().toString()
    else -> {
        skipValue()
        null
    }
}

internal fun JsonReader.nextNonBlankString(): String? = nextStringLenient()?.trim()?.takeIf { it.isNotEmpty() }

internal fun JsonReader.nextIntLenient(): Int? {
    val raw = nextStringLenient()?.trim() ?: return null
    return raw.toIntOrNull() ?: raw.toDoubleOrNull()?.toInt()
}

internal fun JsonReader.nextLongLenient(): Long? {
    val raw = nextStringLenient()?.trim() ?: return null
    return raw.toLongOrNull() ?: raw.toDoubleOrNull()?.toLong()
}

internal fun JsonReader.nextBooleanLenient(): Boolean {
    val raw = nextStringLenient()?.trim()?.lowercase() ?: return false
    return raw == "1" || raw == "true" || raw == "yes"
}

/** Chaîne simple ou premier élément d'un tableau de chaînes (ex. `backdrop_path`). */
internal fun JsonReader.nextStringOrFirstOfArray(): String? {
    if (peek() != JsonReader.Token.BEGIN_ARRAY) return nextNonBlankString()
    var first: String? = null
    beginArray()
    while (hasNext()) {
        val value = nextNonBlankString()
        if (first == null) first = value
    }
    endArray()
    return first
}

/** Liste de chaînes (ou chaîne seule). */
internal fun JsonReader.nextStringList(): List<String> {
    if (peek() != JsonReader.Token.BEGIN_ARRAY) return listOfNotNull(nextNonBlankString())
    val out = ArrayList<String>()
    beginArray()
    while (hasNext()) nextNonBlankString()?.let { out.add(it) }
    endArray()
    return out
}
