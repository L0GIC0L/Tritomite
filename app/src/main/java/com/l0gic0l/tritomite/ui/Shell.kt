package com.l0gic0l.tritomite.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Hexagon
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Hexagon
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemIconPosition
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.ShortNavigationBar
import androidx.compose.material3.ShortNavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.tritomite.ui.adaptive.Fold
import com.l0gic0l.tritomite.ui.adaptive.LocalFold
import com.l0gic0l.tritomite.ui.adaptive.LocalRoom
import com.l0gic0l.tritomite.ui.adaptive.LocalScreenSettled
import com.l0gic0l.tritomite.ui.adaptive.Room
import com.l0gic0l.tritomite.ui.adaptive.rememberFold
import com.l0gic0l.tritomite.ui.adaptive.roomFor
import com.l0gic0l.tritomite.ui.components.LocalReachesBottom
import com.l0gic0l.tritomite.ui.apps.AppsScreen
import com.l0gic0l.tritomite.ui.models.ModelsScreen
import com.l0gic0l.tritomite.ui.motion.AnimationSpeed
import com.l0gic0l.tritomite.ui.settings.SettingsScreen
import com.l0gic0l.tritomite.ui.theme.LocalDark
import com.l0gic0l.tritomite.ui.theme.TritomiteTheme

/** The three places in the app. */
internal enum class Spot(val label: String, val icon: ImageVector, val chosen: ImageVector) {
    MODELS("Models", Icons.Outlined.Hexagon, Icons.Rounded.Hexagon),
    APPS("Apps", Icons.Outlined.Apps, Icons.Rounded.Apps),
    SETTINGS("Settings", Icons.Outlined.Settings, Icons.Rounded.Settings),
}

/** The whole app. */
@Composable
fun Shell(app: AppModel, fold: Fold = rememberFold()) {
    val prefs by app.prefs.collectAsStateWithLifecycle()
    SideEffect { AnimationSpeed.user = prefs.motionSpeed.factor }
    TritomiteTheme(prefs) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                CompositionLocalProvider(LocalFold provides fold, LocalRoom provides roomFor(maxWidth, maxHeight, fold)) { Frame(app) }
            }
        }
        val view = LocalView.current
        val dark = LocalDark.current
        val activity = LocalActivity.current
        LaunchedEffect(activity, dark) {
            val window = activity?.window ?: return@LaunchedEffect
            WindowCompat.getInsetsController(window, view).run { isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark }
        }
    }
}

@Composable
private fun Frame(app: AppModel) {
    val room = LocalRoom.current
    var spot by rememberSaveable { mutableStateOf(Spot.MODELS) }
    // Whoever another app has sent here wants a model.
    val asked by app.asked.collectAsStateWithLifecycle()
    LaunchedEffect(asked) { if (asked.isNotEmpty()) spot = Spot.MODELS }
    // Downloads end without a word, so somebody has to look.
    LifecycleStartEffect(app) { val looking = app.look(); onStopOrDispose { looking.cancel() } }
    BackHandler(spot != Spot.MODELS) { spot = Spot.MODELS }
    val wide = room == Room.RAIL || room == Room.PAIR || room == Room.BOOK
    // The names side by side have no room for the largest letters.
    val density = LocalDensity.current
    val barDensity = Density(density.density, density.fontScale.coerceAtMost(1.15f))
    Around(rail = wide, nav = { CompositionLocalProvider(LocalDensity provides barDensity) {
        if (wide) NavigationRail {
            Spacer(Modifier.weight(1f))
            for (s in Spot.entries) NavigationRailItem(s == spot, { spot = s }, { SpotIcon(s, s == spot) }, label = { Text(s.label, maxLines = 1) })
            Spacer(Modifier.weight(1f))
        } else ShortNavigationBar {
            val position = if (room == Room.PHONE) NavigationItemIconPosition.Top else NavigationItemIconPosition.Start
            for (s in Spot.entries) ShortNavigationBarItem(s == spot, { spot = s }, { SpotIcon(s, s == spot) }, { Text(s.label, maxLines = 1) }, iconPosition = position)
        }
    } }) {
        val taken = WindowInsets.safeDrawing.only(if (wide) WindowInsetsSides.Start else WindowInsetsSides.Bottom)
        Box(Modifier.fillMaxSize().consumeWindowInsets(taken)) {
            CompositionLocalProvider(LocalReachesBottom provides wide) {
                val kept = rememberSaveableStateHolder()
                AnimatedContent(
                    spot, Modifier.fillMaxSize(),
                    transitionSpec = { (fadeIn(tween(220, 60)) + scaleIn(tween(280, 60, LinearOutSlowInEasing), 0.96f)) togetherWith fadeOut(tween(90)) },
                    label = "spot",
                ) { s ->
                    val settled = transition.currentState == transition.targetState
                    CompositionLocalProvider(LocalScreenSettled provides settled) {
                        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                            kept.SaveableStateProvider(s.name) {
                                when (s) {
                                    Spot.MODELS -> ModelsScreen(app)
                                    Spot.APPS -> AppsScreen(app)
                                    Spot.SETTINGS -> SettingsScreen(app)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The bar along the bottom or the rail at the side, and the app in what is left. The app stays the same one when that changes. */
@Composable
private fun Around(rail: Boolean, nav: @Composable () -> Unit, content: @Composable () -> Unit) {
    Layout(listOf(content, nav), Modifier.fillMaxSize()) { (main, bar), room ->
        val b = bar.first().measure(room.copy(minWidth = 0, minHeight = 0))
        val left = if (rail) b.width else 0
        val m = main.first().measure(Constraints.fixed(room.maxWidth - left, room.maxHeight - if (rail) 0 else b.height))
        layout(room.maxWidth, room.maxHeight) {
            m.place(left, 0)
            b.place(0, if (rail) 0 else room.maxHeight - b.height)
        }
    }
}

/** An icon that does a small turn, or a hop, when it is chosen. */
@Composable
private fun SpotIcon(spot: Spot, chosen: Boolean) {
    val at by animateFloatAsState(if (chosen) 1f else 0f, MaterialTheme.motionScheme.slowSpatialSpec(), label = "spot")
    Icon(if (chosen) spot.chosen else spot.icon, null, Modifier.graphicsLayer {
        when (spot) {
            Spot.MODELS -> rotationZ = 120 * at
            Spot.SETTINGS -> rotationZ = 90 * at
            else -> translationY = -8.dp.toPx() * at * (1 - at) * 4
        }
    })
}
