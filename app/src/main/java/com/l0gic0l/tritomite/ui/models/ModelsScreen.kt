@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.tritomite.ui.models

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.store.Status
import com.l0gic0l.tritomite.store.Trade
import com.l0gic0l.tritomite.store.Wait
import com.l0gic0l.tritomite.ui.AppModel
import com.l0gic0l.tritomite.ui.components.PageScaffold
import com.l0gic0l.tritomite.ui.components.barRoom
import com.l0gic0l.tritomite.ui.expressive.Badge
import com.l0gic0l.tritomite.ui.expressive.SectionTitle
import com.l0gic0l.tritomite.ui.expressive.ShapeBadge
import com.l0gic0l.tritomite.ui.expressive.arriving
import com.l0gic0l.tritomite.ui.theme.Tint
import com.l0gic0l.tritomite.ui.theme.corner
import com.l0gic0l.tritomite.ui.theme.tint

/** The turn round the color wheel that sets the two kinds of work apart. */
internal val Trade.turn: Float get() = if (this == Trade.WRITING) 0f else -60f

private val Part.icon: ImageVector
    get() = when (this) {
        Part.TEXT -> Icons.Rounded.EditNote
        Part.TEXT_LARGE -> Icons.Rounded.AutoStories
        Part.OWN_TEXT -> Icons.Rounded.FileOpen
        Part.SPEECH -> Icons.Rounded.Hearing
        Part.SPEECH_LARGE -> Icons.Rounded.Translate
        Part.VOICES -> Icons.Rounded.MicOff
        Part.PAUSES -> Icons.Rounded.RecordVoiceOver
        Part.WHO -> Icons.Rounded.Groups
        Part.SOUNDS -> Icons.Rounded.GraphicEq
    }

private val badges = listOf(Badge.COOKIE, Badge.GEM, Badge.SUNNY, Badge.CLOVER, Badge.FLOWER, Badge.PUFFY)

internal fun bytes(n: Long): String = com.l0gic0l.tritomite.store.size(n)

/** What a phone sold with 12 GB says it has: a part of it belongs to the system. */
private const val ENOUGH = 10_500_000_000

/** All models: what is here, what can come, and what is on its way. */
@Composable
fun ModelsScreen(app: AppModel) {
    val status by app.status.collectAsStateWithLifecycle()
    val asked by app.asked.collectAsStateWithLifecycle()
    val missing = asked.filter { status[it] != Status.Ready && !(it == Part.TEXT && status[Part.TEXT_LARGE] == Status.Ready) }
    val here = status.filterValues { it == Status.Ready }.keys
    val subtitle = if (here.isEmpty()) "None on this phone yet" else "${here.size} on this phone, ${bytes(here.sumOf(app::size))}, once for all apps"
    val list = rememberLazyStaggeredGridState()
    // A list stays with what it showed, and would hide what comes in above it.
    LaunchedEffect(asked) { if (missing.isNotEmpty()) list.scrollToItem(0) }
    PageScaffold("Models", null, subtitle = subtitle) { page ->
        LazyVerticalStaggeredGrid(
            StaggeredGridCells.Adaptive(320.dp), page.fillMaxSize(), list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp + barRoom),
            verticalItemSpacing = 10.dp, horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (missing.isNotEmpty()) item("asked", span = StaggeredGridItemSpan.FullLine) { AskedCard(missing, status) { app.fetch(missing) } }
            var n = 0
            for (trade in Trade.entries) {
                val parts = Part.possible.filter { it.trade == trade }
                if (parts.isEmpty()) continue
                item(trade.name, span = StaggeredGridItemSpan.FullLine) { SectionTitle(trade.label, Modifier.semantics { heading() }) }
                for (p in parts) { val at = n++; item(p.id) { PartCard(app, p, status.getValue(p), at) } }
                if (trade == Trade.WRITING && parts.any { it in here }) { val at = n++; item("trial") { TrialCard(app, at) } }
            }
        }
    }
}

/** What the app needs that has sent the person here, to get with one tap. */
@Composable
private fun AskedCard(parts: List<Part>, status: Map<Part, Status>, onGet: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val open = parts.filter { it.url != null && status[it] !is Status.Coming }
    Surface(Modifier.fillMaxWidth().animateContentSize(), shape = corner(28.dp), color = scheme.tertiaryContainer, contentColor = scheme.onTertiaryContainer) {
        Column(Modifier.padding(20.dp)) {
            Text(if (open.isEmpty()) "On its way" else "Your app needs this", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(if (open.isEmpty()) "Go back to your app once it is here." else parts.joinToString { it.label }, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyLarge)
            if (open.isNotEmpty()) Button(onGet, modifier = Modifier.padding(top = 14.dp), shapes = ButtonDefaults.shapes(), colors = ButtonDefaults.buttonColors(scheme.tertiary, scheme.onTertiary)) {
                Icon(Icons.Rounded.Download, null, Modifier.size(18.dp))
                Text("Download ${bytes(open.sumOf { it.bytes })}", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
private fun PartCard(app: AppModel, p: Part, status: Status, index: Int) {
    val c = tint(p.trade.turn)
    val scheme = MaterialTheme.colorScheme
    val prefs by app.prefs.collectAsStateWithLifecycle()
    val all by app.status.collectAsStateWithLifecycle()
    val refused by app.refused.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) app.import(it) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    val ready = status == Status.Ready
    val inUse = p.trade == Trade.WRITING && ready && remember(prefs.writer, all) { app.writing() } == p
    Surface(Modifier.fillMaxWidth().arriving(index).animateContentSize(), shape = corner(28.dp), color = scheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeBadge(p.icon, badges[index % badges.size], if (ready) c.strong else c.container, if (ready) c.onStrong else c.onContainer, size = 52.dp, active = ready)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(p.label, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (ready) Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp), tint = c.strong)
                        Text((if (inUse) "In use, " else "Ready, ") + bytes(app.size(p)), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelLarge, color = c.strong)
                    }
                }
                if (ready) IconButton({ deleting = true }) { Icon(Icons.Rounded.Delete, "Delete ${p.label}", tint = scheme.onSurfaceVariant) }
            }
            Text(if (ready && p == Part.OWN_TEXT) app.name(p) else p.about, Modifier.padding(top = 10.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            if (p == Part.TEXT_LARGE && !ready && app.memory in 1 until ENOUGH) Text("This phone has ${bytes(app.memory)} of memory. It may be too slow here, or stop.", Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.error)
            val trouble = (status as? Status.Failed)?.why ?: refused.takeIf { p == Part.OWN_TEXT }
            if (trouble != null) Text(trouble, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyMedium, color = scheme.error)
            when {
                status is Status.Coming -> Coming(status, c, { app.fetchNow(p) }) { app.stop(p) }
                ready -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (p.trade == Trade.WRITING && !inUse) FilledTonalButton({ app.use(p) }, modifier = Modifier.padding(top = 10.dp), shapes = ButtonDefaults.shapes()) { Text("Use this one") }
                    if (p == Part.OWN_TEXT) FilledTonalButton({ pick.launch(arrayOf("*/*")) }, modifier = Modifier.padding(top = 10.dp), shapes = ButtonDefaults.shapes()) { Text("Replace") }
                }
                p.url == null -> Get("Pick a file", Icons.Rounded.FileOpen, c) { pick.launch(arrayOf("*/*")) }
                else -> Get("Download ${bytes(p.bytes)}", Icons.Rounded.Download, c) { app.fetch(listOf(p)) }
            }
        }
    }
    if (deleting) AlertDialog(
        { deleting = false },
        { TextButton({ deleting = false; app.delete(p) }, shapes = ButtonDefaults.shapes()) { Text("Delete") } },
        dismissButton = { TextButton({ deleting = false }, shapes = ButtonDefaults.shapes()) { Text("Keep") } },
        title = { Text("Delete ${p.label}?") },
        text = { Text("This frees ${bytes(app.size(p))}. Apps that need it have to do without until you get it again.") },
    )
}

@Composable
private fun Get(text: String, icon: ImageVector, c: Tint, onClick: () -> Unit) = Button(onClick, modifier = Modifier.padding(top = 12.dp), shapes = ButtonDefaults.shapes(), colors = ButtonDefaults.buttonColors(c.container, c.onContainer)) {
    Icon(icon, null, Modifier.size(18.dp))
    Text(text, Modifier.padding(start = 8.dp))
}

@Composable
private fun Coming(s: Status.Coming, c: Tint, onAnyway: () -> Unit, onStop: () -> Unit) {
    if (s.wait != null) Spacer(Modifier.height(8.dp))
    else if (s.total > 0) LinearWavyProgressIndicator({ (s.done.toFloat() / s.total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 14.dp), color = c.strong, trackColor = c.container)
    else LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 14.dp), color = c.strong, trackColor = c.container)
    Row(verticalAlignment = Alignment.CenterVertically) {
        val far = s.wait?.label ?: when { s.total > 0 -> "${s.step.label}, ${bytes(s.done)} of ${bytes(s.total)}"; s.done > 0 -> "${s.step.label}, ${bytes(s.done)} so far"; else -> s.step.label }
        Text(far, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // It begins anew, so only while there is nothing to lose.
        if (s.wait == Wait.WIFI && s.done == 0L) TextButton(onAnyway, shapes = ButtonDefaults.shapes()) { Text("Use mobile data") }
        TextButton(onStop, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
    }
}

/** Asks the model something, to see that it works and how quick it is. */
@Composable
private fun TrialCard(app: AppModel, index: Int) {
    val trial by app.trial.collectAsStateWithLifecycle()
    val doing by app.doing.collectAsStateWithLifecycle()
    var question by rememberSaveable { mutableStateOf("") }
    val going = trial?.going == true
    val c = tint(Trade.WRITING.turn)
    val send = { app.tryOut(question) }
    Surface(Modifier.fillMaxWidth().arriving(index).animateContentSize(), shape = corner(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ShapeBadge(Icons.Rounded.Science, Badge.PUFFY, c.container, c.onContainer, size = 52.dp, active = going)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text("Try it out", Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        when { trial?.let { it.going && it.waits } == true && doing.writing -> "Waits for the job of an app"; doing.loading -> "Loading the model"; doing.runsOn != null -> "In memory, on the ${doing.runsOn}"; else -> "Loads with the first question" },
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (going) LoadingIndicator(Modifier.size(40.dp), color = c.strong)
                else if (doing.runsOn != null && !doing.writing) TextButton(app::letGo, shapes = ButtonDefaults.shapes()) { Text("Free memory") }
            }
            OutlinedTextField(
                question, { question = it }, Modifier.fillMaxWidth().padding(top = 12.dp), label = { Text("Ask something") }, shape = corner(20.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send), keyboardActions = KeyboardActions(onSend = { send() }), maxLines = 4,
                trailingIcon = { if (going) IconButton(app::stopTrial) { Icon(Icons.Rounded.Stop, "Stop") } else IconButton(send, enabled = question.isNotBlank()) { Icon(Icons.AutoMirrored.Rounded.Send, "Send") } },
            )
            trial?.let { t ->
                if (t.answer.isNotBlank()) Text(t.answer.trim(), Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyLarge)
                t.pace?.let { Text(it, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                if (t.trouble != null) Text(t.trouble, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
