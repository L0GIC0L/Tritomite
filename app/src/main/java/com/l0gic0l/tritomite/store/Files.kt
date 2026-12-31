package com.l0gic0l.tritomite.store

import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream

/** Something that went wrong, in words for people. */
class Trouble(message: String, cause: Throwable? = null) : IOException(message, cause)

/** Every .litertlm file starts with these eight letters. */
internal fun isWriter(from: InputStream): Boolean {
    val start = ByteArray(8)
    return try { DataInputStream(from).readFully(start); String(start, Charsets.US_ASCII) == "LITERTLM" } catch (_: IOException) { false }
}

/** Copies all of [from], and tells how far it is about every megabyte. Ends when the thread is interrupted. */
internal fun copy(from: InputStream, to: OutputStream, onFar: (Long) -> Unit = {}): Long {
    val part = ByteArray(1 shl 18)
    var done = 0L
    var told = 0L
    while (true) {
        if (Thread.interrupted()) throw InterruptedException()
        val n = from.read(part)
        if (n < 0) return done
        to.write(part, 0, n)
        done += n
        if (done - told >= 1 shl 20) { told = done; onFar(done) }
    }
}

/** Puts the [names] out of the archive [packed], wherever they are in it, into [home]. Tells how much of it is read. The archive has to be the one with the hash [sha]. */
internal fun unpack(packed: File, home: File, names: List<String>, sha: String?, onFar: (Long) -> Unit = {}) {
    val digest = MessageDigest.getInstance("SHA-256")
    packed.inputStream().buffered(1 shl 18).use { raw ->
        var read = 0L
        var told = 0L
        val seen = object : InputStream() {
            private fun count(n: Int) { read += n; if (read - told >= 1 shl 20) { told = read; onFar(read) } }
            override fun read(): Int = raw.read().also { if (it >= 0) { digest.update(it.toByte()); count(1) } }
            override fun read(b: ByteArray, off: Int, len: Int): Int = raw.read(b, off, len).also { if (it > 0) { digest.update(b, off, it); count(it) } }
        }
        val tar = TarArchiveInputStream(BZip2CompressorInputStream(seen.buffered(1 shl 16)))
        while (true) {
            val e = tar.nextEntry ?: break
            val name = e.name.substringAfterLast('/')
            if (!e.isDirectory && name in names) File(home, name).outputStream().use { copy(tar, it) }
        }
        val rest = ByteArray(1 shl 16)
        while (seen.read(rest, 0, rest.size) >= 0) Unit
    }
    if (sha != null && digest.hex() != sha) throw Trouble(DAMAGED)
}

internal fun hash(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { from -> val part = ByteArray(1 shl 18); while (true) { val n = from.read(part); if (n < 0) break; digest.update(part, 0, n) } }
    return digest.hex()
}

private fun MessageDigest.hex() = digest().joinToString("") { "%02x".format(it) }

/** A size in words for people. */
internal fun size(n: Long): String = if (n >= 1_000_000_000) String.format(Locale.getDefault(), "%.1f GB", n / 1e9) else "${(n + 500_000) / 1_000_000} MB"

internal const val DAMAGED = "The download was damaged. Try again."
