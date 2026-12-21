@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.start

import androidx.activity.compose.ReportDrawn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.R
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.AppIcon
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText

/**
 * Accueil : deux grands blocs, « Chaînes » (TV en direct) et « Films & Séries ».
 * Chacun ouvre un écran complet avec sa propre recherche ; Retour ramène ici.
 */
@Composable
fun StartScreen(
    onOpenLive: () -> Unit,
    onOpenVod: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    // Bloc à refocaliser au retour d'une section : 0 = Chaînes, 1 = Films & Séries, 2 = Réglages.
    var lastFocused by rememberSaveable { mutableIntStateOf(0) }
    val requesters = remember { List(3) { FocusRequester() } }
    LaunchedEffect(Unit) { requesters[lastFocused].requestFocusWithRetry() }

    // Signal « affichage complet » pour les mesures de démarrage (Macrobenchmark).
    ReportDrawn()

    Column(
        Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .padding(horizontal = AppDimens.ScreenHorizontal, vertical = AppDimens.ScreenVertical),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Logo (même visuel que la bannière Fire TV).
        Image(
            painter = painterResource(R.drawable.tv_banner),
            contentDescription = "myIPTV",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .height(96.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(14.dp)),
        )
        Spacer(Modifier.height(28.dp))
        Row(
            Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            StartBlock(
                title = "Chaînes",
                subtitle = "TV en direct, favoris, replay",
                icon = Icons.AutoMirrored.Filled.List,
                onClick = onOpenLive,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(requesters[0])
                    .onFocusChanged { if (it.isFocused) lastFocused = 0 },
            )
            StartBlock(
                title = "Films & Séries",
                subtitle = "Catalogue, reprise de lecture",
                icon = Icons.Filled.PlayArrow,
                onClick = onOpenVod,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(requesters[1])
                    .onFocusChanged { if (it.isFocused) lastFocused = 1 },
            )
        }
        Spacer(Modifier.height(24.dp))
        ActionButton(
            text = "Réglages",
            onClick = onOpenSettings,
            icon = Icons.Filled.Settings,
            modifier = Modifier
                .focusRequester(requesters[2])
                .onFocusChanged { if (it.isFocused || it.hasFocus) lastFocused = 2 },
        )
    }
}

@Composable
private fun StartBlock(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusSurface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        focusedScale = 1.04f,
    ) { focused ->
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
        ) {
            AppIcon(icon, tint = if (focused) AppColors.Primary else AppColors.OnSurface, size = 96.dp)
            Text(title, style = AppText.Display, maxLines = 1)
            Text(subtitle, style = AppText.Body, color = AppColors.OnSurfaceDim, maxLines = 1)
        }
    }
}
