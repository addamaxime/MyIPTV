package com.myiptv.tv.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import com.myiptv.tv.data.repository.ChannelGuide
import com.myiptv.tv.domain.model.NowNext
import com.myiptv.tv.domain.model.StreamItem
import com.myiptv.tv.ui.theme.AppText
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Texte du programme en cours (ou du suivant) d'une chaîne ; [until] et [fraction] nuls s'il n'a pas commencé. */
data class ProgramLine(val title: String, val until: String?, val fraction: Float?)

fun programLine(nowNext: NowNext?, now: Long): ProgramLine? {
    nowNext?.now?.let { return ProgramLine(it.title, "jusqu'à ${formatHour(it.endMs)}", it.progress(now)) }
    return nowNext?.next?.let { ProgramLine("Ensuite ${formatHour(it.startMs)} : ${it.title}", null, null) }
}

private fun formatHour(ms: Long): String = SimpleDateFormat("HH:mm", Locale.FRANCE).format(Date(ms))

/** Attente avant de demander le guide : une ligne qui ne fait que défiler n'envoie rien au serveur. */
private const val SETTLE_MS = 250L
private const val REFRESH_MS = 60_000L

/**
 * Programme en cours de [item], tenu à jour chaque minute tant que la ligne est affichée : les listes
 * ne composent que les lignes visibles, et tout s'arrête quand l'écran passe derrière le lecteur.
 */
@Composable
fun rememberProgramLine(item: StreamItem, guide: ChannelGuide): ProgramLine? {
    var line by remember(item.id, guide) { mutableStateOf(programLine(guide.cachedNowNext(item), System.currentTimeMillis())) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(item.id, guide, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            delay(SETTLE_MS)
            while (true) {
                val nowNext = guide.listNowNext(item)
                line = programLine(nowNext, System.currentTimeMillis())
                delay(REFRESH_MS)
            }
        }
    }
    return line
}

/** Programme en cours sous le nom d'une chaîne : titre, heure de fin ([showUntil]) et avancement. */
@Composable
fun ProgramLineView(line: ProgramLine, modifier: Modifier = Modifier, showUntil: Boolean = true) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(line.title, style = AppText.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            if (showUntil && line.until != null) Text("· ${line.until}", style = AppText.Caption, maxLines = 1, softWrap = false)
        }
        line.fraction?.let { ProgressBar(it, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(4.dp)) }
    }
}
