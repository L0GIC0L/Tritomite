package com.l0gic0l.tritomite.work

import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.RemoteException
import android.util.Log
import com.l0gic0l.tritomite.client.IAnswer
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.data.UiPrefs
import com.l0gic0l.tritomite.engine.Listener
import com.l0gic0l.tritomite.engine.ROOM
import com.l0gic0l.tritomite.engine.TOO_LONG
import com.l0gic0l.tritomite.engine.Wish
import com.l0gic0l.tritomite.engine.Writer
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.store.Store
import com.l0gic0l.tritomite.store.Trade
import com.l0gic0l.tritomite.store.Trouble
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible

/** What the engines are at. [runsOn] is empty while no model that writes is loaded. */
data class Doing(val writing: Boolean = false, val listening: Boolean = false, val loading: Boolean = false, val runsOn: String? = null)

/** A job of [app] that goes on or waits. Without a [trade], the app hands over a model. */
data class Task(val id: Long, val app: String, val trade: Trade?, val going: Boolean = false)

/**
 * Takes in the jobs of all apps and has the engines do them. Of each kind of work there is one at a time, and who came first is
 * first, except that work in the background lets the others go ahead. A few minutes after the last job, or as soon as no app is left, the models leave the memory.
 */
class Desk(
    private val store: Store, private val writer: Writer, private val listener: Listener, private val guests: Guests,
    private val prefs: () -> UiPrefs, private val scope: CoroutineScope, private val idle: Long = 300_000,
) {
    private class Entry(val id: Long, val job: Job)
    private val jobs = HashMap<IBinder, Entry>()
    private var count = 0L
    private val pen = Line()
    private val ear = Line()
    private var closing: Job? = null
    /** The part that was loaded last. */
    private var loaded: Part? = null

    private val now = MutableStateFlow(Doing())
    val doing: StateFlow<Doing> = now.asStateFlow()
    private val all = MutableStateFlow<List<Task>>(emptyList())
    /** The jobs of the apps, in the order they came. */
    val tasks: StateFlow<List<Task>> = all.asStateFlow()

    /** The part that writes: the chosen one, or else any that is there, the most able first. */
    fun writing(): Part? = listOf(Part.OWN_TEXT, Part.TEXT_LARGE, Part.TEXT).filter { store.ready(it) && it in Part.possible }.let { have -> have.firstOrNull { it.id == prefs().writer } ?: have.firstOrNull() }

    private fun ready(): Set<String> = Part.possible.filter(store::ready).map { it.id }.toSet().let { if (Jobs.PART_TEXT_LARGE in it) it + Jobs.PART_TEXT else it }

    fun state(): Bundle = Bundle().apply {
        putInt(Jobs.VERSION_KEY, Jobs.VERSION)
        putStringArray(Jobs.READY, ready().toTypedArray())
        putString(Jobs.MODEL, writing()?.let(store::name))
        putString(Jobs.RUNS_ON, now.value.runsOn)
        putBoolean(Jobs.LOADING, now.value.loading)
        putInt(Jobs.ROOM, ROOM)
    }

    /** Begins [job] for [guest]. The files are this one's to close. */
    fun begin(guest: String, job: String, settings: Bundle, input: ParcelFileDescriptor?, output: ParcelFileDescriptor?, answer: IAnswer) {
        val key = answer.asBinder()
        val id = synchronized(jobs) { ++count }
        fun gone() { synchronized(jobs) { if (jobs[key]?.id == id) jobs.remove(key) }; all.update { l -> l.filter { it.id != id } } }
        val going = { all.update { l -> l.map { if (it.id == id) it.copy(going = true) else it } } }
        val work = scope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            try {
                val result = try { run(guest, job, settings, input, output, answer, going) } finally {
                    // First of all: whoever still writes or reads there has to notice.
                    input?.close()
                    output?.close()
                }
                answer.done(result)
            } catch (e: CancellationException) {
                try { answer.failed(if (e is StoppedHere) e.message else "Stopped") } catch (_: RemoteException) { }
                throw e
            } catch (_: RemoteException) {
                // The app is gone.
            } catch (e: Throwable) {
                // Also without the library for this kind of phone, or without memory.
                Log.w("Tritomite", "$job failed", e)
                try { answer.failed(if (e is Trouble) e.message else "It failed: ${e.message ?: e.javaClass.simpleName}") } catch (_: RemoteException) { }
            } finally {
                gone()
                rest()
            }
        }
        synchronized(jobs) { jobs[key] = Entry(id, work) }
        all.update { it + Task(id, guest, when (job) { Jobs.WRITE, Jobs.LOOK -> Trade.WRITING; Jobs.GIVE -> null; else -> Trade.LISTENING }) }
        closing?.cancel()
        // An app that has died wants no answer.
        try { key.linkToDeath({ work.cancel() }, 0) } catch (_: RemoteException) { work.cancel() }
        // Even a job that is stopped before it began closes its files.
        work.invokeOnCompletion { input?.close(); output?.close(); gone() }
        work.start()
    }

    fun stop(answer: IAnswer) { synchronized(jobs) { jobs[answer.asBinder()] }?.job?.cancel() }

    /** Ends a job from here. Its app is told so. */
    fun stop(task: Task) { synchronized(jobs) { jobs.values.firstOrNull { it.id == task.id } }?.job?.cancel(StoppedHere()) }

    private class StoppedHere : CancellationException("Stopped in Tritomite")

    private suspend fun run(guest: String, job: String, s: Bundle, input: ParcelFileDescriptor?, output: ParcelFileDescriptor?, answer: IAnswer, going: () -> Unit): Bundle {
        val later = s.getBoolean(Jobs.LATER)
        fun from(): InputStream = ParcelFileDescriptor.AutoCloseInputStream(input ?: throw Trouble("The app has sent no data"))
        fun need(vararg p: Part) = p.firstOrNull { !store.ready(it) }?.let { throw Trouble("${it.label} is missing. Get it in Tritomite.") }
        return when (job) {
            Jobs.WRITE, Jobs.LOOK -> {
                val picture = if (job == Jobs.LOOK) runInterruptible(Dispatchers.IO) { from().use { it.picture() } } else null
                guests.came(guest, Trade.WRITING)
                val history = s.getStringArray(Jobs.HISTORY).orEmpty().toList().chunked(2).filter { it.size == 2 }.map { it[0] to it[1] }
                val all = StringBuilder()
                write(Wish(s.getString(Jobs.SYSTEM).orEmpty(), s.getString(Jobs.PROMPT).orEmpty(), history, s.getDouble(Jobs.TEMPERATURE, 0.1), s.getInt(Jobs.MOST).takeIf { it > 0 }, s.getString(Jobs.FORM)?.takeIf { it.isNotBlank() }, picture), later, going) { all.append(it); answer.piece(it) }
                Bundle().apply { putString(Jobs.TEXT, all.toString()) }
            }
            Jobs.WORDS -> listen(guest, later, going) {
                val part = Part.of(s.getString(Jobs.PART)).takeIf { it == Part.SPEECH || it == Part.SPEECH_LARGE } ?: throw Trouble("There is no such speech model")
                need(part)
                listener.words(part, from().floats(), s.getInt(Jobs.RATE, 16_000)).let { w -> Bundle().apply { putStringArray(Jobs.TOKENS, w.tokens); putFloatArray(Jobs.TIMES, w.times) } }
            }
            Jobs.SPEAKERS -> listen(guest, later, going) {
                need(Part.PAUSES, Part.WHO)
                listener.speakers(from().floats()).let { t -> Bundle().apply { putFloatArray(Jobs.FROM, t.from); putFloatArray(Jobs.TO, t.to); putIntArray(Jobs.WHO, t.who) } }
            }
            Jobs.SOUNDS -> listen(guest, later, going) {
                need(Part.SOUNDS)
                listener.sounds(from().floats(), s.getInt(Jobs.WIDE, 32_000).coerceAtLeast(1), s.getInt(Jobs.STEP, 8_000).coerceAtLeast(1))
                    .let { h -> Bundle().apply { putIntArray(Jobs.COUNT, h.count); putIntArray(Jobs.MARKS, h.marks); putFloatArray(Jobs.SURE, h.sure) } }
            }
            Jobs.NO_VOICES -> listen(guest, later, going) {
                need(Part.VOICES)
                val frames = s.getInt(Jobs.FRAMES)
                val to = ParcelFileDescriptor.AutoCloseOutputStream(output ?: throw Trouble("The app takes no data"))
                listener.noVoices(from().buffered(1 shl 16), frames, s.getInt(Jobs.RATE, 44_100), to) { answer.far(it, frames.toLong()) }
                Bundle()
            }
            Jobs.GIVE -> {
                val part = Part.of(s.getString(Jobs.PART)) ?: throw Trouble("Tritomite does not know this model")
                val size = s.getLong(Jobs.SIZE)
                going()
                store.take(part, s.getString(Jobs.FILE).orEmpty(), size, s.getString(Jobs.NAME), from()) { answer.far(it, size) }
                Bundle()
            }
            else -> throw Trouble("This Tritomite is too old for that. Update it.")
        }
    }

    /** Writes with the chosen model. Also for the app itself. [onTurn] is called once the jobs before it are done. */
    suspend fun write(wish: Wish, later: Boolean = false, onTurn: () -> Unit = {}, onPiece: (String) -> Unit) = pen.turn(later) {
        onTurn()
        // No language has six letters in each token, so this never fits. Whatever is closer, the engine has to find out.
        if (wish.system.length + wish.prompt.length + wish.history.sumOf { it.first.length + it.second.length } > ROOM * 6) throw Trouble(TOO_LONG)
        val part = writing() ?: throw Trouble("There is no model that writes. Get one in Tritomite.")
        now.update { it.copy(writing = true, loading = it.runsOn == null || loaded != part) }
        try {
            val on = writer.load(store.file(part), prefs().gpu, wish.picture != null)
            loaded = part
            now.update { it.copy(loading = false, runsOn = on) }
            writer.write(wish, onPiece)
        } catch (e: Throwable) {
            if (now.value.loading) now.update { it.copy(runsOn = null) }
            throw e
        } finally {
            now.update { it.copy(writing = false, loading = false) }
        }
    }

    private suspend fun listen(guest: String, later: Boolean, going: () -> Unit, work: () -> Bundle): Bundle {
        guests.came(guest, Trade.LISTENING)
        return ear.turn(later) {
            going()
            now.update { it.copy(listening = true) }
            try { runInterruptible(Dispatchers.IO) { work() } } finally { now.update { it.copy(listening = false) } }
        }
    }

    /** Takes the models out of the memory once there has been nothing to do for a while. */
    fun rest() {
        closing?.cancel()
        closing = scope.launch { delay(idle); if (synchronized(jobs) { jobs.isEmpty() }) close() }
    }

    /** Takes the models out of the memory, after what is going on now. */
    suspend fun close() {
        pen.turn { runInterruptible(Dispatchers.IO) { writer.close() }; now.update { it.copy(runsOn = null) } }
        ear.turn { runInterruptible(Dispatchers.IO) { listener.close() } }
    }

    private fun InputStream.picture(): ByteArray {
        val all = java.io.ByteArrayOutputStream()
        val b = ByteArray(1 shl 16)
        while (true) { val n = read(b); if (n < 0) break; all.write(b, 0, n); if (all.size() > Jobs.PICTURE) throw Trouble("This picture is too large") }
        if (all.size() == 0) throw Trouble("The app has sent no picture")
        return all.toByteArray()
    }

    private fun InputStream.floats(): FloatArray = use { from ->
        val b = from.readBytes()
        FloatArray(b.size / 4).also { ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(it) }
    }
}
