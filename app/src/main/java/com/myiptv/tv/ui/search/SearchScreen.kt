@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.search

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Phone
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.data.repository.ChannelGuide
import com.myiptv.tv.data.server.ServerState
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.SearchResult
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FilterChip
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.ProgramLineView
import com.myiptv.tv.ui.components.RemoteImage
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.ScreenHeader
import com.myiptv.tv.ui.components.TvTextField
import com.myiptv.tv.ui.components.ignoreStrayRelease
import com.myiptv.tv.ui.components.ratingLabel
import com.myiptv.tv.ui.components.rememberProgramLine
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Recherche d'un onglet (chaînes, ou films et séries) : résultats instantanés pendant la saisie. */
@Composable
fun SearchScreen(
    onBack: () -> Unit,
    onOpenResult: (SearchResult) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
) {
    val query by viewModel.query.collectAsStateWithLifecycle()
    val filter by viewModel.filter.collectAsStateWithLifecycle()
    val isVod = viewModel.isVod
    val groupName by viewModel.groupName.collectAsStateWithLifecycle()
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val phonePanel by viewModel.phonePanel.collectAsStateWithLifecycle()
    val server by viewModel.serverState.collectAsStateWithLifecycle()
    val qr by viewModel.qrCode.collectAsStateWithLifecycle()

    val fieldRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { fieldRequester.requestFocusWithRetry() }

    val firstResultRequester = remember { FocusRequester() }
    val resultsState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    /** Saisie validée : le focus passe au premier résultat, sauf si l'utilisateur a repris la main entre-temps. */
    var pendingFocus by remember { mutableStateOf<Job?>(null) }
    fun showResults() {
        pendingFocus?.cancel()
        pendingFocus = scope.launch {
            if (!viewModel.awaitResults()) return@launch
            resultsState.scrollToItem(0)
            firstResultRequester.requestFocusWithRetry()
        }
    }
    LaunchedEffect(query) { pendingFocus?.cancel() }

    // Nouveaux résultats (télécommande ou téléphone) : la liste repart du haut, mais pas au retour d'une fiche.
    var shownQuery by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(ui.query) {
        if (ui.query != shownQuery) {
            shownQuery = ui.query
            if (ui.results.isNotEmpty()) resultsState.scrollToItem(0)
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) viewModel.onScreenStopped() }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.onScreenStopped()
        }
    }

    ScreenColumn {
        ScreenHeader(
            when {
                viewModel.inGroup -> "Rechercher dans $groupName"
                isVod -> "Rechercher un film ou une série"
                else -> "Rechercher une chaîne"
            },
            onBack,
        )
        Row(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TvTextField(
                value = query,
                onValueChange = viewModel::setQuery,
                label = "",
                placeholder = if (isVod) "Titre du film ou de la série" else "Nom de la chaîne",
                imeAction = ImeAction.Search,
                onImeAction = ::showResults,
                focusRequester = fieldRequester,
                openOnClick = true,
                onOpen = { pendingFocus?.cancel() },
                modifier = Modifier.weight(1f).onFocusChanged { if (!it.hasFocus) pendingFocus?.cancel() },
            )
            ActionButton(
                text = if (phonePanel) "Masquer le QR" else "Saisir sur le téléphone",
                onClick = viewModel::togglePhonePanel,
                icon = Icons.Filled.Phone,
            )
        }
        if (isVod && !viewModel.inGroup) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                SearchFilter.values().forEach { f ->
                    FilterChip(f.label, selected = f == filter) { viewModel.setFilter(f) }
                }
            }
        }

        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Box(Modifier.weight(1f).fillMaxSize()) {
                when {
                    ui.results.isNotEmpty() -> LazyColumn(
                        state = resultsState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
                    ) {
                        items(ui.results, key = { it.item.id }) { result ->
                            SearchResultRow(
                                result,
                                viewModel.guide,
                                onClick = { onOpenResult(result) },
                                modifier = if (result == ui.results.first()) Modifier.focusRequester(firstResultRequester).ignoreStrayRelease() else Modifier,
                            )
                        }
                    }
                    ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                    ui.searched -> EmptyState("Aucun résultat pour « $query ».")
                    else -> EmptyState("OK pour ouvrir le clavier, puis tapez quelques lettres : « tele » trouve « Télé ».")
                }
            }
            if (phonePanel) {
                PhonePanel(server, qr)
            }
        }
    }
}

@Composable
private fun SearchResultRow(result: SearchResult, guide: ChannelGuide, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val item = result.item
    val program = if (item.type == ContentType.LIVE) rememberProgramLine(item, guide) else null
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth(), focusedScale = 1.02f) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            val isPoster = item.type != ContentType.LIVE
            RemoteImage(
                url = item.icon,
                width = if (isPoster) 48.dp else 96.dp,
                height = if (isPoster) 72.dp else 54.dp,
                fallbackText = item.name,
            )
            Column(Modifier.weight(1f)) {
                Text(
                    "${item.name} — ${result.categoryName}",
                    style = AppText.BodyStrong,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        when (item.type) {
                            ContentType.LIVE -> "Chaîne n° ${item.num}"
                            ContentType.VOD -> "Film" + (ratingLabel(item.rating)?.let { " · $it" } ?: "")
                            ContentType.SERIES -> "Série" + (ratingLabel(item.rating)?.let { " · $it" } ?: "")
                        },
                        style = AppText.Caption,
                    )
                    if (program != null) ProgramLineView(program, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun PhonePanel(server: ServerState, qr: androidx.compose.ui.graphics.ImageBitmap?) {
    Column(
        Modifier
            .width(300.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(AppColors.Surface)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Tapez votre recherche sur le téléphone", style = AppText.BodyStrong)
        when (server) {
            is ServerState.Running -> {
                Box(
                    Modifier.size(220.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).padding(10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (qr != null) {
                        Image(bitmap = qr, contentDescription = "QR code", filterQuality = FilterQuality.None, modifier = Modifier.fillMaxSize())
                    } else {
                        LoadingIndicator()
                    }
                }
                Text(server.url, style = AppText.Caption, color = AppColors.Primary)
            }
            is ServerState.Stopped -> Text(server.reason ?: "Démarrage…", style = AppText.Caption)
        }
    }
}
