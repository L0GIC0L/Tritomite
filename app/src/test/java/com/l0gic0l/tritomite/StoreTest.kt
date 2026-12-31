package com.l0gic0l.tritomite

import android.app.DownloadManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.store.Status
import com.l0gic0l.tritomite.store.Trouble
import com.l0gic0l.tritomite.store.unpack
import com.l0gic0l.tritomite.store.hash
import java.io.File
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDownloadManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = TestApp::class)
class StoreTest {
    private lateinit var app: TestApp
    private val store get() = app.store
    private val dm get() = shadowOf(app.getSystemService(DownloadManager::class.java)) as ShadowDownloadManager

    @Before fun open() { app = ApplicationProvider.getApplicationContext() }

    private fun talk(block: suspend () -> Unit) = runBlocking(Dispatchers.Default) { withTimeout(20_000) { block() } }
    private fun status(p: Part) = store.status.value.getValue(p)
    private suspend fun settled(p: Part): Status { store.settle(); return store.status.first { it[p] !is Status.Coming }.getValue(p) }

    /** A download that ended with [status]; its file is a model of [size] bytes. */
    private suspend fun download(p: Part, state: Int, size: Long? = null) {
        store.fetch(p)
        val request = shadowOf(dm.getRequest(dm.requestCount - 1L)) as ShadowDownloadManager.ShadowRequest
        request.status = state
        if (size != null) model(File(request.destination.path!!), size)
    }
    private fun model(f: File, size: Long, head: String = "LITERTLM") = f.apply { parentFile!!.mkdirs(); RandomAccessFile(this, "rw").use { it.write(head.toByteArray()); it.setLength(size) } }

    @Test fun aDownloadedModelIsUsed() = talk {
        download(Part.TEXT, DownloadManager.STATUS_SUCCESSFUL, Part.TEXT.bytes + 4096)
        assertEquals(Status.Ready, settled(Part.TEXT))
        assertEquals(Part.TEXT, app.desk.writing())
        assertEquals(Part.TEXT.bytes + 4096, store.size(Part.TEXT))
        store.delete(Part.TEXT)
        assertEquals(Status.Missing, status(Part.TEXT)); assertFalse(store.file(Part.TEXT).exists())
    }

    @Test fun aPageInsteadOfAModelIsNot() = talk {
        store.fetch(Part.TEXT)
        val request = shadowOf(dm.getRequest(dm.requestCount - 1L)) as ShadowDownloadManager.ShadowRequest
        request.status = DownloadManager.STATUS_SUCCESSFUL
        model(File(request.destination.path!!), Part.TEXT.bytes, "<!DOCTYPE")
        assertTrue("not a model" in (settled(Part.TEXT) as Status.Failed).why)
    }

    @Test fun aDamagedArchiveIsNot() = talk {
        download(Part.SPEECH, DownloadManager.STATUS_SUCCESSFUL, 5000)
        assertTrue(settled(Part.SPEECH) is Status.Failed)
        assertFalse(store.file(Part.SPEECH).exists())
        // And it can be tried again.
        store.fetch(Part.SPEECH)
        assertTrue(status(Part.SPEECH) is Status.Coming)
    }

    @Test fun aFailureIsExplained() = talk {
        download(Part.TEXT, DownloadManager.STATUS_FAILED)
        assertTrue((settled(Part.TEXT) as Status.Failed).why.startsWith("The download failed"))
        store.fetch(Part.TEXT); store.stop(Part.TEXT)
        assertEquals(Status.Missing, status(Part.TEXT))
    }

    @Test fun unpacksOnlyWhatIsNeeded() {
        val packed = File(app.cacheDir, "a.tar.bz2")
        TarArchiveOutputStream(BZip2CompressorOutputStream(packed.outputStream())).use { tar ->
            for ((name, text) in listOf("./x/model.onnx" to "m", "./x/tokens.txt" to "t", "./x/test_wavs/0.wav" to "w")) { tar.putArchiveEntry(TarArchiveEntry(name).apply { size = text.length.toLong() }); tar.write(text.toByteArray()); tar.closeArchiveEntry() }
        }
        val home = File(app.cacheDir, "home").apply { mkdirs() }
        unpack(packed, home, listOf("model.onnx", "tokens.txt"), hash(packed))
        assertEquals(setOf("model.onnx", "tokens.txt"), home.list()!!.toSet())
        try { unpack(packed, home, listOf("model.onnx"), "00"); fail() } catch (e: Trouble) { assertTrue("damaged" in e.message!!) }
    }

    @Test fun aModelOfOnesOwn() = talk {
        val good = model(File(app.cacheDir, "good.litertlm"), 3_000_000)
        store.import(Uri.fromFile(good))
        assertEquals(Status.Ready, settled(Part.OWN_TEXT))
        assertEquals("good.litertlm", store.name(Part.OWN_TEXT))
        // Another file that is none does not take the good one away.
        store.import(Uri.fromFile(File(app.cacheDir, "photo.jpg").apply { writeText("a photo of a cat") }))
        assertTrue("photo.jpg" in store.refused.first { it != null }!!)
        assertEquals(Status.Ready, settled(Part.OWN_TEXT)); assertEquals("good.litertlm", store.name(Part.OWN_TEXT)); assertEquals(3_000_000L, store.size(Part.OWN_TEXT))
        // The chosen one writes, and the other stands in once it is gone.
        app.put(Part.TEXT); app.change { copy(writer = Part.TEXT.id) }
        assertEquals(Part.TEXT, app.desk.writing())
        store.delete(Part.TEXT)
        assertEquals(Part.OWN_TEXT, app.desk.writing())
    }

    /** Two apps hand over the same at once. */
    @Test fun twoGiversAtOnce() = talk {
        val bytes = ByteArray(3_000_000) { it.toByte() }
        runBlocking(Dispatchers.Default) { List(2) { async { for (f in Part.SPEECH.files) store.take(Part.SPEECH, f, bytes.size.toLong(), null, bytes.inputStream()) {} } }.awaitAll() }
        assertEquals(Status.Ready, status(Part.SPEECH))
        assertTrue(store.file(Part.SPEECH, "tokens.txt").readBytes().contentEquals(bytes))
        try { store.take(Part.WHO, "model.onnx", 9, null, byteArrayOf(1, 2).inputStream()) {}; fail() } catch (e: Trouble) { assertTrue("Only a part" in e.message!!) }
        assertEquals(Status.Missing, status(Part.WHO))
    }

}
