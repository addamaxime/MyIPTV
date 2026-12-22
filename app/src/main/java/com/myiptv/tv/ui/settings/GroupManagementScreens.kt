@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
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
import com.myiptv.tv.domain.model.ContentType
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.AppIcon
import com.myiptv.tv.ui.components.DialogOption
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.OptionsDialog
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.ScreenHeader
import com.myiptv.tv.ui.components.SectionTitle
import com.myiptv.tv.ui.components.TextInputDialog
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText

fun typeLabel(type: ContentType) = when (type) {
    ContentType.LIVE -> "TV en direct"
    ContentType.VOD -> "Films"
    ContentType.SERIES -> "Séries"
}

/** Groupes masqués : OK pour réafficher (ou supprimer la règle qui les masque). */
@Composable
fun HiddenGroupsScreen(onBack: () -> Unit, onOpenRules: () -> Unit, viewModel: GroupManagementViewModel = hiltViewModel()) {
    val hidden by viewModel.hiddenGroups.collectAsStateWithLifecycle()
    var ruleInfo by remember { mutableStateOf<HiddenGroupUi?>(null) }
    val firstRequester = remember { FocusRequester() }

    ScreenColumn {
        ScreenHeader("Groupes masqués", onBack)
        Text("OK : réafficher le groupe", style = AppText.Caption, modifier = Modifier.padding(bottom = 12.dp))
        if (hidden.isEmpty()) {
            EmptyState("Aucun groupe masqué.")
            ActionButton("Règles de masquage par mot-clé", onClick = onOpenRules, modifier = Modifier.focusRequester(firstRequester))
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                items(hidden, key = { it.category.id }) { entry ->
                    val index = hidden.indexOf(entry)
                    FocusSurface(
                        onClick = { if (entry.rule == null) viewModel.unhide(entry.category) else ruleInfo = entry },
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (index == 0) Modifier.focusRequester(firstRequester) else Modifier),
                        focusedScale = 1.02f,
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(entry.category.displayName, style = AppText.BodyStrong)
                                Text(
                                    typeLabel(entry.category.type) +
                                        (entry.rule?.let { " · masqué par la règle « $it »" } ?: " · masqué manuellement"),
                                    style = AppText.Caption,
                                )
                            }
                            Text(if (entry.rule == null) "Réafficher" else "Règle", style = AppText.Caption, color = AppColors.Primary)
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(hidden.isEmpty()) { firstRequester.requestFocusWithRetry() }

    ruleInfo?.let { entry ->
        OptionsDialog(
            title = entry.category.displayName,
            subtitle = "Ce groupe est masqué par la règle « ${entry.rule} ».",
            options = listOf(
                DialogOption("Gérer les règles") { onOpenRules() },
                DialogOption("Fermer") {},
            ),
            onDismiss = { ruleInfo = null },
        )
    }
}

/** Règles « masquer tous les groupes dont le nom contient … ». */
@Composable
fun HideRulesScreen(onBack: () -> Unit, viewModel: GroupManagementViewModel = hiltViewModel()) {
    val rules by viewModel.rules.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    val addRequester = remember { FocusRequester() }
    val suggestions = listOf("XXX", "ADULT", "|AR|", "VOD", "4K")

    ScreenColumn {
        ScreenHeader("Règles de masquage", onBack)
        Text(
            "Masque tous les groupes dont le nom contient le mot-clé (sans tenir compte des majuscules ni des accents).",
            style = AppText.Caption,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton("Ajouter une règle", onClick = { adding = true }, icon = Icons.Filled.Add, primary = true, modifier = Modifier.focusRequester(addRequester))
            suggestions.filter { s -> rules.none { it.keyword.equals(s, ignoreCase = true) } }.forEach { s ->
                ActionButton("+ $s", onClick = { viewModel.addRule(s) })
            }
        }
        SectionTitle("Règles actives")
        if (rules.isEmpty()) EmptyState("Aucune règle.")
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
            items(rules, key = { it.id }) { rule ->
                FocusSurface(onClick = { viewModel.deleteRule(rule) }, modifier = Modifier.fillMaxWidth(), focusedScale = 1.02f) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Le nom contient « ${rule.keyword} »", style = AppText.BodyStrong, modifier = Modifier.weight(1f))
                        AppIcon(Icons.Filled.Delete, tint = AppColors.Error)
                        Text("  Supprimer", style = AppText.Caption, color = AppColors.Error)
                    }
                }
            }
        }
    }
    LaunchedEffect(Unit) { addRequester.requestFocusWithRetry() }

    if (adding) {
        TextInputDialog(
            title = "Masquer les groupes dont le nom contient…",
            initialValue = "",
            confirmLabel = "Ajouter",
            placeholder = "ex. XXX",
            onConfirm = { viewModel.addRule(it) },
            onDismiss = { adding = false },
        )
    }
}

/** Ordre des groupes favoris (monter / descendre). */
@Composable
fun FavoriteOrderScreen(onBack: () -> Unit, viewModel: GroupManagementViewModel = hiltViewModel()) {
    val sections by viewModel.favoriteSections.collectAsStateWithLifecycle()
    val firstRequester = remember { FocusRequester() }

    ScreenColumn {
        ScreenHeader("Ordre des groupes favoris", onBack)
        Text("Les favoris apparaissent en haut de la liste des groupes, dans cet ordre.", style = AppText.Caption)
        if (sections.isEmpty()) {
            EmptyState("Aucun groupe favori. Sur un groupe : ▶ puis ⋮ → « Ajouter aux favoris ».")
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
            sections.forEachIndexed { sectionIndex, section ->
                item(key = "title-${section.type}") { SectionTitle(typeLabel(section.type)) }
                items(section.groups, key = { it.id }) { category ->
                    val position = section.groups.indexOf(category)
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text("${position + 1}.", style = AppText.Caption)
                        Text(category.displayName, style = AppText.BodyStrong, modifier = Modifier.weight(1f))
                        FocusSurface(
                            onClick = { viewModel.move(category, up = true) },
                            modifier = if (sectionIndex == 0 && position == 0) Modifier.focusRequester(firstRequester) else Modifier,
                        ) {
                            AppIcon(Icons.Filled.KeyboardArrowUp, modifier = Modifier.padding(10.dp))
                        }
                        FocusSurface(onClick = { viewModel.move(category, up = false) }) {
                            AppIcon(Icons.Filled.KeyboardArrowDown, modifier = Modifier.padding(10.dp))
                        }
                        FocusSurface(onClick = { viewModel.removeFavorite(category) }) {
                            Text("Retirer", style = AppText.Caption, modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp))
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(sections.isNotEmpty()) { if (sections.isNotEmpty()) firstRequester.requestFocusWithRetry() }
}
