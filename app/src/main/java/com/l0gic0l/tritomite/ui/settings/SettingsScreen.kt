@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.tritomite.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Hexagon
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FormatPaint
import androidx.compose.material.icons.rounded.Hearing
import androidx.compose.material.icons.rounded.Interests
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MotionPhotosOff
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.tritomite.data.Backdrop
import com.l0gic0l.tritomite.data.Contrast
import com.l0gic0l.tritomite.data.Corners
import com.l0gic0l.tritomite.data.IconShape
import com.l0gic0l.tritomite.data.MotionSpeed
import com.l0gic0l.tritomite.data.MotionStyle
import com.l0gic0l.tritomite.data.PaletteStyle
import com.l0gic0l.tritomite.data.ThemeMode
import com.l0gic0l.tritomite.data.UiPrefs
import com.l0gic0l.tritomite.ui.AppModel
import com.l0gic0l.tritomite.ui.components.PageColumn
import com.l0gic0l.tritomite.ui.components.PageScaffold
import com.l0gic0l.tritomite.ui.expressive.SectionTitle
import com.l0gic0l.tritomite.ui.expressive.rememberMorphingShape
import com.l0gic0l.tritomite.ui.expressive.stackShape
import com.l0gic0l.tritomite.ui.motion.decorativeMotion
import com.l0gic0l.tritomite.ui.theme.tint
import kotlinx.coroutines.delay

@Composable
fun SettingsScreen(app: AppModel) {
    val p by app.prefs.collectAsStateWithLifecycle()
    fun set(next: UiPrefs) = app.change { next }
    val links = LocalUriHandler.current
    PageScaffold("Settings", null) { page ->
        PageColumn(page) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                LivingMark(72.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Tritomite", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("One copy of each model, for all of your apps. Everything runs on this phone.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Section(
                "Writing", -40f,
                { SwitchRow("Use the graphics chip", "Can be faster, but the first start may take minutes. Where it fails, the processor takes over.", Icons.Rounded.Memory, p.gpu) { set(p.copy(gpu = it)) } },
            )
            Section(
                "Downloads", 200f,
                { SwitchRow("Only on Wi-Fi", "Models are large. On mobile data they wait, and you can still let one through.", Icons.Rounded.Wifi, p.wifiOnly) { set(p.copy(wifiOnly = it)) } },
            )
            Section(
                "Color", 0f,
                { ChoiceRow("Theme", null, Icons.Rounded.Brightness6, ThemeMode.entries.map { it.label }, p.theme.ordinal, listOf(Icons.Rounded.Brightness6, Icons.Rounded.LightMode, Icons.Rounded.DarkMode)) { set(p.copy(theme = ThemeMode.entries[it])) } },
                { SwitchRow("Dynamic color", "Use the colors of your wallpaper, from Android 12", Icons.Rounded.Wallpaper, p.dynamicColor) { set(p.copy(dynamicColor = it)) } },
                { AccentRow(p.accent, p.customHue, !p.dynamicColor, { set(p.copy(accent = it)) }) { set(p.copy(customHue = it)) } },
                { ChoiceRow("Palette", null, Icons.Rounded.FormatPaint, PaletteStyle.entries.map { it.label }, p.palette.ordinal) { set(p.copy(palette = PaletteStyle.entries[it])) } },
                { SwitchRow("Colors by kind", "Writing and listening each in a color of its own", Icons.Rounded.Palette, p.partColors) { set(p.copy(partColors = it)) } },
                { ChoiceRow("Contrast", null, Icons.Rounded.Contrast, Contrast.entries.map { it.label }, p.contrast.ordinal) { set(p.copy(contrast = Contrast.entries[it])) } },
                { SwitchRow("Pure black", "In the dark theme", Icons.Rounded.DarkMode, p.pureBlack) { set(p.copy(pureBlack = it)) } },
            )
            Section(
                "Shape and motion", 60f,
                { ChoiceRow("Corners", null, Icons.Rounded.RoundedCorner, Corners.entries.map { it.label }, p.corners.ordinal) { set(p.copy(corners = Corners.entries[it])) } },
                { ChoiceRow("Icon shapes", null, Icons.Rounded.Interests, IconShape.entries.map { it.label }, p.iconShape.ordinal) { set(p.copy(iconShape = IconShape.entries[it])) } },
                { ChoiceRow("Background", null, Icons.Rounded.AutoAwesome, Backdrop.entries.map { it.label }, p.backdrop.ordinal) { set(p.copy(backdrop = Backdrop.entries[it])) } },
                { ChoiceRow("Motion", null, Icons.Rounded.Animation, MotionStyle.entries.map { it.label }, p.motion.ordinal) { set(p.copy(motion = MotionStyle.entries[it])) } },
                { ChoiceRow("Speed of animations", null, Icons.Rounded.Speed, MotionSpeed.entries.map { it.label }, p.motionSpeed.ordinal) { set(p.copy(motionSpeed = MotionSpeed.entries[it])) } },
                { SwitchRow("Reduce motion", "Decoration holds still", Icons.Rounded.MotionPhotosOff, p.reduceMotion) { set(p.copy(reduceMotion = it)) } },
            )
            Section("About", 110f, *about.map<Triple<String, String, String>, @Composable () -> Unit> { (name, what, link) ->
                { ActionRow(name, what, Icons.AutoMirrored.Rounded.MenuBook) { runCatching { links.openUri(link) } } }
            }.toTypedArray())
        }
    }
}

private val about = listOf(
    Triple("Tritomite ${com.l0gic0l.tritomite.BuildConfig.VERSION_NAME}", "Source code, MIT", "https://github.com/L0GIC0L/Tritomite"),
    Triple("Gemma by Google", "Writes. Apache 2.0", "https://ai.google.dev/gemma"),
    Triple("LiteRT-LM by Google", "Runs the models that write. Apache 2.0", "https://github.com/google-ai-edge/LiteRT-LM"),
    Triple("sherpa-onnx", "Runs the models that listen, and publishes them. Apache 2.0", "https://github.com/k2-fsa/sherpa-onnx"),
    Triple("Speech models by NVIDIA", "Parakeet, CC BY 4.0", "https://huggingface.co/nvidia/parakeet-tdt-0.6b-v3"),
)

@Composable
private fun Section(title: String, turn: Float, vararg rows: @Composable () -> Unit) {
    CompositionLocalProvider(LocalPageColours provides tint(turn)) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            SectionTitle(title, Modifier.padding(bottom = 6.dp))
            rows.forEachIndexed { i, row -> Surface(Modifier.fillMaxWidth(), shape = stackShape(i, rows.size), color = MaterialTheme.colorScheme.surfaceContainer) { row() } }
        }
    }
}

private val markShapes = listOf(
    MaterialShapes.Cookie9Sided, MaterialShapes.Clover4Leaf, MaterialShapes.Sunny, MaterialShapes.Cookie6Sided,
    MaterialShapes.Flower, MaterialShapes.SoftBurst, MaterialShapes.Cookie4Sided,
)
private val markIcons = listOf(Icons.Rounded.Hexagon, Icons.Rounded.EditNote, Icons.Rounded.Hearing, Icons.Rounded.AutoAwesome, Icons.Rounded.RecordVoiceOver)

/**
 * The app's mark: a shape that turns into another one every few seconds, carrying a new symbol each time.
 * A tap moves it on. It is only decoration, so TalkBack passes over it.
 */
@Composable
private fun LivingMark(size: Dp) {
    val scheme = MaterialTheme.colorScheme
    val moving = decorativeMotion()
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(moving) {
        while (moving) {
            delay(3200)
            step++
        }
    }
    val pop = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    Box(
        Modifier.size(size).clearAndSetSemantics {}.background(scheme.primary, rememberMorphingShape(markShapes[step % markShapes.size], turn = 90f))
            .clickable(interactionSource = null, indication = null) { step++ },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(step, transitionSpec = { (scaleIn(pop, 0.2f) + fadeIn()) togetherWith (scaleOut(pop, 0.2f) + fadeOut()) }, label = "mark") {
            Icon(markIcons[it % markIcons.size], null, Modifier.size(size * 0.5f), tint = scheme.onPrimary)
        }
    }
}
