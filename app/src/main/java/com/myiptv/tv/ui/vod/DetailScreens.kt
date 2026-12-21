@file:OptIn(ExperimentalTvMaterial3Api::class, ExperimentalLayoutApi::class)

package com.myiptv.tv.ui.vod

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.domain.model.Episode
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.BackButton
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.RemoteImage
import com.myiptv.tv.ui.components.ratingLabel
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText

private val backdropScrim = Brush.horizontalGradient(listOf(Color(0xF20E1015), Color(0xCC0E1015), Color(0x660E1015)))

@Composable
private fun DetailBackground(imageUrl: String?, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(AppColors.Background)) {
        if (!imageUrl.isNullOrBlank()) {
            RemoteImage(
                url = imageUrl,
                width = 960.dp,
                height = 540.dp,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                shape = RoundedCornerShape(0.dp),
                background = AppColors.Background,
            )
        }
        Box(Modifier.fillMaxSize().background(backdropScrim))
        content()
    }
}

/** Fiche film : affiche, résumé, lecture ou reprise. */
@Composable
fun MovieDetailScreen(
    onBack: () -> Unit,
    onPlay: (StreamItem, Boolean) -> Unit,
    viewModel: MovieDetailViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val resume by viewModel.resume.collectAsStateWithLifecycle()
    val backRequester = remember { FocusRequester() }
    val playRequester = remember { FocusRequester() }
    val item = ui.item
    val info = ui.info

    DetailBackground(info?.backdrop ?: info?.poster ?: item?.icon) {
        Row(
            Modifier.fillMaxSize().padding(horizontal = AppDimens.ScreenHorizontal, vertical = AppDimens.ScreenVertical),
            horizontalArrangement = Arrangement.spacedBy(36.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                BackButton("Retour", onClick = onBack, modifier = Modifier.focusRequester(backRequester))
                RemoteImage(
                    url = info?.poster ?: item?.icon,
                    width = 240.dp,
                    height = 360.dp,
                    fallbackText = item?.name ?: "",
                    contentScale = ContentScale.Crop,
                    shape = RoundedCornerShape(12.dp),
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(info?.name ?: item?.name ?: "", style = AppText.Display, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    info?.releaseDate?.take(4),
                    info?.duration,
                    info?.genre,
                    ratingLabel(info?.rating) ?: ratingLabel(item?.rating),
                ).joinToString("  ·  ")
                if (meta.isNotEmpty()) Text(meta, style = AppText.Body, color = AppColors.OnSurfaceDim)
                when {
                    ui.loading -> LoadingIndicator(size = 36.dp)
                    ui.error != null -> Text(ui.error ?: "", style = AppText.Body, color = AppColors.Error)
                }
                info?.plot?.let { Text(it, style = AppText.Body, maxLines = 6, overflow = TextOverflow.Ellipsis) }
                info?.director?.let { Text("Réalisation : $it", style = AppText.Caption) }
                info?.cast?.let { Text("Avec : $it", style = AppText.Caption, maxLines = 2, overflow = TextOverflow.Ellipsis) }

                val point = resume
                if (point != null && point.fraction > 0.01f) {
                    ProgressBar(point.fraction, Modifier.width(360.dp).padding(top = 8.dp))
                }
                // Les boutons passent à la ligne s'ils ne tiennent pas (Reprendre + Depuis le début + Favori).
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(top = 12.dp),
                ) {
                    if (item != null) {
                        if (point != null && point.fraction > 0.01f) {
                            ActionButton(
                                "Reprendre (${formatMinutes(point.positionMs)})",
                                onClick = { onPlay(item, true) },
                                icon = Icons.Filled.PlayArrow,
                                primary = true,
                                modifier = Modifier.focusRequester(playRequester).leadsBackTo(backRequester),
                            )
                            ActionButton("Depuis le début", onClick = { onPlay(item, false) }, icon = Icons.Filled.Refresh)
                        } else {
                            ActionButton(
                                "Lecture",
                                onClick = { onPlay(item, false) },
                                icon = Icons.Filled.PlayArrow,
                                primary = true,
                                modifier = Modifier.focusRequester(playRequester).leadsBackTo(backRequester),
                            )
                        }
                        ActionButton(
                            if (ui.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                            onClick = viewModel::toggleFavorite,
                            icon = Icons.Filled.Star,
                        )
                        if (point != null && point.fraction > 0.01f) {
                            ActionButton("Retirer de l'historique", onClick = viewModel::forgetProgress, icon = Icons.Filled.Delete)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(item != null, resume != null) { (if (item != null) playRequester else backRequester).requestFocusWithRetry() }
}

/** Fiche série : saisons, épisodes, reprise par épisode. */
@Composable
fun SeriesDetailScreen(
    onBack: () -> Unit,
    onPlayEpisode: (StreamItem, Episode, Boolean) -> Unit,
    viewModel: SeriesDetailViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val positions by viewModel.positions.collectAsStateWithLifecycle()
    val backRequester = remember { FocusRequester() }
    val firstRequester = remember { FocusRequester() }
    val item = ui.item
    val info = ui.info
    val season = ui.selectedSeason
    val episodes = season?.let { info?.episodes?.get(it) }.orEmpty()

    DetailBackground(info?.backdrop ?: info?.cover ?: item?.icon) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = AppDimens.ScreenHorizontal, vertical = AppDimens.ScreenVertical),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    BackButton("Retour", onClick = onBack, modifier = Modifier.focusRequester(backRequester))
                    RemoteImage(
                        url = info?.cover ?: item?.icon,
                        width = 120.dp,
                        height = 180.dp,
                        fallbackText = item?.name ?: "",
                        contentScale = ContentScale.Crop,
                        shape = RoundedCornerShape(10.dp),
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(info?.name ?: item?.name ?: "", style = AppText.Display, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val meta = listOfNotNull(info?.releaseDate?.take(4), info?.genre, ratingLabel(info?.rating)).joinToString("  ·  ")
                    if (meta.isNotEmpty()) Text(meta, style = AppText.Body, color = AppColors.OnSurfaceDim)
                    info?.plot?.let { Text(it, style = AppText.Body, maxLines = 3, overflow = TextOverflow.Ellipsis) }
                    if (item != null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            ActionButton(
                                if (ui.isFavorite) "Retirer des favoris" else "Ajouter aux favoris",
                                onClick = viewModel::toggleFavorite,
                                icon = Icons.Filled.Star,
                                modifier = Modifier.leadsBackTo(backRequester),
                            )
                            if (positions.isNotEmpty()) {
                                ActionButton("Retirer de l'historique", onClick = viewModel::forgetProgress, icon = Icons.Filled.Delete)
                            }
                        }
                    }
                }
            }

            when {
                ui.loading -> LoadingIndicator(size = 40.dp)
                ui.error != null && episodes.isEmpty() -> EmptyState(ui.error ?: "")
            }

            if (info != null && info.seasons.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
                    items(info.seasons, key = { it.number }) { s ->
                        val selected = s.number == season
                        FocusSurface(
                            onClick = { viewModel.selectSeason(s.number) },
                            shape = RoundedCornerShape(20.dp),
                            containerColor = if (selected) AppColors.Primary.copy(alpha = 0.8f) else AppColors.Surface,
                            focusedContainerColor = if (selected) AppColors.Primary else AppColors.SurfaceHigh,
                        ) {
                            Text(s.name, style = AppText.BodyStrong, modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                        }
                    }
                }
            }

            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
                items(episodes, key = { it.id }) { episode ->
                    val point = positions[episode.id]
                    FocusSurface(
                        onClick = { if (item != null) onPlayEpisode(item, episode, point != null) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (episode == episodes.first()) Modifier.focusRequester(firstRequester) else Modifier),
                        focusedScale = 1.02f,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Text("É${episode.number}", style = AppText.BodyStrong, color = AppColors.Primary, modifier = Modifier.width(56.dp))
                            Column(Modifier.weight(1f)) {
                                Text(episode.title, style = AppText.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                episode.plot?.let { Text(it, style = AppText.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                if (point != null) ProgressBar(point.fraction, Modifier.width(240.dp).padding(top = 4.dp))
                            }
                            episode.durationSecs?.let { Text("${it / 60} min", style = AppText.Caption) }
                            if (point != null) Text("Reprendre", style = AppText.Caption, color = AppColors.Primary)
                        }
                    }
                }
            }
        }
    }
    // Sans épisode (chargement, erreur), le focus est sur « Retour ».
    LaunchedEffect(episodes.isNotEmpty(), season) { (if (episodes.isNotEmpty()) firstRequester else backRequester).requestFocusWithRetry() }
}

/** Première action d'une fiche : les flèches gauche et haut mènent au bouton « Retour ». */
private fun Modifier.leadsBackTo(back: FocusRequester): Modifier = focusProperties {
    left = back
    up = back
}

private fun formatMinutes(ms: Long): String {
    val totalMinutes = ms / 60_000
    val h = totalMinutes / 60
    val m = totalMinutes % 60
    return if (h > 0) "${h} h ${m.toString().padStart(2, '0')}" else "$m min"
}
