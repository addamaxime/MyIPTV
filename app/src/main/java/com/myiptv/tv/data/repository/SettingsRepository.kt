package com.myiptv.tv.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.myiptv.tv.domain.model.BufferProfile
import com.myiptv.tv.domain.model.StreamFormat
import com.myiptv.tv.domain.model.StreamSort
import com.myiptv.tv.player.PlaybackLanguages
import com.myiptv.tv.player.TrackChoice
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

data class AppSettings(
    val streamFormat: StreamFormat = StreamFormat.TS,
    val bufferProfile: BufferProfile = BufferProfile.NORMAL,
    val startOnFavorite: Boolean = false,
    val xmltvEnabled: Boolean = false,
    val vodSort: StreamSort = StreamSort.RATING_DESC,
    /** Codes de [PlaybackLanguages]. */
    val audioLanguage: String = "fr",
    val subtitles: String = PlaybackLanguages.SUBTITLES_AUTO,
)

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsRepository @Inject constructor(@ApplicationContext private val context: Context) {

    private val store get() = context.settingsDataStore

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                streamFormat = p[KEY_FORMAT]?.let { enumValueOrNull<StreamFormat>(it) } ?: StreamFormat.TS,
                bufferProfile = p[KEY_BUFFER]?.let { enumValueOrNull<BufferProfile>(it) } ?: BufferProfile.NORMAL,
                startOnFavorite = p[KEY_START_FAVORITE] ?: false,
                xmltvEnabled = p[KEY_XMLTV] ?: false,
                vodSort = p[KEY_VOD_SORT]?.let { enumValueOrNull<StreamSort>(it) } ?: StreamSort.RATING_DESC,
                audioLanguage = p[KEY_AUDIO_LANGUAGE] ?: "fr",
                subtitles = p[KEY_SUBTITLES] ?: PlaybackLanguages.SUBTITLES_AUTO,
            )
        }
        .distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun setStreamFormat(format: StreamFormat) = store.edit { it[KEY_FORMAT] = format.name }
    suspend fun setBufferProfile(profile: BufferProfile) = store.edit { it[KEY_BUFFER] = profile.name }
    suspend fun setStartOnFavorite(enabled: Boolean) = store.edit { it[KEY_START_FAVORITE] = enabled }
    suspend fun setXmltvEnabled(enabled: Boolean) = store.edit { it[KEY_XMLTV] = enabled }
    suspend fun setVodSort(sort: StreamSort) = store.edit { it[KEY_VOD_SORT] = sort.name }
    suspend fun setAudioLanguage(code: String) = store.edit { it[KEY_AUDIO_LANGUAGE] = code }
    suspend fun setSubtitles(code: String) = store.edit { it[KEY_SUBTITLES] = code }

    /** Langues choisies dans le lecteur pour une série : reprises sur ses autres épisodes. */
    suspend fun seriesTracks(accountId: Long, seriesRemoteId: String): TrackChoice {
        val saved = store.data.first()[seriesTracksKey(accountId, seriesRemoteId)]?.split('|') ?: return TrackChoice()
        return TrackChoice(audio = saved.getOrNull(0)?.ifEmpty { null }, subtitles = saved.getOrNull(1)?.ifEmpty { null })
    }

    suspend fun setSeriesTracks(accountId: Long, seriesRemoteId: String, choice: TrackChoice) = store.edit {
        it[seriesTracksKey(accountId, seriesRemoteId)] = "${choice.audio.orEmpty()}|${choice.subtitles.orEmpty()}"
    }

    private fun seriesTracksKey(accountId: Long, seriesRemoteId: String) = stringPreferencesKey("tracks_${accountId}_$seriesRemoteId")

    private inline fun <reified T : Enum<T>> enumValueOrNull(name: String): T? =
        enumValues<T>().firstOrNull { it.name == name }

    private companion object {
        val KEY_FORMAT = stringPreferencesKey("stream_format")
        val KEY_BUFFER = stringPreferencesKey("buffer_profile")
        val KEY_START_FAVORITE = booleanPreferencesKey("start_on_favorite")
        val KEY_XMLTV = booleanPreferencesKey("xmltv_enabled")
        val KEY_VOD_SORT = stringPreferencesKey("vod_sort")
        val KEY_AUDIO_LANGUAGE = stringPreferencesKey("audio_language")
        val KEY_SUBTITLES = stringPreferencesKey("subtitles")
    }
}
