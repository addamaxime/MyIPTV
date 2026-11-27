package com.myiptv.tv.core.text

import java.text.Normalizer
import java.util.Locale

/**
 * Normalisation des noms : minuscules, sans accents, espaces réduits.
 * Sert de clé stable pour les préférences (groupes, favoris) et d'index pour la recherche FTS.
 */
object NameNormalizer {

    private val COMBINING_MARKS = Regex("\\p{Mn}+")
    private val WHITESPACE = Regex("[\\s\\u00A0\\u2007\\u202F\\u200B]+")
    private val NON_ALNUM = Regex("[^\\p{L}\\p{Nd}]+")

    /** Lettres sans décomposition Unicode (NFD ne les traite pas). */
    private val SPECIAL = mapOf(
        'œ' to "oe", 'æ' to "ae", 'ß' to "ss", 'ø' to "o", 'ł' to "l",
        'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
    )

    fun normalize(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        val lower = input.lowercase(Locale.ROOT)
        val sb = StringBuilder(lower.length + 4)
        for (ch in lower) {
            val replacement = SPECIAL[ch]
            if (replacement != null) sb.append(replacement) else sb.append(ch)
        }
        val decomposed = Normalizer.normalize(sb, Normalizer.Form.NFD)
        val stripped = COMBINING_MARKS.replace(decomposed, "")
        return WHITESPACE.replace(stripped, " ").trim()
    }

    /** Mots significatifs (lettres/chiffres) d'un texte normalisé. */
    fun tokens(input: String?): List<String> =
        NON_ALNUM.split(normalize(input)).filter { it.isNotEmpty() }
}

/**
 * Construit une requête FTS4 « MATCH » sûre : chaque mot devient une recherche par préfixe,
 * les mots sont combinés en ET implicite. Les caractères spéciaux FTS sont éliminés.
 */
object FtsQuery {
    private const val MAX_TOKENS = 8

    fun build(raw: String?): String? {
        val tokens = NameNormalizer.tokens(raw).take(MAX_TOKENS)
        if (tokens.isEmpty()) return null
        return tokens.joinToString(" ") { "$it*" }
    }
}
