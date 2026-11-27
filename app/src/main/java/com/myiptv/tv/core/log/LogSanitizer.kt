package com.myiptv.tv.core.log

/**
 * Supprime les identifiants de tout texte susceptible d'être journalisé.
 *
 * Les URLs Xtream contiennent le nom d'utilisateur et le mot de passe soit dans le chemin
 * (`/live/{u}/{p}/123.ts`), soit dans la requête (`?username=…&password=…`). Ce nettoyage
 * est appliqué par [SafeLog] à chaque message, y compris aux erreurs ExoPlayer.
 */
object LogSanitizer {

    private const val MASK = "***"

    private val PATH_CREDENTIALS = Regex(
        "/(live|movie|series|timeshift)/([^/?#\\s]+)/([^/?#\\s]+)/",
        RegexOption.IGNORE_CASE,
    )

    private val QUERY_CREDENTIALS = Regex(
        "((?:^|[?&;,(\\s])(?:username|password|user|pass|pwd|token|t)=)([^&#\\s\"')]*)",
        RegexOption.IGNORE_CASE,
    )

    @Volatile
    private var secrets: Set<String> = emptySet()

    /** Enregistre un secret (mot de passe, identifiant) à masquer partout où il apparaît. */
    fun registerSecret(secret: String?) {
        if (secret == null || secret.length < 3) return
        synchronized(this) { secrets = secrets + secret }
    }

    fun clearSecrets() {
        synchronized(this) { secrets = emptySet() }
    }

    fun sanitize(text: String?): String {
        if (text == null) return "null"
        if (text.isEmpty()) return text
        var out = PATH_CREDENTIALS.replace(text) { m -> "/${m.groupValues[1]}/$MASK/$MASK/" }
        out = QUERY_CREDENTIALS.replace(out) { m -> m.groupValues[1] + MASK }
        val current = secrets
        if (current.isNotEmpty()) {
            // Les secrets les plus longs d'abord pour éviter les remplacements partiels.
            for (secret in current.sortedByDescending { it.length }) {
                out = out.replace(secret, MASK)
            }
        }
        return out
    }

    /** Décrit une exception (et ses causes) sans jamais exposer d'identifiants. */
    fun describe(throwable: Throwable): String =
        generateSequence(throwable) { it.cause }
            .take(6)
            .joinToString(" <- ") { "${it.javaClass.simpleName}: ${sanitize(it.message)}" }
}
