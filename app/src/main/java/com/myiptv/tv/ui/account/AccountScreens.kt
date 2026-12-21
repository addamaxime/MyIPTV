@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Refresh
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
import com.myiptv.tv.data.importer.RefreshState
import com.myiptv.tv.data.repository.AccountRepository
import com.myiptv.tv.domain.model.Account
import com.myiptv.tv.domain.model.AccountType
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.AppIcon
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.OptionsButton
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.ProgressBar
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.ScreenHeader
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Écran « Compte » : statut, date d'expiration, connexions, volumes importés. */
@Composable
fun AccountInfoScreen(onBack: () -> Unit, viewModel: AccountsViewModel = hiltViewModel()) {
    val account by viewModel.active.collectAsStateWithLifecycle()
    val counts by viewModel.counts.collectAsStateWithLifecycle()
    val refresh by viewModel.refreshState.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val firstRequester = remember { FocusRequester() }

    ScreenColumn {
        ScreenHeader("Compte", onBack)
        Spacer(Modifier.height(20.dp))
        val a = account
        if (a == null) {
            Text("Aucun compte actif.", style = AppText.Body)
            return@ScreenColumn
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            InfoLine("Nom", a.name)
            InfoLine("Type", if (a.type == AccountType.XTREAM) "Xtream Codes" else "Playlist M3U")
            InfoLine("Serveur", a.serverUrl.ifEmpty { "—" })
            if (a.type == AccountType.XTREAM) {
                InfoLine("Statut", a.status?.let { AccountRepository.statusLabel(it) } ?: "inconnu")
                InfoLine("Expiration", a.expDate?.let { AccountRepository.formatDate(it) } ?: "Aucune (illimité)")
                InfoLine("Connexions max.", a.maxConnections?.toString() ?: "—")
                InfoLine("Connexions actives", a.activeConnections?.toString() ?: "—")
            }
            InfoLine("Chaînes / films / séries", "${counts.live} / ${counts.vod} / ${counts.series}")
            InfoLine("Dernier rafraîchissement", if (a.lastRefreshAt > 0) formatDateTime(a.lastRefreshAt) else "jamais")
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (a.type == AccountType.XTREAM) {
                ActionButton(
                    "Actualiser les infos",
                    onClick = viewModel::refreshStatus,
                    icon = Icons.Filled.Refresh,
                    modifier = Modifier.focusRequester(firstRequester),
                )
            }
            ActionButton(
                "Recharger la playlist",
                onClick = viewModel::refreshPlaylist,
                modifier = if (a.type == AccountType.M3U) Modifier.focusRequester(firstRequester) else Modifier,
            )
        }
        Spacer(Modifier.height(16.dp))
        message?.let { Text(it, style = AppText.Body, color = AppColors.OnSurfaceDim) }
        RefreshStatusLine(refresh)
    }
    LaunchedEffect(account != null) { firstRequester.requestFocusWithRetry() }
}

/** Écran « Comptes » : plusieurs comptes possibles, un seul actif. */
@Composable
fun AccountsScreen(onBack: () -> Unit, onAddAccount: () -> Unit, viewModel: AccountsViewModel = hiltViewModel()) {
    val accounts by viewModel.allAccounts.collectAsStateWithLifecycle()
    var menuFor by remember { mutableStateOf<Account?>(null) }
    var confirmDelete by remember { mutableStateOf<Account?>(null) }
    val addRequester = remember { FocusRequester() }

    ScreenColumn {
        ScreenHeader("Comptes", onBack)
        Text("OK : activer · ▶ puis ⋮ : options", style = AppText.Caption)
        Spacer(Modifier.height(16.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
            item(key = "add") {
                ActionButton("Ajouter un compte", onClick = onAddAccount, icon = Icons.Filled.Add, primary = true, modifier = Modifier.focusRequester(addRequester))
            }
            items(accounts, key = { it.id }) { account ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                FocusSurface(
                    onClick = { viewModel.activate(account) },
                    onLongClick = { menuFor = account },
                    onMenu = { menuFor = account },
                    modifier = Modifier.weight(1f),
                    focusedScale = 1.02f,
                ) {
                    Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (account.isActive) {
                            AppIcon(Icons.Filled.CheckCircle, tint = AppColors.Success)
                        } else {
                            Spacer(Modifier.width(24.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(account.name, style = AppText.BodyStrong)
                            Text(
                                (if (account.type == AccountType.XTREAM) "Xtream" else "M3U") +
                                    (account.expDate?.let { " · expire le ${AccountRepository.formatDate(it)}" } ?: ""),
                                style = AppText.Caption,
                            )
                        }
                        if (account.isActive) Text("Actif", style = AppText.Caption, color = AppColors.Success)
                    }
                }
                OptionsButton(onClick = { menuFor = account })
                }
            }
        }
    }
    LaunchedEffect(Unit) { addRequester.requestFocusWithRetry() }

    menuFor?.let { account ->
        OptionsDialog(
            title = account.name,
            options = listOf(
                DialogOption("Activer ce compte") { viewModel.activate(account) },
                DialogOption("Supprimer ce compte") { confirmDelete = account },
            ),
            onDismiss = { menuFor = null },
        )
    }
    confirmDelete?.let { account ->
        OptionsDialog(
            showBack = false,
            title = "Supprimer « ${account.name} » ?",
            subtitle = "Les préférences, favoris et l'historique de ce compte seront effacés.",
            options = listOf(
                DialogOption("Annuler") {},
                DialogOption("Supprimer définitivement") { viewModel.delete(account) },
            ),
            onDismiss = { confirmDelete = null },
        )
    }
}

@Composable
fun RefreshStatusLine(state: RefreshState) {
    when (state) {
        is RefreshState.Running -> Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Rafraîchissement : ${state.step}${if (state.count > 0) " (${state.count})" else ""}", style = AppText.Caption)
            ProgressBar(state.fraction, Modifier.width(420.dp))
        }
        is RefreshState.Failed -> Text("Échec du rafraîchissement : ${state.message}", style = AppText.Caption, color = AppColors.Error, modifier = Modifier.padding(top = 12.dp))
        is RefreshState.Done -> Text("Rafraîchi : ${state.count} éléments", style = AppText.Caption, color = AppColors.Success, modifier = Modifier.padding(top = 12.dp))
        RefreshState.Idle -> Unit
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row {
        Text(label, style = AppText.Body, color = AppColors.OnSurfaceDim, modifier = Modifier.width(320.dp))
        Text(value, style = AppText.BodyStrong)
    }
}

private fun formatDateTime(ms: Long): String = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.FRANCE).format(Date(ms))
