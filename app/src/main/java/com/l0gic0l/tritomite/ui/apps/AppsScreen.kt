package com.l0gic0l.tritomite.ui.apps

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.text.format.DateUtils
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.tritomite.ui.AppModel
import com.l0gic0l.tritomite.ui.components.PageColumn
import com.l0gic0l.tritomite.ui.components.PageScaffold
import com.l0gic0l.tritomite.ui.expressive.Badge
import com.l0gic0l.tritomite.ui.expressive.ShapeBadge
import com.l0gic0l.tritomite.ui.expressive.Stack
import com.l0gic0l.tritomite.ui.expressive.arriving
import com.l0gic0l.tritomite.ui.theme.corner
import com.l0gic0l.tritomite.ui.theme.tint
import com.l0gic0l.tritomite.store.Trade
import com.l0gic0l.tritomite.work.Guest
import com.l0gic0l.tritomite.work.Task

/** The apps that have used a model. */
@Composable
fun AppsScreen(app: AppModel) {
    val guests by app.guests.collectAsStateWithLifecycle()
    val tasks by app.tasks.collectAsStateWithLifecycle()
    PageScaffold("Apps", null, subtitle = if (guests.isEmpty()) null else "Who has used the models") { page ->
        PageColumn(page) {
            if (tasks.isNotEmpty()) Stack(tasks.sortedByDescending { it.going }) { t, shape -> Surface(Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.secondaryContainer) { TaskRow(t) { app.stop(t) } } }
            if (guests.isEmpty()) Card(Badge.FLOWER, Icons.Rounded.Apps, "Nobody yet", "Apps show up here once they have used a model.", 0)
            else Stack(guests) { g, shape -> Surface(Modifier.fillMaxWidth(), shape = shape, color = MaterialTheme.colorScheme.surfaceContainer) { GuestRow(g) } }
            Card(Badge.GEM, Icons.Rounded.Lock, "Only your own apps", "Tritomite works for apps with its own signature and turns all others away. It keeps no questions, answers or sounds.", 1)
        }
    }
}

@Composable
private fun Card(badge: Badge, icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, text: String, index: Int) {
    val c = tint(110f)
    Surface(Modifier.fillMaxWidth().arriving(index), shape = corner(28.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(icon, badge, c.container, c.onContainer, size = 52.dp)
            Column(Modifier.padding(start = 14.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private class Face(val name: String, val icon: Drawable?)

/** How the app calls itself, or its address once it is gone. */
private fun face(context: Context, app: String): Face = try {
    val pm = context.packageManager
    pm.getApplicationInfo(app, 0).let { Face(pm.getApplicationLabel(it).toString(), pm.getApplicationIcon(it)) }
} catch (_: PackageManager.NameNotFoundException) { Face(app.substringAfterLast('.').replaceFirstChar(Char::uppercase), null) }

@Composable
private fun Picture(face: Face) {
    val c = tint(0f)
    if (face.icon != null) Image(remember(face) { face.icon.toBitmap(144, 144).asImageBitmap() }, null, Modifier.size(44.dp)) else ShapeBadge(Icons.Rounded.Apps, Badge.COOKIE, c.container, c.onContainer, size = 44.dp)
}

/** A job that goes on or waits, with a way to end it. */
@Composable
private fun TaskRow(t: Task, onStop: () -> Unit) {
    val context = LocalContext.current
    val face = remember(t.app) { face(context, t.app) }
    Row(Modifier.padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(face)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(face.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val what = when (t.trade) { Trade.WRITING -> if (t.going) "The model writes for it" else "Waits for the model that writes"; Trade.LISTENING -> if (t.going) "A model listens for it" else "Waits for a model that listens"; null -> "Hands over a model" }
            Text(what, style = MaterialTheme.typography.bodyMedium)
        }
        if (t.going) LoadingIndicator(Modifier.size(36.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
        IconButton(onStop) { Icon(Icons.Rounded.Stop, "Stop the job of ${face.name}") }
    }
}

@Composable
private fun GuestRow(g: Guest) {
    val context = LocalContext.current
    val face = remember(g.app) { face(context, g.app) }
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Picture(face)
        Column(Modifier.padding(start = 14.dp)) {
            Text(face.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            val did = listOfNotNull(times(g.writing, "written"), times(g.listening, "listened")).joinToString(", ")
            val now = System.currentTimeMillis()
            val last = if (now - g.last < DateUtils.MINUTE_IN_MILLIS) "just now" else DateUtils.getRelativeTimeSpanString(g.last, now, DateUtils.MINUTE_IN_MILLIS)
            Text("Has $did, last $last", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun times(n: Int, what: String): String? = when (n) { 0 -> null; 1 -> "$what once"; else -> "$what $n times" }
