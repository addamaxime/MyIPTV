@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.myiptv.tv.ui.catchup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import com.myiptv.tv.domain.model.CatchupProgram
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.components.ActionButton
import com.myiptv.tv.ui.components.EmptyState
import com.myiptv.tv.ui.components.FocusSurface
import com.myiptv.tv.ui.components.LoadingIndicator
import com.myiptv.tv.ui.components.ScreenColumn
import com.myiptv.tv.ui.components.ScreenHeader
import com.myiptv.tv.ui.components.SectionTitle
import com.myiptv.tv.ui.components.requestFocusWithRetry
import com.myiptv.tv.ui.theme.AppColors
import com.myiptv.tv.ui.theme.AppText
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Replay : programmes passés de la chaîne, regroupés par jour (le plus récent en haut). */
@Composable
fun CatchupScreen(
    onBack: () -> Unit,
    onPlay: (StreamItem, CatchupProgram) -> Unit,
    viewModel: CatchupViewModel = hiltViewModel(),
) {
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val firstRequester = remember { FocusRequester() }
    val byDay = remember(ui.programs) { ui.programs.groupBy { dayLabel(it.startMs) } }

    LaunchedEffect(ui.programs.isNotEmpty(), ui.error) {
        if (ui.programs.isNotEmpty() || ui.error != null) firstRequester.requestFocusWithRetry()
    }

    ScreenColumn {
        ScreenHeader("Revoir", onBack)
        Text(ui.channel?.name ?: "", style = AppText.Title, color = AppColors.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)

        val channel = ui.channel
        when {
            ui.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
            ui.error != null -> Column(Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(ui.error ?: "", style = AppText.Body, color = AppColors.Error)
                ActionButton("Réessayer", onClick = viewModel::load, primary = true, modifier = Modifier.focusRequester(firstRequester))
            }
            ui.programs.isEmpty() || channel == null ->
                EmptyState("Aucun programme disponible en replay pour cette chaîne.")
            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 8.dp, horizontal = 4.dp),
            ) {
                // Programmes triés du plus récent au plus ancien : le premier reçoit le focus.
                val firstStart = ui.programs.first().startMs
                byDay.forEach { (day, programs) ->
                    item(key = "day-$day") { SectionTitle(day) }
                    items(programs, key = { "p-${it.startMs}" }) { program ->
                        ProgramRow(
                            program = program,
                            onClick = { onPlay(channel, program) },
                            modifier = if (program.startMs == firstStart) Modifier.focusRequester(firstRequester) else Modifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgramRow(program: CatchupProgram, onClick: () -> Unit, modifier: Modifier = Modifier) {
    FocusSurface(onClick = onClick, modifier = modifier.fillMaxWidth(), focusedScale = 1.02f) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("${formatTime(program.startMs)} – ${formatTime(program.endMs)}", style = AppText.Caption, modifier = Modifier.width(150.dp))
            Column(Modifier.weight(1f)) {
                Text(program.title, style = AppText.BodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
                program.description?.let { Text(it, style = AppText.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            Text("${program.durationMinutes} min", style = AppText.Caption)
        }
    }
}

private fun formatTime(ms: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(ms))

private fun dayLabel(ms: Long): String {
    val day = Calendar.getInstance().apply { timeInMillis = ms }
    val today = Calendar.getInstance()
    val yesterday = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    fun Calendar.sameDay(other: Calendar) =
        get(Calendar.YEAR) == other.get(Calendar.YEAR) && get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)
    return when {
        day.sameDay(today) -> "Aujourd'hui"
        day.sameDay(yesterday) -> "Hier"
        else -> SimpleDateFormat("EEEE d MMMM", Locale.FRANCE).format(Date(ms)).replaceFirstChar { it.uppercase() }
    }
}
