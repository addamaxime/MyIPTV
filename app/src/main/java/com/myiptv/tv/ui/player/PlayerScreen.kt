@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.player

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.BackButton
import com.myiptv.tv.ui.components.AppIcon
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.RemoteImage
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.components.tryRequestFocus
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@androidx.annotation.OptIn(markerClass = [androidx.media3.common.util.UnstableApi::class])
@Composable
fun PlayerScreen(
    onExit: () -> Unit,
    onOpenCatchup: (streamId: Long) -> Unit = {},
    viewModel: PlayerViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val player by viewModel.player.collectAsStateWithLifecycle()
    val playlist by viewModel.playlist.collectAsStateWithLifecycle()

    // Libération du lecteur en arrière-plan, recréation au retour.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.onStart()
                Lifecycle.Event.ON_STOP -> viewModel.onStop()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onStop()
        }
    }

    val countdownActive = ui.nextCountdown != null
    val overlayActive = ui.channelListVisible || ui.menu != PlayerMenu.NONE || ui.status is PlayerStatus.Error || countdownActive
    val rootFocus = remember { FocusRequester() }
    LaunchedEffect(overlayActive) { if (!overlayActive) rootFocus.requestFocusWithRetry() }

    BackHandler(enabled = ui.channelListVisible || ui.menu != PlayerMenu.NONE) { viewModel.closeOverlays() }
    BackHandler(enabled = countdownActive) { viewModel.cancelNextEpisode() }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { event -> if (overlayActive) false else handlePlayerKey(event, ui.isLive, viewModel) }
            .focusRequester(rootFocus)
            .focusable(),
    ) {
        AndroidView(
            factory = { context ->
                PlayerView(context).apply {
                    useController = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                    keepScreenOn = true
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            update = { view -> if (view.player !== player) view.player = player },
            modifier = Modifier.fillMaxSize(),
        )

        // Indicateur central
        when (val status = ui.status) {
            PlayerStatus.Loading, PlayerStatus.Buffering -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator(size = 64.dp)
            }
            is PlayerStatus.Retrying -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LoadingIndicator(size = 56.dp)
                    Text("${status.message} Nouvel essai…", style = AppText.Body)
                }
            }
            else -> Unit
        }

        AnimatedVisibility(
            visible = ui.bannerVisible && !overlayActive,
            enter = fadeIn(tween(150)),
            exit = fadeOut(tween(200)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            if (ui.isLive) LiveBanner(ui) else VodControls(ui)
        }

        val status = ui.status
        if (status is PlayerStatus.Error) {
            ErrorPanel(
                status = status,
                onRetry = viewModel::retryNow,
                onNext = viewModel::skipToNext,
                onBack = onExit,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        if (ui.channelListVisible) {
            ChannelListOverlay(
                items = playlist,
                currentIndex = ui.currentIndex,
                onSelect = viewModel::playIndex,
                onBack = viewModel::closeOverlays,
                modifier = Modifier.align(Alignment.CenterStart),
            )
        }

        if (ui.menu != PlayerMenu.NONE) {
            PlayerMenuOverlay(
                ui = ui,
                viewModel = viewModel,
                onOpenCatchup = onOpenCatchup,
                onExit = onExit,
                modifier = Modifier.align(Alignment.CenterEnd),
            )
        }

        val next = ui.nextEpisode
        val seconds = ui.nextCountdown
        if (next != null && seconds != null) {
            NextEpisodePanel(
                next = next,
                seconds = seconds,
                onPlay = viewModel::playNextEpisode,
                onCancel = viewModel::cancelNextEpisode,
                modifier = Modifier.align(Alignment.BottomEnd).padding(48.dp),
            )
        }
    }
}

private fun handlePlayerKey(event: KeyEvent, isLive: Boolean, viewModel: PlayerViewModel): Boolean {
    val down = event.type == KeyEventType.KeyDown
    return when (event.key) {
        Key.DirectionUp -> {
            if (down) if (isLive) viewModel.zap(-1) else viewModel.openMenu()
            true
        }
        Key.DirectionDown -> {
            if (down) if (isLive) viewModel.zap(+1) else viewModel.openMenu()
            true
        }
        Key.ChannelUp -> {
            if (down) viewModel.zap(+1)
            true
        }
        Key.ChannelDown -> {
            if (down) viewModel.zap(-1)
            true
        }
        Key.DirectionLeft -> {
            if (down) if (isLive) viewModel.openChannelList() else viewModel.seekBy(-10_000)
            true
        }
        Key.DirectionRight -> {
            if (down) if (isLive) viewModel.openChannelList() else viewModel.seekBy(30_000)
            true
        }
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
            // Au relâchement, pas à l'appui : le menu d'options prend le focus dès son ouverture, et le
            // relâchement de OK y validerait aussitôt la première entrée (favori).
            if (event.type == KeyEventType.KeyUp) viewModel.onOk()
            true
        }
        Key.Menu -> {
            if (down) viewModel.openMenu()
            true
        }
        Key.MediaPlayPause, Key.MediaPlay, Key.MediaPause -> {
            if (down) viewModel.togglePlayPause()
            true
        }
        Key.MediaFastForward -> {
            if (down) viewModel.seekBy(30_000)
            true
        }
        Key.MediaRewind -> {
            if (down) viewModel.seekBy(-10_000)
            true
        }
        else -> false
    }
}

private val bannerGradient = Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))

@Composable
private fun LiveBanner(ui: PlayerUi) {
    val item = ui.current ?: return
    val now = System.currentTimeMillis()
    Box(
        Modifier
            .fillMaxWidth()
            .background(bannerGradient)
            .padding(horizontal = 48.dp, vertical = 28.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Text(item.num.toString(), style = AppText.Display, color = AppColors.Primary)
            RemoteImage(url = item.icon, width = 140.dp, height = 80.dp, fallbackText = item.name)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(item.name, style = AppText.Title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (ui.isFavorite) {
                        Spacer(Modifier.width(12.dp))
                        AppIcon(Icons.Filled.Star, tint = AppColors.Favorite)
                    }
                }
                val current = ui.nowNext?.now
                val next = ui.nowNext?.next
                if (current != null) {
                    Text("${formatTime(current.startMs)} – ${formatTime(current.endMs)}  ${current.title}", style = AppText.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    ProgressBar(current.progress(now), Modifier.width(420.dp))
                } else {
                    Text("Pas de guide des programmes", style = AppText.Caption)
                }
                if (next != null) {
                    Text("Ensuite ${formatTime(next.startMs)} : ${next.title}", style = AppText.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (ui.playlistSize > 1) Text("${ui.currentIndex + 1} / ${ui.playlistSize}", style = AppText.Caption)
                if (item.tvArchive) Text("Replay disponible (Menu)", style = AppText.Caption, color = AppColors.Primary)
                Text("▲▼ zapper · ◀▶ liste · OK : options", style = AppText.Caption)
            }
        }
    }
}

@Composable
private fun VodControls(ui: PlayerUi) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(bannerGradient)
            .padding(horizontal = 48.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(ui.title, style = AppText.Title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        val fraction = if (ui.durationMs > 0) ui.positionMs.toFloat() / ui.durationMs else 0f
        ProgressBar(fraction, Modifier.fillMaxWidth())
        Row {
            Text(
                "${formatDuration(ui.positionMs)} / ${formatDuration(ui.durationMs)}",
                style = AppText.Body,
                modifier = Modifier.weight(1f),
            )
            Text(
                (if (ui.isPlaying) "OK : pause" else if (ui.status == PlayerStatus.Ended) "Terminé" else "OK : lecture") +
                    " · ◀ −10 s · ▶ +30 s · ▲▼ : options",
                style = AppText.Caption,
            )
        }
    }
}

@Composable
private fun ErrorPanel(
    status: PlayerStatus.Error,
    onRetry: () -> Unit,
    onNext: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val requester = remember { FocusRequester() }
    Column(
        modifier
            .width(640.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Overlay)
            .padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Lecture impossible", style = AppText.Title, color = AppColors.Error)
        Text(status.message, style = AppText.Body)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("Réessayer", onClick = onRetry, primary = true, modifier = Modifier.focusRequester(requester))
            if (status.canSkip) ActionButton("Chaîne suivante", onClick = onNext)
            ActionButton("Retour", onClick = onBack)
        }
    }
    LaunchedEffect(status) { requester.requestFocusWithRetry() }
}

@Composable
private fun ChannelListOverlay(
    items: List<StreamItem>,
    currentIndex: Int,
    onSelect: (Int) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 4).coerceAtLeast(0))
    val requester = remember { FocusRequester() }
    Row(modifier.fillMaxHeight()) {
        LazyColumn(
            modifier = Modifier.fillMaxHeight().width(460.dp).background(AppColors.Overlay),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                FocusSurface(
                    onClick = { onSelect(index) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (index == currentIndex) Modifier.focusRequester(requester) else Modifier),
                    focusedScale = 1.02f,
                    containerColor = if (index == currentIndex) AppColors.Primary.copy(alpha = 0.25f) else Color.Transparent,
                ) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(item.num.toString(), style = AppText.Caption, modifier = Modifier.width(44.dp))
                        RemoteImage(url = item.icon, width = 64.dp, height = 36.dp, fallbackText = item.name)
                        Text(item.name, style = AppText.Body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
        // À côté de la liste : la flèche droite y mène depuis n'importe quelle chaîne.
        BackButton("Retour", onClick = onBack, modifier = Modifier.padding(16.dp))
    }
    LaunchedEffect(Unit) {
        if (!requester.requestFocusWithRetry()) listState.scrollToItem(currentIndex.coerceAtLeast(0))
        requester.tryRequestFocus()
    }
}

@Composable
private fun PlayerMenuOverlay(
    ui: PlayerUi,
    viewModel: PlayerViewModel,
    onOpenCatchup: (Long) -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val requester = remember { FocusRequester() }
    Column(
        modifier
            .fillMaxHeight()
            .width(440.dp)
            .background(AppColors.Overlay)
            // Beaucoup de pistes : la liste défile, « ← Retour » reste atteignable.
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        when (ui.menu) {
            PlayerMenu.MAIN -> {
                Text("Options", style = AppText.Title)
                Spacer(Modifier.height(4.dp))
                MenuEntry(if (ui.isFavorite) "Retirer des favoris" else "Ajouter aux favoris", Modifier.focusRequester(requester)) {
                    viewModel.toggleFavorite()
                    viewModel.closeOverlays()
                }
                val current = ui.current
                if (ui.isLive && current != null && current.tvArchive) {
                    MenuEntry("Revoir un programme (replay)") {
                        viewModel.closeOverlays()
                        onOpenCatchup(current.id)
                    }
                }
                ui.nextEpisode?.let { next ->
                    MenuEntry("Épisode suivant : ${next.label}") { viewModel.playNextEpisode() }
                }
                MenuEntry("Piste audio (${ui.audioTracks.size})") { viewModel.openAudioMenu() }
                MenuEntry("Sous-titres (${if (ui.subtitlesEnabled) "activés" else "désactivés"})") { viewModel.openSubtitleMenu() }
                if (ui.isLive && ui.playlistSize > 1) MenuEntry("Liste des chaînes") { viewModel.closeOverlays(); viewModel.openChannelList() }
                MenuEntry("← Retour à la vidéo") { viewModel.closeOverlays() }
                MenuEntry("Quitter la lecture", onClick = onExit)
            }
            PlayerMenu.AUDIO -> {
                Text("Piste audio", style = AppText.Title)
                if (ui.audioTracks.isEmpty()) {
                    Text("Aucune piste alternative.", style = AppText.Body)
                }
                ui.audioTracks.forEachIndexed { i, track ->
                    MenuEntry((if (track.selected) "● " else "○ ") + track.label, if (i == 0) Modifier.focusRequester(requester) else Modifier) {
                        viewModel.selectTrack(track, C.TRACK_TYPE_AUDIO)
                    }
                }
                MenuEntry("← Retour", if (ui.audioTracks.isEmpty()) Modifier.focusRequester(requester) else Modifier) { viewModel.openMenu() }
            }
            PlayerMenu.SUBTITLES -> {
                Text("Sous-titres", style = AppText.Title)
                MenuEntry((if (!ui.subtitlesEnabled) "● " else "○ ") + "Désactivés", Modifier.focusRequester(requester)) {
                    viewModel.disableSubtitles()
                }
                ui.textTracks.forEach { track ->
                    MenuEntry((if (track.selected) "● " else "○ ") + track.label) { viewModel.selectTrack(track, C.TRACK_TYPE_TEXT) }
                }
                MenuEntry("← Retour") { viewModel.openMenu() }
            }
            PlayerMenu.NONE -> Unit
        }
    }
    LaunchedEffect(ui.menu) { requester.requestFocusWithRetry() }
}

@Composable
private fun NextEpisodePanel(
    next: NextEpisode,
    seconds: Int,
    onPlay: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val requester = remember { FocusRequester() }
    Column(
        modifier
            .width(520.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Overlay)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Épisode suivant", style = AppText.Caption, color = AppColors.Primary)
        Text(next.label, style = AppText.Title, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text("Lecture dans $seconds s", style = AppText.Body)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("Lire maintenant", onClick = onPlay, primary = true, modifier = Modifier.focusRequester(requester))
            ActionButton("Annuler", onClick = onCancel)
        }
    }
    LaunchedEffect(Unit) { requester.requestFocusWithRetry() }
}

@Composable
private fun MenuEntry(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth(), focusedScale = 1.02f, containerColor = Color.Transparent) {
        Text(label, style = AppText.Body, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(ms))

private fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0:00"
    val totalSeconds = ms / 1000
    val h = totalSeconds / 3600
    val m = (totalSeconds % 3600) / 60
    val s = totalSeconds % 60
    return if (h > 0) String.format(Locale.FRANCE, "%d:%02d:%02d", h, m, s) else String.format(Locale.FRANCE, "%d:%02d", m, s)
}
