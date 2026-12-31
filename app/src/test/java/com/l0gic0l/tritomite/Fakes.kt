package com.l0gic0l.tritomite

import com.l0gic0l.tritomite.engine.Heard
import com.l0gic0l.tritomite.engine.Listener
import com.l0gic0l.tritomite.engine.Turns
import com.l0gic0l.tritomite.engine.Wish
import com.l0gic0l.tritomite.engine.Words
import com.l0gic0l.tritomite.engine.Writer
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.work.Desk
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlinx.coroutines.awaitCancellation

/** Says the words of the question back, one by one. "wait" makes it wait for ever, "crash" fails. */
class Parrot : Writer {
    var loads = 0
    var stopped = 0
    var closed = 0
    var wish: Wish? = null
    var sees = false
    private var model: File? = null
    override suspend fun load(model: File, gpu: Boolean, sees: Boolean): String { this.sees = sees; if (this.model != model) loads++; this.model = model; return if (gpu) "GPU" else "CPU" }
    override suspend fun write(wish: Wish, onPiece: (String) -> Unit) {
        this.wish = wish
        for (w in wish.prompt.split(' ')) when (w) {
            "wait" -> try { awaitCancellation() } finally { stopped++ }
            "crash" -> throw UnsatisfiedLinkError("no library")
            else -> onPiece("$w ")
        }
    }
    override fun close() { model = null; closed++ }
}

/** Hears one word for each second. Taking voices out turns the sound around. */
class Recorder : Listener {
    var closed = 0
    override fun words(part: Part, sound: FloatArray, rate: Int) = Words(Array(sound.size / rate) { " ${part.id}$it" }, FloatArray(sound.size / rate) { it.toFloat() })
    override fun speakers(sound: FloatArray) = Turns(floatArrayOf(0f, 1.5f), floatArrayOf(1f, 2f), intArrayOf(0, 1))
    override fun sounds(sound: FloatArray, wide: Int, step: Int) = Heard(intArrayOf(1, 2), intArrayOf(16, 74, 75), floatArrayOf(0.9f, 0.5f, 0.25f))
    override fun noVoices(from: InputStream, frames: Int, rate: Int, to: OutputStream, onFar: (Long) -> Unit) {
        val source = DataInputStream(from)
        val b = ByteArray(4096)
        var left = frames * 4
        while (left > 0) { val n = minOf(left, b.size); source.readFully(b, 0, n); for (i in 0 until n) b[i] = (-b[i]).toByte(); to.write(b, 0, n); left -= n; onFar((frames - left / 4).toLong()) }
    }
    override fun close() { closed++ }
}

class TestApp : TritomiteApp() {
    val parrot = Parrot()
    val recorder = Recorder()
    override val desk by lazy { Desk(store, parrot, recorder, guests, { prefs.value }, scope) }

    /** Puts a part there as if it had come. A model that writes gets its eight letters. */
    fun put(p: Part, size: Long = 2_000_000) {
        val home = File(File(getExternalFilesDir(null), "parts"), p.id).apply { mkdirs() }
        for (f in p.files) java.io.RandomAccessFile(File(home, f), "rw").use { it.write("LITERTLM".toByteArray()); it.setLength(size) }
        store.recheck()
    }
}
