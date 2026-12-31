package com.l0gic0l.tritomite.data

import java.io.File
import java.io.IOException
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

/** How colorful the theme is. It works on the accent colors and on wallpaper colors alike. */
enum class PaletteStyle(val label: String) { SOFT("Soft"), VIBRANT("Vibrant"), PLAYFUL("Playful"), MONO("Mono") }

/** How far text and outlines stand out from what is behind them. */
enum class Contrast(val label: String, val amount: Float) { NORMAL("Normal", 0f), MEDIUM("Medium", 0.5f), HIGH("High", 1f) }

/** Rounding of cards and buttons relative to the default. */
enum class Corners(val label: String, val factor: Float) { SHARP("Sharp", 0.25f), SOFT("Soft", 0.6f), ROUND("Round", 1f), EXTRA("Extra", 1.35f) }

/** Outline of the icons. */
enum class IconShape(val label: String) { MIXED("Mixed"), COOKIE("Cookie"), CIRCLE("Circle"), SQUARE("Square") }

/** Material's two motion schemes: one overshoots and settles, the other glides to a stop. */
enum class MotionStyle(val label: String) { BOUNCY("Bouncy"), SMOOTH("Smooth") }

/** Length of every animation relative to the default. */
enum class MotionSpeed(val label: String, val factor: Float) { SLOW("Slow", 1.7f), NORMAL("Normal", 1f), FAST("Fast", 0.6f) }

/** What moves behind the page. */
enum class Backdrop(val label: String) { SHAPES("Shapes"), WAVES("Waves"), GLOW("Glow"), NONE("None") }

/** Accent colors, as turns of the built-in palette round the color wheel. Amber, the color of the mineral, is the app's own. */
enum class AccentColor(val label: String, val hueShift: Float) {
    AMBER("Amber", -176f), MOSS("Moss", -110f), ROSE("Rose", 118f), PURPLE("Purple", 50f), BLUE("Blue", 0f), CUSTOM("Custom", 0f),
}

@Serializable
data class UiPrefs(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** Black backgrounds in the dark theme. */
    val pureBlack: Boolean = false,
    val accent: AccentColor = AccentColor.AMBER,
    /** Degrees the palette is turned by when [accent] is CUSTOM. */
    val customHue: Float = 0f,
    val palette: PaletteStyle = PaletteStyle.VIBRANT,
    val contrast: Contrast = Contrast.NORMAL,
    val corners: Corners = Corners.ROUND,
    val iconShape: IconShape = IconShape.MIXED,
    /** Each kind of model in a color of its own. */
    val partColors: Boolean = true,
    val motion: MotionStyle = MotionStyle.BOUNCY,
    val motionSpeed: MotionSpeed = MotionSpeed.NORMAL,
    val backdrop: Backdrop = Backdrop.SHAPES,
    val reduceMotion: Boolean = false,

    /** The part that writes, by its id. Any other that is there stands in for it. */
    val writer: String = "",
    /** Loads the writing model onto the graphics chip. */
    val gpu: Boolean = false,
    /** Models wait for a network that costs nothing. */
    val wifiOnly: Boolean = true,
) {
    val accentHue get() = if (accent == AccentColor.CUSTOM) customHue else accent.hueShift
}

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

/** Keeps a small thing in a file as JSON. What cannot be read any more begins anew. */
class Kept<T>(private val file: File, private val kind: KSerializer<T>, private val fresh: T) {
    fun load(): T = try { if (file.exists()) json.decodeFromString(kind, file.readText()) else fresh } catch (_: SerializationException) { fresh } catch (_: IOException) { fresh }

    @Synchronized fun save(value: T) {
        val draft = File(file.path + ".new")
        try { draft.writeText(json.encodeToString(kind, value)); draft.renameTo(file) } catch (_: IOException) { /* A full phone. The next change tries again. */ }
    }
}
