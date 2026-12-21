@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.BuildConfig
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.data.update.UpdateState
import com.myiptv.tv.player.PlaybackLanguages
import com.myiptv.tv.ui.account.RefreshStatusLine
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.ScreenHeader
import com.myiptv.tv.ui.components.SectionTitle
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import com.myiptv.tv.ui.update.UpdateViewModel

/** Destinations ouvertes depuis les réglages. */
data class SettingsNavigation(
    val onAccounts: () -> Unit,
    val onAddAccount: () -> Unit,
    val onAccountInfo: () -> Unit,
    val onHiddenGroups: () -> Unit,
    val onHideRules: () -> Unit,
    val onFavoriteOrder: () -> Unit,
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    navigation: SettingsNavigation,
    extraItems: @Composable () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
    updateViewModel: UpdateViewModel = hiltViewModel(),
) {
    val update by updateViewModel.state.collectAsStateWithLifecycle()
    val dataMessage by viewModel.dataMessage.collectAsStateWithLifecycle()
    // Suppression en attente de confirmation (action irréversible).
    var confirm by remember { mutableStateOf<ConfirmAction?>(null) }
    var languageMenu by remember { mutableStateOf<LanguageMenu?>(null) }
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val refresh by viewModel.refreshState.collectAsStateWithLifecycle()
    val demoMessage by viewModel.demoMessage.collectAsStateWithLifecycle()
    val firstRequester = remember { FocusRequester() }

    ScreenColumn {
        ScreenHeader("Réglages", onBack)
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp, horizontal = 4.dp),
        ) {
            item { SectionTitle("Compte") }
            item {
                SettingRow(
                    title = "Comptes",
                    value = account?.name ?: "aucun",
                    onClick = navigation.onAccounts,
                    modifier = Modifier.focusRequester(firstRequester),
                )
            }
            item { SettingRow("Ajouter un compte (QR code)", null, navigation.onAddAccount) }
            item {
                SettingRow(
                    title = "Infos du compte",
                    value = account?.expDate?.let { "expire le ${AccountRepository.formatDate(it)}" },
                    onClick = navigation.onAccountInfo,
                )
            }
            item {
                SettingRow(
                    title = "Forcer le rafraîchissement",
                    value = if (refresh is RefreshState.Running) "en cours…" else null,
                    onClick = viewModel::forceRefresh,
                )
            }
            item { RefreshStatusLine(refresh) }

            item { SectionTitle("Groupes") }
            item { SettingRow("Groupes masqués", null, navigation.onHiddenGroups) }
            item { SettingRow("Règles de masquage par mot-clé", null, navigation.onHideRules) }
            item { SettingRow("Ordre des groupes favoris", null, navigation.onFavoriteOrder) }
            item {
                SettingRow(
                    "Démarrer sur le premier groupe favori",
                    if (settings.startOnFavorite) "Oui" else "Non",
                    { viewModel.toggleStartOnFavorite() },
                )
            }

            item { SectionTitle("Lecture") }
            item { SettingRow("Langue préférée", PlaybackLanguages.audioLabel(settings.audioLanguage), { languageMenu = LanguageMenu.AUDIO }) }
            item { SettingRow("Sous-titres des films et séries", PlaybackLanguages.subtitleLabel(settings.subtitles), { languageMenu = LanguageMenu.SUBTITLES }) }
            item { SettingRow("Format des flux en direct", settings.streamFormat.label, { viewModel.toggleStreamFormat() }) }
            item { SettingRow("Mémoire tampon", settings.bufferProfile.label, { viewModel.cycleBuffer() }) }

            item { SectionTitle("Guide des programmes") }
            item {
                SettingRow(
                    "Guide complet XMLTV (au rafraîchissement)",
                    if (settings.xmltvEnabled) "Oui" else "Non",
                    { viewModel.toggleXmltv() },
                )
            }
            item { extraItems() }

            item { SectionTitle("Données") }
            item { SettingRow("Supprimer tous les favoris", null, { confirm = ConfirmAction.FAVORITES }) }
            item { SettingRow("Supprimer l'historique des chaînes regardées", null, { confirm = ConfirmAction.RECENTS }) }
            dataMessage?.let { message -> item { Text(message, style = AppText.Caption, color = AppColors.Primary) } }

            item { SectionTitle("Application") }
            item {
                SettingRow(
                    "Rechercher une mise à jour (version ${BuildConfig.VERSION_NAME})",
                    when (update) {
                        UpdateState.Checking -> "Vérification…"
                        UpdateState.UpToDate -> "À jour"
                        is UpdateState.Available -> "Disponible"
                        is UpdateState.Downloading -> "Téléchargement…"
                        else -> null
                    },
                    updateViewModel::checkNow,
                )
            }

            if (BuildConfig.DEBUG) {
                item { SectionTitle("Développement (debug)") }
                item {
                    SettingRow(
                        "Ajouter le compte de démo (faux serveur local, 5 000 chaînes fictives)",
                        null,
                        viewModel::addDemoAccount,
                    )
                }
                item { demoMessage?.let { Text(it, style = AppText.Caption) } }
            }
        }
    }
    LaunchedEffect(Unit) { firstRequester.requestFocusWithRetry() }

    languageMenu?.let { menu ->
        val isAudio = menu == LanguageMenu.AUDIO
        val choices = if (isAudio) PlaybackLanguages.AUDIO_CHOICES else PlaybackLanguages.SUBTITLE_CHOICES
        val current = choices.indexOf(if (isAudio) settings.audioLanguage else settings.subtitles)
        OptionsDialog(
            title = if (isAudio) "Langue préférée" else "Sous-titres des films et séries",
            subtitle = "Utilisé quand la vidéo le propose. Le choix fait pendant une série est gardé pour ses épisodes.",
            options = choices.mapIndexed { index, code ->
                val label = if (isAudio) PlaybackLanguages.audioLabel(code) else PlaybackLanguages.subtitleLabel(code)
                DialogOption((if (index == current) "● " else "○ ") + label) {
                    if (isAudio) viewModel.setAudioLanguage(code) else viewModel.setSubtitles(code)
                }
            },
            onDismiss = { languageMenu = null },
            focusedIndex = current.coerceAtLeast(0),
        )
    }

    confirm?.let { action ->
        OptionsDialog(
            showBack = false,
            title = action.title,
            subtitle = action.detail,
            // « Annuler » en premier : c'est lui qui reçoit le focus.
            options = listOf(
                DialogOption("Annuler") {},
                DialogOption("Supprimer") {
                    when (action) {
                        ConfirmAction.FAVORITES -> viewModel.clearAllFavorites()
                        ConfirmAction.RECENTS -> viewModel.clearRecents()
                    }
                },
            ),
            onDismiss = { confirm = null },
        )
    }
}

private enum class LanguageMenu { AUDIO, SUBTITLES }

private enum class ConfirmAction(val title: String, val detail: String) {
    FAVORITES("Supprimer tous les favoris ?", "Groupes, chaînes, films et séries favoris du compte actif."),
    RECENTS("Supprimer l'historique des chaînes ?", "La ligne « Récents » de l'accueil sera vidée."),
}

@Composable
fun SettingRow(
    title: String,
    value: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth(), focusedScale = 1.02f) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) { Text(title, style = AppText.BodyStrong) }
            if (value != null) Text(value, style = AppText.Body, color = AppColors.Primary)
        }
    }
}
