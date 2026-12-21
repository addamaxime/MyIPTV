@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.data.repository.ChannelGuide
import com.myiptv.tv.domain.model.Category
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import java.util.Locale

private val Category.unit: String
    get() = when (type) {
        ContentType.LIVE -> "chaînes"
        ContentType.VOD -> "films"
        ContentType.SERIES -> "séries"
    }

/** Carte d'un groupe favori. */
@Composable
fun GroupCard(
    category: Category,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusSurface(
        onClick = onClick,
        onLongClick = onMenu,
        onMenu = onMenu,
        modifier = modifier.height(96.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    category.displayName,
                    style = AppText.BodyStrong,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text("${category.channelCount} ${category.unit}", style = AppText.Caption)
            }
            if (category.isFavorite) AppIcon(Icons.Filled.Star, tint = AppColors.Favorite, size = 20.dp)
        }
    }
}

/**
 * Ligne suivie de son bouton « ⋮ » (options) : flèche droite puis OK ouvre le menu, sans touche Menu
 * ni appui long. [modifier] porte sur l'ensemble : un focusRequester vise la ligne (premier élément)
 * et onFocusChanged voit le focus de la ligne comme celui du bouton.
 */
@Composable
private fun RowWithOptions(
    onOptions: () -> Unit,
    modifier: Modifier = Modifier,
    row: @Composable (Modifier) -> Unit,
) {
    Row(
        modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        row(Modifier.weight(1f))
        OptionsButton(onClick = onOptions)
    }
}

/** Ligne pleine largeur de la liste « Tous les groupes » : le nom long reste lisible. */
@Composable
fun GroupRow(
    category: Category,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    RowWithOptions(onOptions = onMenu, modifier = modifier) { rowModifier ->
        GroupRowSurface(category, onClick, onMenu, rowModifier)
    }
}

@Composable
private fun GroupRowSurface(
    category: Category,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    modifier: Modifier,
) {
    FocusSurface(
        onClick = onClick,
        onLongClick = onMenu,
        onMenu = onMenu,
        modifier = modifier,
        focusedScale = 1.02f,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                category.displayName,
                style = AppText.BodyStrong,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (category.isFavorite) AppIcon(Icons.Filled.Star, tint = AppColors.Favorite, size = 20.dp)
            Text("${category.channelCount} ${category.unit}", style = AppText.Caption, maxLines = 1)
        }
    }
}

/** Petite carte de chaîne (lignes « Favoris » et « Récents »). */
@Composable
fun ChannelCard(
    item: StreamItem,
    guide: ChannelGuide,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val program = rememberProgramLine(item, guide)
    FocusSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        onMenu = onLongClick,
        modifier = modifier.width(200.dp),
    ) {
        Column(
            Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RemoteImage(url = item.icon, width = 120.dp, height = 68.dp, fallbackText = item.name)
            Spacer(Modifier.height(8.dp))
            Text(
                item.name,
                style = AppText.Body,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Hauteur réservée : la rangée ne bouge pas quand le programme arrive.
            Box(Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 28.dp)) {
                if (program != null) ProgramLineView(program, showUntil = false)
            }
        }
    }
}

/** Ligne de la liste des chaînes d'un groupe : numéro, logo, nom, programme en cours. */
@Composable
fun ChannelRow(
    item: StreamItem,
    guide: ChannelGuide,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
) {
    val program = rememberProgramLine(item, guide)
    RowWithOptions(onOptions = onLongClick, modifier = modifier) { rowModifier ->
        ChannelRowSurface(item, program, isFavorite, onClick, onLongClick, rowModifier, badge)
    }
}

@Composable
private fun ChannelRowSurface(
    item: StreamItem,
    program: ProgramLine?,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier,
    badge: String?,
) {
    FocusSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        onMenu = onLongClick,
        modifier = modifier,
        focusedScale = 1.02f,
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                item.num.toString(),
                style = AppText.Caption,
                modifier = Modifier.width(56.dp),
                maxLines = 1,
            )
            RemoteImage(url = item.icon, width = 96.dp, height = 54.dp, fallbackText = item.name)
            Column(Modifier.weight(1f)) {
                Text(item.name, style = AppText.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (program != null) ProgramLineView(program)
            }
            if (badge != null) Text(badge, style = AppText.Caption, color = AppColors.Primary, maxLines = 1)
            if (isFavorite) AppIcon(Icons.Filled.Star, tint = AppColors.Favorite, size = 20.dp)
        }
    }
}

/** Note affichée avec une décimale (« 6.652 » → « ★ 6,7 ») ; null si absente ou à zéro. */
fun ratingLabel(rating: String?): String? {
    val value = rating?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val number = value.replace(',', '.').toDoubleOrNull() ?: return "★ $value"
    return if (number <= 0) null else "★ " + String.format(Locale.FRANCE, "%.1f", number).removeSuffix(",0")
}

/** Affiche de film / série : grande image, puis titre et informations (note, progression) dessous. */
@Composable
fun PosterCard(
    title: String,
    imageUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    subtitle: String? = null,
    isFavorite: Boolean = false,
) {
    FocusSurface(
        onClick = onClick,
        onLongClick = onLongClick,
        onMenu = onLongClick,
        modifier = modifier.width(160.dp),
        shape = RoundedCornerShape(10.dp),
        focusedScale = 1.08f,
    ) {
        Column {
            RemoteImage(
                url = imageUrl,
                width = 160.dp,
                height = 240.dp,
                fallbackText = title,
                contentScale = ContentScale.Crop,
                shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
            )
            Column(Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
                // Toujours deux lignes de titre : les cartes d'une même rangée ont la même hauteur.
                Text(title, style = AppText.Caption.copy(color = AppColors.OnSurface), minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(subtitle.orEmpty(), style = AppText.Caption, maxLines = 1, modifier = Modifier.weight(1f))
                    if (isFavorite) AppIcon(Icons.Filled.Star, tint = AppColors.Favorite, size = 16.dp)
                }
            }
        }
    }
}
