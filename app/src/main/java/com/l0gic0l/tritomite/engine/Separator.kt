package com.l0gic0l.tritomite.engine

import com.l0gic0l.tritomite.store.Trouble
import java.io.DataInputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.sun.jna.Library
import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure

/** Takes the voices out of a sound with Spleeter. It is in the C library of sherpa-onnx, but not in its Kotlin classes. */
object Separator {
    @Suppress("FunctionName")
    internal interface C : Library {
        fun SherpaOnnxCreateOfflineSourceSeparation(config: Config): Pointer?
        fun SherpaOnnxDestroyOfflineSourceSeparation(engine: Pointer)
        fun SherpaOnnxOfflineSourceSeparationProcess(engine: Pointer, samples: Pointer, channels: Int, count: Int, rate: Int): Pointer?
        fun SherpaOnnxDestroySourceSeparationOutput(output: Pointer)
    }

    /** The settings, with its inner structures written out one after the other, as they lie in memory. */
    @Structure.FieldOrder("vocals", "accompaniment", "uvr", "threads", "debug", "provider")
    internal class Config : Structure() {
        @JvmField var vocals: String? = null
        @JvmField var accompaniment: String? = null
        @JvmField var uvr: String? = null
        @JvmField var threads: Int = 1
        @JvmField var debug: Int = 0
        @JvmField var provider: String? = "cpu"
    }

    private val c by lazy { Native.load("sherpa-onnx-c-api", C::class.java) }

    /**
     * Reads [n] frames of two channels at [rate] and writes them without their voices. Takes a while.
     * The engine needs hundreds of megabytes for each minute, so it gets 20 seconds at a time, and each piece fades into the next.
     */
    fun withoutVoices(from: InputStream, n: Int, rate: Int, vocals: String, accompaniment: String, threads: Int, to: OutputStream, onFar: (Long) -> Unit) {
        // The engine ends the whole app over a sound of less than a few frames.
        if (n < rate / 4) throw Trouble("The sound is too short")
        val piece = 20 * rate
        val fade = rate
        val engine = c.SherpaOnnxCreateOfflineSourceSeparation(Config().also { it.vocals = vocals; it.accompaniment = accompaniment; it.uvr = ""; it.threads = threads }) ?: throw Trouble("The voice remover does not start on this phone")
        try {
            val source = DataInputStream(from)
            var heard = ShortArray(0)
            var tail = ShortArray(0)
            var start = 0
            while (true) {
                if (Thread.interrupted()) throw InterruptedException()
                val end = minOf(start + piece, n)
                // The last second of the piece before, and what is new.
                val old = if (start == 0) ShortArray(0) else heard.copyOfRange(heard.size - fade * 2, heard.size)
                heard = old + source.shorts((end - start) * 2 - old.size)
                val x = piece(engine, heard, end - start, rate) ?: throw Trouble("The voice remover failed")
                for (i in tail.indices) { val k = (i / 2) / (tail.size / 2f); x[i] = (tail[i] * (1 - k) + x[i] * k).toInt().toShort() }
                if (end == n) { to.write(x.bytes(x.size)); onFar(n.toLong()); break }
                to.write(x.bytes((piece - fade) * 2))
                onFar(end.toLong())
                tail = x.copyOfRange((piece - fade) * 2, piece * 2)
                start = end - fade
            }
        } finally {
            c.SherpaOnnxDestroyOfflineSourceSeparation(engine)
        }
    }

    private fun DataInputStream.shorts(n: Int): ShortArray { val b = ByteArray(n * 2); readFully(b); return ShortArray(n).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(it) } }
    private fun ShortArray.bytes(n: Int): ByteArray = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(this, 0, n) }.array()

    /** The [n] frames of [sound] without voices. */
    private fun piece(engine: Pointer, sound: ShortArray, n: Int, wanted: Int): ShortArray? {
        // Outside of the memory of Java, of which there is little.
        val sides = List(2) { ch -> Memory(n * 4L).also { m -> val part = FloatArray(8192); var i = 0; while (i < n) { val k = minOf(part.size, n - i); for (j in 0 until k) part[j] = sound[(i + j) * 2 + ch] / 32768f; m.write(i * 4L, part, 0, k); i += k } } }
        val both = Memory(2L * Native.POINTER_SIZE).also { it.setPointer(0, sides[0]); it.setPointer(Native.POINTER_SIZE.toLong(), sides[1]) }
        val output = c.SherpaOnnxOfflineSourceSeparationProcess(engine, both, 2, n, wanted) ?: return null
        try {
            // { stems*, num_stems, sample_rate }, and a stem is { samples**, num_channels, n }.
            val p = Native.POINTER_SIZE.toLong()
            val rate = output.getInt(p + 4)
            if (output.getInt(p) < 2 || rate !in 8_000..96_000) return null
            val stem = output.getPointer(0).share(p + 8)
            val channels = stem.getInt(p)
            val count = stem.getInt(p + 4)
            if (channels < 1 || count < 4) return null
            val out = ShortArray(n * 2)
            // Spleeter answers at a rate of its own.
            val step = rate.toDouble() / wanted
            val part = FloatArray(8192 + 4)
            for (ch in 0..1) {
                val side = stem.getPointer(0).getPointer(ch.coerceAtMost(channels - 1) * p)
                var from = Int.MIN_VALUE
                for (i in 0 until n) {
                    val x = i * step
                    val k = x.toInt().coerceIn(1, count - 3)
                    if (k + 2 >= from + part.size || from < 0) { from = k - 1; side.read(from * 4L, part, 0, minOf(part.size, count - from)) }
                    val j = k - from
                    out[i * 2 + ch] = (curve(part[j - 1], part[j], part[j + 1], part[j + 2], (x - k).toFloat().coerceIn(0f, 1f)) * 32767).toInt().coerceIn(-32768, 32767).toShort()
                }
            }
            return out
        } finally {
            c.SherpaOnnxDestroySourceSeparationOutput(output)
        }
    }

    /** The value at [t] between [b] and [c], on a smooth curve through all four. */
    private fun curve(a: Float, b: Float, c: Float, d: Float, t: Float): Float = b + 0.5f * t * (c - a + t * (2 * a - 5 * b + 4 * c - d + t * (3 * (b - c) + d - a)))
}
