package com.myiptv.tv.player

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi

/** Langues proposées dans les réglages (codes ISO 639-1). */
object PlaybackLanguages {
    /** Audio : piste par défaut de la vidéo. */
    const val VIDEO_DEFAULT = ""

    /** Sous-titres : affichés dans la langue préférée quand l'audio n'est pas dans cette langue. */
    const val SUBTITLES_AUTO = "auto"
    const val SUBTITLES_OFF = "off"

    private val NAMES = linkedMapOf(
        "fr" to "Français",
        "en" to "Anglais",
        "ar" to "Arabe",
        "es" to "Espagnol",
        "it" to "Italien",
        "de" to "Allemand",
        "pt" to "Portugais",
        "tr" to "Turc",
    )

    val AUDIO_CHOICES: List<String> = NAMES.keys.toList() + VIDEO_DEFAULT
    val SUBTITLE_CHOICES: List<String> = listOf(SUBTITLES_AUTO, SUBTITLES_OFF) + NAMES.keys

    fun audioLabel(code: String): String = NAMES[code] ?: "Par défaut de la vidéo"

    fun subtitleLabel(code: String): String = when (code) {
        SUBTITLES_AUTO -> "Auto (si l'audio est dans une autre langue)"
        SUBTITLES_OFF -> "Désactivés"
        else -> NAMES[code] ?: code
    }
}

/** Choix fait dans le lecteur pour un film ou une série ; null = suivre les réglages. */
data class TrackChoice(val audio: String? = null, val subtitles: String? = null)

/** Choisit les pistes audio et sous-titres d'après les réglages et le [choice] fait pour ce contenu. */
@OptIn(UnstableApi::class)
class TrackPreferences(
    private val preferredLanguage: String,
    private val preferredSubtitles: String,
    choice: TrackChoice = TrackChoice(),
) {
    private val audio = choice.audio ?: preferredLanguage
    private val subtitles = choice.subtitles ?: preferredSubtitles

    fun with(choice: TrackChoice) = TrackPreferences(preferredLanguage, preferredSubtitles, choice)

    /** À appeler avant de lancer un contenu. En direct, seule la langue audio est appliquée. */
    fun applyTo(player: Player, isLive: Boolean) {
        val builder = player.trackSelectionParameters.buildUpon()
            .setPreferredAudioLanguage(audio.ifEmpty { null })
        if (!isLive) {
            val language = subtitles.takeUnless { it == PlaybackLanguages.SUBTITLES_AUTO || it == PlaybackLanguages.SUBTITLES_OFF }
            builder
                .clearOverrides()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, subtitles == PlaybackLanguages.SUBTITLES_OFF)
                .setPreferredTextLanguage(language)
                // Un sous-titre marqué « par défaut » dans le fichier ne s'impose pas ; les « forcés » restent affichés.
                .setIgnoredTextSelectionFlags(C.SELECTION_FLAG_DEFAULT)
        }
        player.trackSelectionParameters = builder.build()
    }

    /** Mode automatique : la langue de l'audio n'est connue qu'une fois les pistes chargées (ou changées). */
    fun updateAutoSubtitles(player: Player, tracks: Tracks) {
        if (subtitles != PlaybackLanguages.SUBTITLES_AUTO) return
        val wanted = listOfNotNull(preferredLanguage.takeIf { needsSubtitles(selectedAudioLanguage(tracks), it) })
        val parameters = player.trackSelectionParameters
        if (parameters.preferredTextLanguages == wanted) return
        player.trackSelectionParameters = parameters.buildUpon().setPreferredTextLanguages(*wanted.toTypedArray()).build()
    }

    private fun selectedAudioLanguage(tracks: Tracks): String? = tracks.groups
        .firstOrNull { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }
        ?.let { group -> (0 until group.length).firstOrNull(group::isTrackSelected)?.let { group.getTrackFormat(it).language } }

    companion object {
        /** Langue audio inconnue : pas de sous-titres, elle est peut-être déjà la bonne. */
        fun needsSubtitles(audioLanguage: String?, preferred: String): Boolean =
            preferred.isNotEmpty() && isKnown(audioLanguage) && audioLanguage?.substringBefore('-') != preferred

        fun isKnown(language: String?): Boolean = !language.isNullOrEmpty() && language != C.LANGUAGE_UNDETERMINED
    }
}