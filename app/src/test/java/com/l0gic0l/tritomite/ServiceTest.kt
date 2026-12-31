package com.l0gic0l.tritomite

import android.content.ComponentName
import android.content.Intent
import android.content.pm.Signature
import android.os.Bundle
import android.os.Parcel
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.tritomite.client.IAnswer
import com.l0gic0l.tritomite.client.ITritomite
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.client.Tritomite
import com.l0gic0l.tritomite.client.TritomiteTrouble
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.work.TritomiteService
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** An app talks to Tritomite with the code that the apps carry, through the real door. Only the engines are not real. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class ServiceTest {
    private lateinit var app: TestApp
    private lateinit var line: Tritomite

    @Before fun open() {
        app = ApplicationProvider.getApplicationContext()
        val service = Robolectric.buildService(TritomiteService::class.java).create().get()
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(Tritomite.PACKAGE, "x"), Between(service.onBind(Intent()) as ITritomite))
        shadowOf(app).setBindServiceCallsOnServiceConnectedDirectly(true)
        // Robolectric signs nothing by itself.
        shadowOf(app.packageManager).getInternalMutablePackageInfo(app.packageName).signatures = arrayOf(Signature("0a"))
        line = Tritomite(app)
    }

    private fun <T> talk(block: suspend CoroutineScope.() -> T): T = runBlocking(Dispatchers.Default) { withTimeout(20_000, block) }
    private fun ask(prompt: String) = Bundle().apply { putString(Jobs.SYSTEM, "s"); putString(Jobs.PROMPT, prompt); putStringArray(Jobs.HISTORY, arrayOf("a", "b")); putDouble(Jobs.TEMPERATURE, 0.6); putInt(Jobs.MOST, 9) }
    private fun floats(x: FloatArray) = ByteBuffer.allocate(x.size * 4).order(ByteOrder.LITTLE_ENDIAN).also { it.asFloatBuffer().put(x) }.array()
    private suspend fun trouble(block: suspend () -> Unit): String { try { block() } catch (e: TritomiteTrouble) { return e.message!! }; fail("no trouble"); return "" }

    @Test fun tellsWhatThereIs() = talk {
        assertTrue(line.installed)
        assertFalse(line.refresh().writes)
        app.put(Part.TEXT); app.put(Part.WHO)
        val s = line.refresh()
        assertEquals(setOf("text", "who"), s.parts)
        assertEquals("Gemma 4 E2B", s.model)
        assertTrue(s.writes)
    }

    /** Apps that know nothing of the larger model still notice that there is one that writes. */
    @Test fun theLargerModelWritesForOlderApps() = talk {
        app.put(Part.TEXT_LARGE, 3_400_000_000)
        val s = line.refresh()
        assertEquals(setOf("text", "text_large"), s.parts); assertEquals("Gemma 4 E4B", s.model)
        assertEquals("hello ", line.work(Jobs.WRITE, ask("hello")).getString(Jobs.TEXT))
        app.put(Part.TEXT); assertEquals("the larger one goes first", "Gemma 4 E4B", line.refresh().model)
        app.change { copy(writer = Part.TEXT.id) }; assertEquals("Gemma 4 E2B", line.refresh().model)
        line.work(Jobs.WRITE, ask("x")); assertEquals(2, app.parrot.loads)
    }

    @Test fun writes() = talk {
        app.put(Part.TEXT)
        val pieces = StringBuffer()
        val end = line.work(Jobs.WRITE, ask("one two three"), onPiece = { pieces.append(it) })
        assertEquals("one two three ", end.getString(Jobs.TEXT))
        assertEquals("one two three ", pieces.toString())
        val w = app.parrot.wish!!
        assertEquals(listOf("a" to "b"), w.history); assertEquals(0.6, w.temperature, 0.0); assertEquals(9, w.most)
        assertEquals("CPU", line.refresh().runsOn)
        line.work(Jobs.WRITE, ask("again"))
        assertEquals("the model stays loaded", 1, app.parrot.loads)
        assertEquals(2, app.guests.all.value.single().writing)
    }

    @Test fun looksAtAPictureAndKeepsToAForm() = talk {
        app.put(Part.TEXT)
        assertTrue(line.refresh().looks)
        val picture = ByteArray(300_000) { (it % 251).toByte() }
        assertEquals("what ", line.work(Jobs.LOOK, ask("what").apply { putString(Jobs.FORM, "{}") }, { it.write(picture) }).getString(Jobs.TEXT))
        assertArrayEquals(picture, app.parrot.wish!!.picture)
        assertEquals("{}", app.parrot.wish!!.form); assertTrue(app.parrot.sees)
        line.work(Jobs.WRITE, ask("x"))
        assertEquals(null, app.parrot.wish!!.picture); assertEquals(null, app.parrot.wish!!.form); assertFalse(app.parrot.sees)
        assertTrue("no picture" in trouble { line.work(Jobs.LOOK, ask("x"), { }) })
        val large = trouble { line.work(Jobs.LOOK, ask("x"), { it.write(ByteArray(Jobs.PICTURE + 1)) }) }; assertTrue(large, "too large" in large)
    }

    @Test fun saysWhatIsMissing() = talk {
        assertTrue("There is no model" in trouble { line.work(Jobs.WRITE, ask("x")) })
        assertTrue("Sound finder is missing" in trouble { line.work(Jobs.SOUNDS, input = { it.write(ByteArray(64)) }) })
        assertTrue("too old" in trouble { line.work("dance") })
        assertTrue("no such speech" in trouble { line.work(Jobs.WORDS, Bundle().apply { putString(Jobs.PART, "text") }, { it.write(ByteArray(64)) }) })
    }

    /** An error of the engine reaches the app as trouble, and the next job is not in its way. */
    @Test fun livesOnAfterACrash() = talk {
        app.put(Part.TEXT)
        assertTrue("no library" in trouble { line.work(Jobs.WRITE, ask("crash")) })
        assertEquals("fine ", line.work(Jobs.WRITE, ask("fine")).getString(Jobs.TEXT))
    }

    @Test fun stopsWhenTheAppNoLongerWaits() = talk {
        app.put(Part.TEXT)
        val begun = CompletableDeferred<Unit>()
        val job = launch { line.work(Jobs.WRITE, ask("one wait two"), onPiece = { begun.complete(Unit) }) }
        begun.await()
        val next = async { line.work(Jobs.WRITE, ask("next")) }
        job.cancelAndJoin()
        assertEquals("the next one gets its turn", "next ", next.await().getString(Jobs.TEXT))
        assertEquals(1, app.parrot.stopped)
    }

    private suspend fun until(what: String, yes: () -> Boolean) { try { withTimeout(5_000) { while (!yes()) kotlinx.coroutines.delay(5) } } catch (_: kotlinx.coroutines.TimeoutCancellationException) { fail(what) } }

    /** Three apps want the model: what somebody waits for goes ahead of the background, whoever came first. */
    @Test fun workInTheBackgroundLetsTheOthersGoAhead() = talk {
        app.put(Part.TEXT)
        val order = java.util.Collections.synchronizedList(mutableListOf<String>())
        val first = launch { line.work(Jobs.WRITE, ask("wait")) }
        until("the first begins") { app.desk.tasks.value.any { it.going } }
        val later = launch { line.work(Jobs.WRITE, ask("later").apply { putBoolean(Jobs.LATER, true) }); order += "later" }
        until("two are there") { app.desk.tasks.value.size == 2 }
        val soon = launch { line.work(Jobs.WRITE, ask("soon")) { order += it.trim() } }
        until("three are there") { app.desk.tasks.value.size == 3 }
        assertEquals(listOf(true, false, false), app.desk.tasks.value.map { it.going })
        first.cancelAndJoin(); soon.join(); later.join()
        assertEquals(listOf("soon", "later"), order)
        until("nothing is left") { app.desk.tasks.value.isEmpty() }
    }

    @Test fun aJobIsStoppedFromTritomite() = talk {
        app.put(Part.TEXT)
        val why = async { trouble { line.work(Jobs.WRITE, ask("wait")) } }
        until("it begins") { app.desk.tasks.value.any { it.going } }
        app.desk.stop(app.desk.tasks.value.single())
        assertEquals("Stopped in Tritomite", why.await())
        assertEquals("next ", line.work(Jobs.WRITE, ask("next")).getString(Jobs.TEXT))
    }

    @Test fun saysWhenATextIsTooLong() = talk {
        app.put(Part.TEXT)
        assertEquals(4096, line.refresh().room)
        assertTrue("too long" in trouble { line.work(Jobs.WRITE, ask("word ".repeat(6_000))) })
        assertEquals("the model was not even loaded", 0, app.parrot.loads)
    }
}

/** Between two processes, Android hands over copies of files, and bundles without the objects in them. */
private class Between(private val door: ITritomite) : ITritomite.Stub() {
    private fun Bundle.sent(): Bundle { val p = Parcel.obtain(); try { p.writeBundle(this); p.setDataPosition(0); return p.readBundle(null)!! } finally { p.recycle() } }
    override fun state(): Bundle = door.state().sent()
    override fun work(job: String, settings: Bundle, input: ParcelFileDescriptor?, output: ParcelFileDescriptor?, answer: IAnswer) {
        val from = input?.dup()
        val to = output?.dup()
        if (job != Jobs.LOOK) return door.work(job, settings.sent(), from, to, answer)
        // Robolectric's pipes are files, which end where nothing has been written yet instead of waiting for more.
        thread { var had = -1L; while (from!!.statSize != had) { had = from.statSize; Thread.sleep(300) }; door.work(job, settings.sent(), from, to, answer) }
    }
    override fun stop(answer: IAnswer) = door.stop(answer)
}
