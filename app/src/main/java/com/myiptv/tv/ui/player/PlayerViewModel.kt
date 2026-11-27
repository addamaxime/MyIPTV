package com.myiptv.tv.ui.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import androidx.annotation.OptIn
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.myiptv.tv.core.log.SafeLog
import com.myiptv.tv.data.repository.CatalogRepository
import com.myiptv.tv.data.repository.EpgRepository
import com.myiptv.tv.data.repository.FavoritesRepository
import com.myiptv.tv.data.repository.PlaybackUrlResolver
import com.myiptv.tv.data.repository.SettingsRepository
import com.myiptv.tv.data.repository.VodRepository
import com.myiptv.tv.di.ApplicationScope
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.NowNext
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.player.PlaybackErrors
import com.myiptv.tv.player.PlayerController
import com.myiptv.tv.ui.navigation.PlayContext
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject

sealed interface PlayerStatus {
    data object Loading : PlayerStatus
    data object Buffering : PlayerStatus
    data object Playing : PlayerStatus
    data object Ended : PlayerStatus
    data class Retrying(val message: String) : PlayerStatus
    data class Error(val message: String, val canSkip: Boolean) : PlayerStatus
}

enum class PlayerMenu { NONE, MAIN, AUDIO, SUBTITLES }

data class TrackOption(val label: String, val groupIndex: Int, val trackIndex: Int, val selected: Boolean)

data class PlayerUi(
    val current: StreamItem? = null,
    val title: String = "",
    val currentIndex: Int = 0,
    val playlistSize: Int = 0,
    val isLive: Boolean = true,
    val status: PlayerStatus = PlayerStatus.Loading,
    val bannerVisible: Boolean = true,
    val channelListVisible: Boolean = false,
    val menu: PlayerMenu = PlayerMenu.NONE,
    val nowNext: NowNext? = null,
    val isFavorite: Boolean = false,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val audioTracks: List<TrackOption> = emptyList(),
    val textTracks: List<TrackOption> = emptyList(),
    val subtitlesEnabled: Boolean = false,
)

/**
 * Lecteur : une seule instance d'ExoPlayer (via [PlayerController]), zapping dans le contexte
 * d'origine (groupe, favoris, récents), bandeau EPG, gestion des erreurs et reconnexion.
 */
@OptIn(markerClass = [UnstableApi::class])
@HiltViewModel
class PlayerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext context: Context,
    private val controller: PlayerController,
    private val catalog: CatalogRepository,
    private val favorites: FavoritesRepository,
    private val epg: EpgRepository,
    private val urls: PlaybackUrlResolver,
    private val settings: SettingsRepository,
    private val vod: VodRepository,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    private val streamId: Long = savedStateHandle.get<Long>("streamId") ?: -1L
    private val playContext: String = savedStateHandle.get<String>("ctx") ?: PlayContext.SINGLE
    private val episodeId: String? = savedStateHandle.get<String>("episodeId")?.takeIf { it.isNotEmpty() }
    private val episodeExt: String? = savedStateHandle.get<String>("ext")?.takeIf { it.isNotEmpty() }
    private val episodeTitle: String? = savedStateHandle.get<String>("title")?.takeIf { it.isNotEmpty() }
    private val resume: Boolean = savedStateHandle.get<Boolean>("resume") ?: false

    private val _ui = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = _ui.asStateFlow()

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val player: StateFlow<ExoPlayer?> = _player.asStateFlow()

    private val _playlist = MutableStateFlow<List<StreamItem>>(emptyList())
    val playlist: StateFlow<List<StreamItem>> = _playlist.asStateFlow()

    private var index = 0
    private val loaded = CompletableDeferred<Unit>()
    private var retries = 0
    private var pendingStartMs = 0L
    private var networkLost = false
    private var lastZapAt = 0L

    private var startJob: Job? = null
    private var playJob: Job? = null
    private var zapJob: Job? = null
    private var bannerJob: Job? = null
    private var tickerJob: Job? = null
    private var epgJob: Job? = null
    private var retryJob: Job? = null

    private val connectivity: ConnectivityManager? = context.getSystemService(ConnectivityManager::class.java)

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onLost(network: Network) {
            networkLost = true
        }

        override fun onAvailable(network: Network) {
            viewModelScope.launch {
                if (networkLost || _ui.value.status is PlayerStatus.Error) {
                    networkLost = false
                    SafeLog.i(TAG, "Réseau rétabli : reconnexion")
                    retryNow()
                }
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> _ui.update {
                    if (it.status is PlayerStatus.Error || it.status is PlayerStatus.Retrying || it.status == PlayerStatus.Loading) it
                    else it.copy(status = PlayerStatus.Buffering)
                }
                Player.STATE_READY -> {
                    retries = 0
                    networkLost = false
                    _ui.update { it.copy(status = PlayerStatus.Playing) }
                }
                Player.STATE_ENDED -> {
                    if (_ui.value.isLive) {
                        handleFailure("Le flux s'est interrompu.", network = true)
                    } else {
                        _ui.update { it.copy(status = PlayerStatus.Ended, bannerVisible = true) }
                        savePosition()
                    }
                }
                else -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            SafeLog.w(TAG, "Erreur de lecture (${error.errorCodeName})", error)
            val p = _player.value ?: return
            if (error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                p.seekToDefaultPosition()
                p.prepare()
                return
            }
            handleFailure(PlaybackErrors.describe(error), PlaybackErrors.isNetworkError(error))
        }

        override fun onTracksChanged(tracks: Tracks) = refreshTracks(tracks)

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _ui.update { it.copy(isPlaying = isPlaying) }
        }
    }

    init {
        viewModelScope.launch {
            val item = catalog.stream(streamId)
            if (item == null) {
                _ui.update { it.copy(status = PlayerStatus.Error("Contenu introuvable.", canSkip = false)) }
                loaded.complete(Unit)
                return@launch
            }
            val list = loadPlaylist(item)
            index = list.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
            _playlist.value = list
            val isLive = item.type == ContentType.LIVE && episodeId == null
            if (resume && !isLive) pendingStartMs = savedResumeMs(item)
            _ui.update {
                it.copy(
                    current = list[index],
                    title = episodeTitle ?: list[index].name,
                    currentIndex = index,
                    playlistSize = list.size,
                    isLive = isLive,
                    isFavorite = favorites.isFavoriteNow(list[index]),
                )
            }
            loaded.complete(Unit)
        }
        try {
            connectivity?.registerDefaultNetworkCallback(networkCallback)
        } catch (e: Exception) {
            SafeLog.w(TAG, "Suivi du réseau indisponible", e)
        }
    }

    private suspend fun loadPlaylist(item: StreamItem): List<StreamItem> {
        if (item.type != ContentType.LIVE || episodeId != null) return listOf(item)
        val list = when {
            playContext.startsWith("cat:") ->
                catalog.streamsOfCategory(item.accountId, ContentType.LIVE, playContext.removePrefix("cat:"))
            playContext == PlayContext.FAVORITES -> favorites.favoritesList(item.accountId, ContentType.LIVE)
            playContext == PlayContext.RECENTS -> favorites.recentsList(item.accountId, ContentType.LIVE)
            else -> emptyList()
        }
        return if (list.any { it.id == item.id }) list else listOf(item) + list
    }

    // -----------------------------------------------------------------------------------------
    // Cycle de vie (appelé par l'écran)
    // -----------------------------------------------------------------------------------------

    fun onStart() {
        if (_player.value != null) return
        startJob?.cancel()
        startJob = viewModelScope.launch {
            loaded.await()
            if (_ui.value.current == null) return@launch
            val p = controller.obtain(settings.current().bufferProfile)
            p.addListener(listener)
            _player.value = p
            playCurrent(pendingStartMs)
            pendingStartMs = 0
        }
    }

    /** Arrière-plan : on mémorise la position et on libère le lecteur. */
    fun onStop() {
        startJob?.cancel()
        playJob?.cancel()
        tickerJob?.cancel()
        retryJob?.cancel()
        val p = _player.value ?: return
        if (!_ui.value.isLive) {
            pendingStartMs = p.currentPosition
            savePosition()
        }
        p.removeListener(listener)
        _player.value = null
        controller.release()
    }

    override fun onCleared() {
        try {
            connectivity?.unregisterNetworkCallback(networkCallback)
        } catch (_: Exception) {
        }
        onStop()
        super.onCleared()
    }

    // -----------------------------------------------------------------------------------------
    // Lecture
    // -----------------------------------------------------------------------------------------

    private fun playCurrent(startPositionMs: Long = 0L) {
        val item = _ui.value.current ?: return
        val p = _player.value ?: return
        playJob?.cancel()
        retryJob?.cancel()
        retries = 0
        _ui.update { it.copy(status = PlayerStatus.Loading, nowNext = null, audioTracks = emptyList(), textTracks = emptyList()) }
        playJob = viewModelScope.launch {
            val url = try {
                if (episodeId != null) urls.episodeUrl(item.accountId, episodeId, episodeExt) else urls.urlFor(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SafeLog.w(TAG, "URL de lecture impossible", e)
                _ui.update { it.copy(status = PlayerStatus.Error(e.message ?: "Lecture impossible.", canSkip = it.playlistSize > 1)) }
                return@launch
            }
            if (_player.value !== p) return@launch
            val mediaItem = MediaItem.Builder()
                .setUri(url)
                .setMediaId(item.id.toString())
                .apply { if (url.substringBefore('?').endsWith(".m3u8", ignoreCase = true)) setMimeType(MimeTypes.APPLICATION_M3U8) }
                .build()
            p.setMediaItem(mediaItem, startPositionMs)
            p.prepare()
            p.playWhenReady = true

            if (_ui.value.isLive) {
                appScope.launch { favorites.addRecent(item) }
                loadEpg(item)
            } else {
                startTicker()
            }
            _ui.update { it.copy(isFavorite = favorites.isFavoriteNow(item)) }
            showBanner()
        }
    }

    private fun handleFailure(message: String, network: Boolean) {
        val p = _player.value ?: return
        if (retries < MAX_AUTO_RETRIES) {
            retries++
            _ui.update { it.copy(status = PlayerStatus.Retrying(message)) }
            retryJob?.cancel()
            retryJob = viewModelScope.launch {
                delay(if (network) 2_000 else 1_200)
                if (_player.value === p) {
                    p.prepare()
                    p.playWhenReady = true
                }
            }
        } else {
            if (network) networkLost = true
            _ui.update { it.copy(status = PlayerStatus.Error(message, canSkip = it.isLive && it.playlistSize > 1), bannerVisible = true) }
        }
    }

    fun retryNow() {
        val p = _player.value ?: return
        retries = 0
        if (p.currentMediaItem == null) {
            playCurrent()
            return
        }
        _ui.update { it.copy(status = PlayerStatus.Loading) }
        p.prepare()
        p.playWhenReady = true
    }

    // -----------------------------------------------------------------------------------------
    // Zapping
    // -----------------------------------------------------------------------------------------

    /** delta = -1 : chaîne précédente, +1 : chaîne suivante (dans le contexte d'origine). */
    fun zap(delta: Int) {
        val list = _playlist.value
        if (list.size < 2 || !_ui.value.isLive) return
        index = (index + delta).mod(list.size)
        val item = list[index]
        _ui.update {
            it.copy(
                current = item,
                title = item.name,
                currentIndex = index,
                nowNext = null,
                status = PlayerStatus.Loading,
                bannerVisible = true,
            )
        }
        showBanner()
        // Zapping rapide (plusieurs appuis) : on attend que l'utilisateur s'arrête sur une chaîne.
        val now = System.currentTimeMillis()
        val rapid = now - lastZapAt < RAPID_ZAP_MS
        lastZapAt = now
        zapJob?.cancel()
        zapJob = viewModelScope.launch {
            if (rapid) delay(ZAP_DEBOUNCE_MS)
            playCurrent()
        }
    }

    fun playIndex(newIndex: Int) {
        val list = _playlist.value
        if (newIndex !in list.indices) return
        index = newIndex
        val item = list[newIndex]
        _ui.update { it.copy(current = item, title = item.name, currentIndex = newIndex, channelListVisible = false) }
        playCurrent()
    }

    fun skipToNext() = zap(+1)

    // -----------------------------------------------------------------------------------------
    // Bandeau, EPG, surimpressions
    // -----------------------------------------------------------------------------------------

    fun onOk() {
        if (_ui.value.isLive) {
            if (_ui.value.bannerVisible) hideBanner() else showBanner()
        } else {
            togglePlayPause()
        }
    }

    fun showBanner() {
        _ui.update { it.copy(bannerVisible = true) }
        val item = _ui.value.current
        val nowNext = _ui.value.nowNext
        if (item != null && _ui.value.isLive && nowNext?.now != null && nowNext.now.endMs < System.currentTimeMillis()) {
            loadEpg(item)
        }
        bannerJob?.cancel()
        bannerJob = viewModelScope.launch {
            delay(BANNER_MS)
            if (_ui.value.status == PlayerStatus.Playing || _ui.value.isPlaying) hideBanner()
        }
    }

    private fun hideBanner() {
        bannerJob?.cancel()
        _ui.update { it.copy(bannerVisible = false) }
    }

    private fun loadEpg(item: StreamItem) {
        epgJob?.cancel()
        epgJob = viewModelScope.launch {
            val nowNext = try {
                epg.nowNext(item)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (_ui.value.current?.id == item.id) _ui.update { it.copy(nowNext = nowNext) }
        }
    }

    fun openChannelList() {
        if (_playlist.value.size > 1) _ui.update { it.copy(channelListVisible = true, bannerVisible = false) }
    }

    fun openMenu() = _ui.update { it.copy(menu = PlayerMenu.MAIN, bannerVisible = false) }
    fun openAudioMenu() = _ui.update { it.copy(menu = PlayerMenu.AUDIO) }
    fun openSubtitleMenu() = _ui.update { it.copy(menu = PlayerMenu.SUBTITLES) }

    fun closeOverlays() = _ui.update { it.copy(channelListVisible = false, menu = PlayerMenu.NONE) }

    fun toggleFavorite() {
        val item = _ui.value.current ?: return
        viewModelScope.launch {
            val now = favorites.toggle(item)
            _ui.update { it.copy(isFavorite = now) }
        }
    }

    // -----------------------------------------------------------------------------------------
    // VOD : lecture / pause / avance
    // -----------------------------------------------------------------------------------------

    fun togglePlayPause() {
        val p = _player.value ?: return
        if (p.isPlaying) p.pause() else p.play()
        showBanner()
    }

    fun seekBy(deltaMs: Long) {
        val p = _player.value ?: return
        if (_ui.value.isLive) return
        val duration = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: Long.MAX_VALUE
        p.seekTo((p.currentPosition + deltaMs).coerceIn(0, duration))
        _ui.update { it.copy(positionMs = p.currentPosition) }
        showBanner()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            var ticks = 0
            while (isActive) {
                val p = _player.value ?: break
                val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
                _ui.update { it.copy(positionMs = p.currentPosition, durationMs = duration) }
                if (++ticks % 15 == 0) savePosition()
                delay(1_000)
            }
        }
    }

    private fun savePosition() {
        val p = _player.value ?: return
        val item = _ui.value.current ?: return
        if (_ui.value.isLive) return
        val position = p.currentPosition
        val duration = p.duration.takeIf { it != C.TIME_UNSET } ?: 0L
        val type = if (episodeId != null) ContentType.SERIES else ContentType.VOD
        val remoteId = episodeId ?: item.remoteId
        val parentId = if (episodeId != null) item.remoteId else null
        appScope.launch { vod.savePosition(item.accountId, type, remoteId, parentId, position, duration) }
    }

    private suspend fun savedResumeMs(item: StreamItem): Long {
        val type = if (episodeId != null) ContentType.SERIES else ContentType.VOD
        val point = vod.resumePoint(item.accountId, type, episodeId ?: item.remoteId) ?: return 0L
        return if (point.fraction in 0.01f..0.95f) point.positionMs else 0L
    }

    // -----------------------------------------------------------------------------------------
    // Pistes audio / sous-titres
    // -----------------------------------------------------------------------------------------

    private fun refreshTracks(tracks: Tracks) {
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                val language = format.language?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.FRENCH) }
                    ?.takeIf { it.isNotBlank() }
                when (group.type) {
                    C.TRACK_TYPE_AUDIO -> {
                        val channels = if (format.channelCount > 0) " (${format.channelCount} canaux)" else ""
                        val label = (format.label ?: language ?: "Piste ${audio.size + 1}") + channels
                        audio.add(TrackOption(label, groupIndex, trackIndex, group.isTrackSelected(trackIndex)))
                    }
                    C.TRACK_TYPE_TEXT -> {
                        val label = format.label ?: language ?: "Sous-titres ${text.size + 1}"
                        text.add(TrackOption(label, groupIndex, trackIndex, group.isTrackSelected(trackIndex)))
                    }
                }
            }
        }
        _ui.update { it.copy(audioTracks = audio, textTracks = text, subtitlesEnabled = text.any { t -> t.selected }) }
    }

    fun selectTrack(option: TrackOption, trackType: Int) {
        val p = _player.value ?: return
        val group = p.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(trackType, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        closeOverlays()
    }

    fun disableSubtitles() {
        val p = _player.value ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        closeOverlays()
    }

    private companion object {
        const val TAG = "Player"
        const val MAX_AUTO_RETRIES = 1
        const val BANNER_MS = 5_000L
        const val RAPID_ZAP_MS = 700L
        const val ZAP_DEBOUNCE_MS = 350L
    }
}
