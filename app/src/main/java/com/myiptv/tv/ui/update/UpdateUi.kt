@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.BuildConfig
import com.myiptv.tv.data.update.AppRelease
import com.myiptv.tv.data.update.UpdateManager
import com.myiptv.tv.data.update.UpdateState
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class UpdateViewModel @Inject constructor(private val manager: UpdateManager) : ViewModel() {
    val state: StateFlow<UpdateState> = manager.state

    /** Vérification discrète au démarrage (une fois par lancement de l'application). */
    fun checkOnStart() {
        if (manager.state.value == UpdateState.Idle && !checkedThisLaunch) {
            checkedThisLaunch = true
            viewModelScope.launch { manager.check(silent = true) }
        }
    }

    fun checkNow() {
        viewModelScope.launch { manager.check(silent = false) }
    }

    private var downloadJob: Job? = null

    fun install(release: AppRelease) {
        downloadJob?.cancel()
        downloadJob = viewModelScope.launch { manager.downloadAndInstall(release) }
    }

    /** Annule un téléchargement en cours (bouton « Annuler » ou Retour). */
    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        manager.onDownloadCancelled()
    }

    fun dismiss() = manager.dismiss()

    private companion object {
        @Volatile
        var checkedThisLaunch = false
    }
}

/** Message « mise à jour disponible » affiché par-dessus l'application. */
@Composable
fun UpdatePrompt(checkOnStart: Boolean, viewModel: UpdateViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { if (checkOnStart) viewModel.checkOnStart() }

    when (val s = state) {
        is UpdateState.Available -> UpdateDialog(
            title = "Mise à jour disponible : ${s.release.version}",
            message = s.release.notes ?: "Une nouvelle version de MyIPTV est disponible.",
            onDismiss = viewModel::dismiss,
        ) { requester ->
            ActionButton("Installer", onClick = { viewModel.install(s.release) }, primary = true, modifier = Modifier.focusRequester(requester))
            ActionButton("Plus tard", onClick = viewModel::dismiss)
        }
        is UpdateState.Downloading -> UpdateDialog(
            title = "Téléchargement de la version ${s.release.version}…",
            message = "${(s.fraction * 100).toInt()} %",
            onDismiss = viewModel::cancelDownload,
            progress = s.fraction,
        ) { requester ->
            ActionButton("Annuler", onClick = viewModel::cancelDownload, modifier = Modifier.focusRequester(requester))
        }
        is UpdateState.Failed -> UpdateDialog(
            title = "Mise à jour",
            message = s.message,
            onDismiss = viewModel::dismiss,
        ) { requester ->
            ActionButton("OK", onClick = viewModel::dismiss, primary = true, modifier = Modifier.focusRequester(requester))
        }
        else -> Unit
    }
}

@Composable
private fun UpdateDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    progress: Float? = null,
    buttons: @Composable (FocusRequester) -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        val requester = remember { FocusRequester() }
        Column(
            Modifier
                .widthIn(min = 420.dp, max = 620.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppColors.Surface)
                .padding(28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(title, style = AppText.Section)
            Text("Version installée : ${BuildConfig.VERSION_NAME}", style = AppText.Caption)
            Text(message, style = AppText.Body, maxLines = 8, overflow = TextOverflow.Ellipsis)
            if (progress != null) ProgressBar(progress, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { buttons(requester) }
        }
        LaunchedEffect(Unit) { requester.requestFocusWithRetry() }
    }
}
