package com.l0gic0l.tritomite.phone

import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.client.Tritomite
import com.l0gic0l.tritomite.client.TritomiteTrouble
import java.io.DataInputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters

/**
 * An app of its own asks the installed Tritomite, with real engines and real models. scripts/phone-test.sh puts the models
 * into [HERE] on the phone first; the ones that are not there are left out.
 */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class PhoneTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val line = Tritomite(context)

    private fun talk(block: suspend CoroutineScope.() -> Unit): Unit = runBlocking(Dispatchers.Default) { val t = SystemClock.elapsedRealtime(); withTimeout(900_000, block); Log.i(TAG, "took ${SystemClock.elapsedRealtime() - t} ms"); Unit }
    private fun wave(name: String) = File(HERE, name).also { assumeTrue(it.exists()) }.readBytes().let { it.copyOfRange(44, it.size) }
    private fun floats(pcm: ByteArray) = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { to -> val s = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); while (s.hasRemaining()) to.putFloat(s.get() / 32768f) }.array()

    private suspend fun give(part: String, vararg files: String) {
        assumeTrue(files.all { File(HERE, "$part/$it").exists() })
        for (f in files) { var far = 0L; line.give(part, File(HERE, "$part/$f"), if (part == Jobs.PART_OWN_TEXT) "imported.litertlm" else f, "Tiny") { n, _ -> far = n }; Log.i(TAG, "gave $part/$f, $far") }
        assertTrue(part in line.refresh().parts)
    }

    @Test fun a_knowsTritomite() = talk {
        assertTrue(line.installed)
        val s = line.refresh()
        assertTrue(s.here); assertEquals(Jobs.VERSION, s.version)
        assertTrue(line.opening(Jobs.PART_TEXT) != null)
    }

    @Test fun b_handsModelsOver() = talk {
        give(Jobs.PART_OWN_TEXT, "tiny.litertlm")
        assertEquals("Tiny", line.state.value.model); assertTrue(line.state.value.writes)
    }

    @Test fun c_hears() = talk {
        give(Jobs.PART_SPEECH, "model.int8.onnx", "tokens.txt")
        val r = line.work(Jobs.WORDS, Bundle().apply { putString(Jobs.PART, Jobs.PART_SPEECH); putInt(Jobs.RATE, 16_000) }, { it.write(floats(wave("speech.wav"))) })
        val said = r.getStringArray(Jobs.TOKENS)!!.joinToString("")
        Log.i(TAG, "heard: $said")
        assertTrue(said, said.split(' ').size > 8)
        assertEquals(r.getStringArray(Jobs.TOKENS)!!.size, r.getFloatArray(Jobs.TIMES)!!.size)
    }

    @Test fun d_tellsSpeakers() = talk {
        give(Jobs.PART_PAUSES, "model.int8.onnx"); give(Jobs.PART_WHO, "model.onnx")
        val r = line.work(Jobs.SPEAKERS, input = { it.write(floats(wave("speech.wav"))) })
        Log.i(TAG, "speakers: ${r.getIntArray(Jobs.WHO)!!.toList()} ${r.getFloatArray(Jobs.FROM)!!.toList()}")
        assertTrue(r.getIntArray(Jobs.WHO)!!.isNotEmpty())
    }

    @Test fun e_namesSounds() = talk {
        give(Jobs.PART_SOUNDS, "model.int8.onnx", "class_labels_indices.csv")
        val r = line.work(Jobs.SOUNDS, Bundle().apply { putInt(Jobs.WIDE, 32_000); putInt(Jobs.STEP, 16_000) }, { it.write(floats(wave("speech.wav"))) })
        Log.i(TAG, "sounds: ${r.getIntArray(Jobs.MARKS)!!.toList()}")
        // The first mark of the list is speech.
        assertTrue(0 in r.getIntArray(Jobs.MARKS)!!)
    }

    @Test fun f_takesVoicesOut() = talk {
        give(Jobs.PART_VOICES, "vocals.int8.onnx", "accompaniment.int8.onnx")
        // Two seconds of the speech, as an emulator takes minutes for more, in two channels. What is left of it has to be much quieter.
        val one = wave("speech.wav").let { it.copyOf(minOf(it.size, 16_000 * 2 * 2)) }
        val two = ByteBuffer.allocate(one.size * 2).order(ByteOrder.LITTLE_ENDIAN).also { to -> val s = ByteBuffer.wrap(one).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); while (s.hasRemaining()) s.get().let { to.putShort(it); to.putShort(it) } }.array()
        val back = ByteArray(two.size)
        var far = 0L
        line.work(Jobs.NO_VOICES, Bundle().apply { putInt(Jobs.FRAMES, two.size / 4); putInt(Jobs.RATE, 16_000) }, { it.write(two) }, { DataInputStream(it).readFully(back) }, onFar = { n, _ -> far = n })
        assertEquals((two.size / 4).toLong(), far)
        Log.i(TAG, "loud: ${loud(two)}, then ${loud(back)}")
        assertTrue(loud(back) < loud(two) / 2)
    }

    private fun loud(pcm: ByteArray): Double { val s = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer(); var sum = 0.0; val n = s.remaining(); while (s.hasRemaining()) s.get().toDouble().let { sum += it * it }; return Math.sqrt(sum / n) }

    /** The little model writes nonsense, but it goes through the whole engine. */
    @Test fun g_writes() = talk {
        assumeTrue(line.refresh().writes)
        val pieces = java.util.concurrent.atomic.AtomicInteger()
        val r = line.work(Jobs.WRITE, Bundle().apply { putString(Jobs.SYSTEM, "Be brief."); putString(Jobs.PROMPT, "Hello"); putInt(Jobs.MOST, 12) }) { pieces.incrementAndGet() }
        Log.i(TAG, "wrote in ${pieces.get()} pieces: ${r.getString(Jobs.TEXT)}, on ${line.refresh().runsOn}")
        assertTrue(pieces.get() > 0)
    }

    @Test fun h_stops() = talk {
        assumeTrue(line.refresh().writes)
        val job = launch { try { line.work(Jobs.WRITE, Bundle().apply { putString(Jobs.PROMPT, "Hello") }); Log.i(TAG, "was done before it was stopped") } catch (e: TritomiteTrouble) { Log.i(TAG, "ended: ${e.message}") } }
        delay(1500); job.cancelAndJoin()
        val r = line.work(Jobs.WRITE, Bundle().apply { putString(Jobs.PROMPT, "Hello"); putInt(Jobs.MOST, 4) })
        Log.i(TAG, "wrote again: ${r.getString(Jobs.TEXT)}")
    }

    @Test fun i_refusesNonsense() = talk {
        val junk = File(context.cacheDir, "junk").apply { writeText("a photo") }
        suspend fun refuses(why: String, ask: suspend () -> Unit) { try { ask() } catch (e: TritomiteTrouble) { assertTrue(e.message!!, why in e.message!!); return }; fail(why) }
        refuses("not a model") { line.give(Jobs.PART_TEXT, junk, "gemma-4-E2B-it.litertlm") }
        refuses("no such file") { line.give(Jobs.PART_TEXT, junk, "../../x") }
        refuses("too old") { line.work("dance") }
        assertFalse(Jobs.PART_TEXT in line.refresh().parts)
    }

    private companion object { const val TAG = "PhoneTest"; const val HERE = "/data/local/tmp/tritomite" }
}
