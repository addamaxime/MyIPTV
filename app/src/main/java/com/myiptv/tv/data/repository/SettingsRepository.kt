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
    val searchIncludeVod: Boolean = false,
    val xmltvEnabled: Boolean = false,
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
                searchIncludeVod = p[KEY_SEARCH_VOD] ?: false,
                xmltvEnabled = p[KEY_XMLTV] ?: false,
            )
        }
        .distinctUntilChanged()

    suspend fun current(): AppSettings = settings.first()

    suspend fun setStreamFormat(format: StreamFormat) = store.edit { it[KEY_FORMAT] = format.name }
    suspend fun setBufferProfile(profile: BufferProfile) = store.edit { it[KEY_BUFFER] = profile.name }
    suspend fun setStartOnFavorite(enabled: Boolean) = store.edit { it[KEY_START_FAVORITE] = enabled }
    suspend fun setSearchIncludeVod(enabled: Boolean) = store.edit { it[KEY_SEARCH_VOD] = enabled }
    suspend fun setXmltvEnabled(enabled: Boolean) = store.edit { it[KEY_XMLTV] = enabled }

    private inline fun <reified T : Enum<T>> enumValueOrNull(name: String): T? =
        enumValues<T>().firstOrNull { it.name == name }

    private companion object {
        val KEY_FORMAT = stringPreferencesKey("stream_format")
        val KEY_BUFFER = stringPreferencesKey("buffer_profile")
        val KEY_START_FAVORITE = booleanPreferencesKey("start_on_favorite")
        val KEY_SEARCH_VOD = booleanPreferencesKey("search_include_vod")
        val KEY_XMLTV = booleanPreferencesKey("xmltv_enabled")
    }
}
