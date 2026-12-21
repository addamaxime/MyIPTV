@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.account

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.server.ServerState
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.TvTextField
import com.myiptv.tv.ui.components.ScreenHeader
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppDimens
import com.myiptv.tv.ui.theme.AppText
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ajout d'un compte : QR code (configuration depuis le téléphone) à gauche,
 * saisie à la télécommande en solution de secours à droite.
 */
@Composable
fun AddAccountScreen(
    isFirstAccount: Boolean,
    onDone: () -> Unit,
    onBack: () -> Unit = {},
    viewModel: AddAccountViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val server by viewModel.serverState.collectAsStateWithLifecycle()
    val qr by viewModel.qrCode.collectAsStateWithLifecycle()
    val refresh by viewModel.refreshState.collectAsStateWithLifecycle()

    // Le serveur n'écoute que lorsque l'écran est visible.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.startServer()
                Lifecycle.Event.ON_STOP -> viewModel.stopServer()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.stopServer()
        }
    }

    LaunchedEffect(ui.done) {
        if (ui.done) {
            delay(1_800)
            onDone()
        }
    }

    val firstFieldRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { firstFieldRequester.requestFocusWithRetry() }

    Row(
        Modifier
            .fillMaxSize()
            .background(AppColors.Background)
            .padding(horizontal = AppDimens.ScreenHorizontal, vertical = AppDimens.ScreenVertical),
        horizontalArrangement = Arrangement.spacedBy(48.dp),
    ) {
        // ---- Colonne QR code ----
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Premier lancement : aucun écran précédent.
            if (isFirstAccount) Text("Bienvenue sur MyIPTV", style = AppText.Display) else ScreenHeader("Ajouter un compte", onBack)
            Text("Depuis votre téléphone", style = AppText.Section)
            Text(
                "Scannez ce QR code avec un téléphone connecté au même réseau Wi-Fi, puis remplissez le formulaire.",
                style = AppText.Body,
                color = AppColors.OnSurfaceDim,
            )
            Spacer(Modifier.height(8.dp))
            when (val s = server) {
                is ServerState.Running -> {
                    Box(
                        Modifier
                            .size(260.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .padding(12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bitmap = qr
                        if (bitmap != null) {
                            Image(
                                bitmap = bitmap,
                                contentDescription = "QR code de configuration",
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            LoadingIndicator()
                        }
                    }
                    Text("Ou tapez cette adresse dans le navigateur du téléphone :", style = AppText.Caption)
                    Text(s.url, style = AppText.BodyStrong, color = AppColors.Primary)
                    Text("Valable jusqu'à ${formatTime(s.expiresAtMs)} · usage unique", style = AppText.Caption)
                }
                is ServerState.Stopped -> {
                    Text(s.reason ?: "Démarrage du serveur local…", style = AppText.Body, color = AppColors.OnSurfaceDim)
                    if (s.reason != null) ActionButton("Afficher un nouveau QR code", onClick = viewModel::startServer)
                }
            }
        }

        // ---- Colonne saisie télécommande ----
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ou saisissez à la télécommande", style = AppText.Section)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                KindChip("Xtream Codes", ui.kind == AccountKind.XTREAM) { viewModel.setKind(AccountKind.XTREAM) }
                KindChip("Playlist M3U", ui.kind == AccountKind.M3U) { viewModel.setKind(AccountKind.M3U) }
            }
            if (ui.kind == AccountKind.XTREAM) {
                TvTextField(
                    value = ui.server,
                    onValueChange = viewModel::setServer,
                    label = "URL du serveur",
                    placeholder = "http://exemple.com:8080",
                    keyboardType = KeyboardType.Uri,
                    focusRequester = firstFieldRequester,
                )
                TvTextField(value = ui.username, onValueChange = viewModel::setUsername, label = "Nom d'utilisateur")
                TvTextField(
                    value = ui.password,
                    onValueChange = viewModel::setPassword,
                    label = "Mot de passe",
                    isPassword = true,
                    keyboardType = KeyboardType.Password,
                )
            } else {
                TvTextField(
                    value = ui.m3uUrl,
                    onValueChange = viewModel::setM3uUrl,
                    label = "URL de la playlist M3U",
                    placeholder = "http://exemple.com/playlist.m3u",
                    keyboardType = KeyboardType.Uri,
                    focusRequester = firstFieldRequester,
                )
            }
            TvTextField(
                value = ui.name,
                onValueChange = viewModel::setName,
                label = "Nom du compte (facultatif)",
                imeAction = ImeAction.Done,
                onImeAction = viewModel::submitManual,
            )
            ActionButton(
                text = if (ui.testing) "Test en cours…" else "Tester et enregistrer",
                onClick = viewModel::submitManual,
                primary = true,
                enabled = !ui.testing && !ui.done,
            )
            ui.message?.let { message ->
                Text(
                    message,
                    style = AppText.BodyStrong,
                    color = when {
                        ui.isError -> AppColors.Error
                        ui.done -> AppColors.Success
                        else -> AppColors.OnSurfaceDim
                    },
                )
            }
            val r = refresh
            if (ui.done && r is RefreshState.Running) {
                Text("${r.step} ${if (r.count > 0) "(${r.count})" else ""}", style = AppText.Caption)
                ProgressBar(r.fraction, Modifier.width(360.dp))
            }
        }
    }
}

@Composable
private fun KindChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FocusSurface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        containerColor = if (selected) AppColors.Primary.copy(alpha = 0.8f) else AppColors.Surface,
        focusedContainerColor = if (selected) AppColors.Primary else AppColors.SurfaceHigh,
    ) {
        Text(label, style = AppText.BodyStrong, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
    }
}

private fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(ms))
