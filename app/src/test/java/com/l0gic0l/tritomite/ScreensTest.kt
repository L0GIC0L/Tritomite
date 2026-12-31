package com.l0gic0l.tritomite

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.data.ThemeMode
import com.l0gic0l.tritomite.data.UiPrefs
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.store.Status
import com.l0gic0l.tritomite.store.Trade
import com.l0gic0l.tritomite.ui.AppModel
import com.l0gic0l.tritomite.ui.Shell
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = TestApp::class, qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
    private val app get() = compose.activity.application as TestApp
    private lateinit var model: AppModel

    private fun start(dark: Boolean = false, vararg parts: Part) {
        parts.forEach { app.put(it, if (it.trade == Trade.WRITING) it.bytes else 40_000_000) }
        app.change { UiPrefs(dynamicColor = false, reduceMotion = true, theme = if (dark) ThemeMode.DARK else ThemeMode.LIGHT) }
        model = AppModel(app)
        compose.setContent { Shell(model) }
        compose.waitForIdle()
    }
    private fun shot(name: String) { compose.waitForIdle(); compose.onRoot().captureRoboImage("src/test/screenshots/$name.png") }
    private fun tab(name: String) = compose.onNodeWithText(name).performClick()

    @Test fun empty() { start(); compose.onNodeWithText("Download 2.6 GB").assertExists(); shot("models_empty") }

    @Test fun full() {
        start(false, Part.TEXT, Part.SPEECH)
        compose.onNodeWithText("In use, 2.6 GB").assertExists()
        shot("models")
        compose.onNode(hasScrollAction()).performScrollToNode(hasText("Try it out"))
        compose.onNodeWithText("Ask something").performTextInput("Good evening")
        compose.onNodeWithText("Good evening").performImeAction()
        compose.waitUntil(5_000) { model.trial.value?.going == false }
        shot("models_tried")
        compose.onNodeWithText("Free memory").performClick()
        compose.waitUntil(5_000) { app.parrot.closed == 1 }
        compose.onNodeWithContentDescription("Delete Gemma 4 E2B").performClick()
        compose.onNodeWithText("Delete Gemma 4 E2B?").assertExists()
    }

    @Test fun larger() {
        start(false, Part.TEXT, Part.TEXT_LARGE)
        compose.onNodeWithText("Use this one").assertExists()
        shot("models_larger")
        compose.onNodeWithText("Use this one").performClick()
        compose.waitUntil(5_000) { model.writing() == Part.TEXT }
    }

    /** Kowalski sends somebody here for all it can use. */
    @Test fun asked() {
        start(true, Part.SPEECH)
        compose.runOnUiThread { model.ask(listOf(Jobs.PART_SPEECH, Jobs.PART_VOICES, Jobs.PART_SOUNDS, "unheard of")) }
        compose.onNodeWithText("Voice remover, Sound finder").assertExists()
        compose.onNodeWithText("Download 77 MB").assertExists()
        shot("models_asked_dark")
        compose.onNodeWithText("Download 77 MB").performClick()
        compose.waitUntil(5_000) { app.store.status.value.values.count { it is Status.Coming } == 2 }
        shot("models_coming_dark")
    }

    @Test fun apps() {
        start(); tab("Apps"); shot("apps_empty")
        app.guests.came(app.packageName, Trade.WRITING); app.guests.came("com.l0gic0l.larder", Trade.WRITING); app.guests.came("com.l0gic0l.larder", Trade.LISTENING)
        compose.onNodeWithText("Has written once, listened once, last just now", substring = true).assertExists()
        shot("apps")
    }

    @Test fun appsAtWork() {
        start(false, Part.TEXT); tab("Apps")
        val answers = List(2) { object : com.l0gic0l.tritomite.client.IAnswer.Stub() { override fun piece(text: String) {}; override fun far(done: Long, total: Long) {}; override fun done(result: android.os.Bundle?) {}; override fun failed(why: String) {} } }
        val wish = android.os.Bundle().apply { putString(Jobs.PROMPT, "wait") }
        app.desk.begin(app.packageName, Jobs.WRITE, wish, null, null, answers[0])
        compose.waitUntil(5_000) { app.desk.tasks.value.any { it.going } }
        app.desk.begin("com.l0gic0l.larder", Jobs.WRITE, wish, null, null, answers[1])
        compose.onNodeWithText("Waits for the model that writes").assertExists()
        shot("apps_at_work")
        compose.onNodeWithContentDescription("Stop the job of Larder").performClick()
        compose.waitUntil(5_000) { app.desk.tasks.value.size == 1 }
        app.desk.stop(answers[0])
        compose.waitUntil(5_000) { app.desk.tasks.value.isEmpty() }
    }

    @Test fun settings() { start(); tab("Settings"); shot("settings") }
    @Test @Config(qualifiers = "w841dp-h701dp-xhdpi") fun unfolded() { start(false, Part.TEXT, Part.SPEECH); shot("wide_models") }
    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.5f) fun smallPhoneLargeLetters() { start(false, Part.SPEECH); shot("small_large_letters") }
}
