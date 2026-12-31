package com.l0gic0l.tritomite.store

import android.app.DownloadManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface Status {
    data object Missing : Status
    /** On its way. [total] is 0 when nobody knows it. */
    data class Coming(val done: Long, val total: Long, val step: Step, val wait: Wait? = null) : Status
    data class Failed(val why: String) : Status
    data object Ready : Status
}

/** What a download waits for. */
enum class Wait(val label: String) { WIFI("Waiting for Wi-Fi"), NETWORK("Waiting for the internet") }

enum class Step(val label: String) { DOWNLOAD("Downloading"), UNPACK("Unpacking"), COPY("Copying") }

/**
 * The models on this phone. Android's own DownloadManager fetches them: it goes on when the app is closed, takes a broken
 * download up again and shows a notification.
 *
 * Whatever comes is written into a folder beside the real one, which takes its place once it is whole. So a part whose folder
 * is there can be used.
 */
class Store(
    private val context: Context, private val scope: CoroutineScope, private val root: File = File(context.getExternalFilesDir(null) ?: context.filesDir, "parts"),
    private val free: () -> Long = { root.apply { mkdirs() }.usableSpace },
) {
    private val dm = context.getSystemService(DownloadManager::class.java)
    /** The number that DownloadManager gave to each part on its way. */
    private val numbers = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val names = context.getSharedPreferences("names", Context.MODE_PRIVATE)
    private val lock = Mutex()
    private val busy = HashMap<Part, Job>()
    /** Two apps may bring the same at once. */
    private val taking = Mutex()

    private val now = MutableStateFlow(Part.entries.associateWith { if (whole(it)) Status.Ready else Status.Missing })
    val status: StateFlow<Map<Part, Status>> = now.asStateFlow()

    private fun home(p: Part) = File(root, p.id)
    private fun draft(p: Part) = File(root, "${p.id}.new")
    /** Where DownloadManager writes to. */
    private fun parcel(p: Part) = File(root, "${p.id}.part")
    private fun whole(p: Part) = p.files.all { File(home(p), it).isFile }

    fun ready(p: Part): Boolean = now.value[p] == Status.Ready
    fun file(p: Part, name: String = p.files.first()) = File(home(p), name)
    /** What people call it: for a model of their own, the name of its file. */
    fun name(p: Part): String = if (p == Part.OWN_TEXT) names.getString(p.id, null) ?: p.label else p.label
    fun size(p: Part): Long = home(p).listFiles()?.sumOf { it.length() } ?: 0

    /** Looks at the folders again. */
    internal fun recheck() = now.update { had -> had.mapValues { (p, s) -> if (s is Status.Coming) s else if (whole(p)) Status.Ready else if (s == Status.Ready) Status.Missing else s } }

    private fun tell(p: Part, s: Status) = now.update { it + (p to s) }

    /** Downloads [p]. With [wifi] it waits until the phone is on a network that costs nothing. */
    suspend fun fetch(p: Part, wifi: Boolean = false) = lock.withLock {
        if (p.url == null || now.value[p].let { it is Status.Coming || it == Status.Ready }) return@withLock
        withContext(Dispatchers.IO) {
            root.mkdirs()
            parcel(p).delete()
            // Said now, and not after an hour of downloading. What comes packed is there twice for a while.
            val needed = p.bytes * (if (p.packed) 2 else 1) + 50_000_000
            if (free() < needed) { tell(p, Status.Failed("It needs ${size(needed)} of free space, and this phone has ${size(free())}")); return@withContext }
            try {
                val request = DownloadManager.Request(Uri.parse(p.url)).setTitle("Tritomite: ${p.label}").setDescription("A model for your apps")
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE).setAllowedOverMetered(!wifi).setRequiresCharging(false)
                    .setDestinationUri(Uri.fromFile(parcel(p)))
                numbers.edit().putLong(p.id, dm.enqueue(request)).putBoolean("${p.id}.wifi", wifi).apply()
                tell(p, Status.Coming(0, p.bytes, Step.DOWNLOAD))
            } catch (e: IllegalArgumentException) {
                // DownloadManager is switched off on this phone.
                tell(p, Status.Failed("Android's download manager is switched off"))
            }
        }
    }

    /** Ends whatever is bringing [p]. */
    suspend fun stop(p: Part) {
        val job = lock.withLock {
            numbers.getLong(p.id, -1).takeIf { it >= 0 }?.let { withContext(Dispatchers.IO) { dm.remove(it) } }
            numbers.edit().remove(p.id).apply()
            busy.remove(p)
        }
        job?.cancel()
        job?.join()
        tell(p, if (whole(p)) Status.Ready else Status.Missing)
    }

    suspend fun delete(p: Part) {
        stop(p)
        tell(p, Status.Missing)
        withContext(Dispatchers.IO) { home(p).deleteRecursively() }
    }

    /** Looks how the downloads are, and puts what has come in its place. */
    suspend fun settle() = lock.withLock {
        for (p in Part.entries) {
            val number = numbers.getLong(p.id, -1)
            if (number < 0 || busy[p]?.isActive == true) continue
            when (val s = withContext(Dispatchers.IO) { look(p, number) }) {
                null -> { tell(p, Status.Coming(0, parcel(p).length(), if (p.packed) Step.UNPACK else Step.COPY)); busy[p] = scope.launch { arrive(p, number) } }
                else -> { if (s is Status.Failed) numbers.edit().remove(p.id).apply(); tell(p, s) }
            }
        }
    }

    /** How a download is, or null when it has come. */
    private fun look(p: Part, number: Long): Status? = dm.query(DownloadManager.Query().setFilterById(number)).use { c ->
        if (c == null || !c.moveToFirst()) return Status.Failed("The download was removed")
        fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
        fun int(column: String) = c.getInt(c.getColumnIndexOrThrow(column))
        when (int(DownloadManager.COLUMN_STATUS)) {
            DownloadManager.STATUS_SUCCESSFUL -> null
            DownloadManager.STATUS_FAILED -> Status.Failed(when (val why = int(DownloadManager.COLUMN_REASON)) {
                DownloadManager.ERROR_INSUFFICIENT_SPACE -> "There is not enough free space on this phone"
                else -> "The download failed (code $why). Try again."
            })
            else -> Status.Coming(
                long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR), long(DownloadManager.COLUMN_TOTAL_SIZE_BYTES).takeIf { it > 0 } ?: p.bytes, Step.DOWNLOAD,
                if (int(DownloadManager.COLUMN_STATUS) == DownloadManager.STATUS_RUNNING) null else waits(p),
            )
        }
    }

    /** Why a download stands still. DownloadManager only says that it does. */
    private fun waits(p: Part): Wait? {
        val net = context.getSystemService(ConnectivityManager::class.java)
        return if (net.activeNetwork == null) Wait.NETWORK else if (numbers.getBoolean("${p.id}.wifi", false) && net.isActiveNetworkMetered) Wait.WIFI else null
    }

    /** Waits for what [settle] has begun to put in its place. */
    suspend fun arrived() = lock.withLock { busy.values.toList() }.forEach { it.join() }

    /** Makes a part of what DownloadManager has brought. */
    private suspend fun arrive(p: Part, number: Long) = bring(p) { draft ->
        // Where it really went: DownloadManager picks another name when the one asked for is taken.
        val got = dm.query(DownloadManager.Query().setFilterById(number)).use { c -> if (c?.moveToFirst() == true) c.getString(c.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))?.let { Uri.parse(it).path }?.let(::File) else null }?.takeIf { it.exists() } ?: parcel(p)
        try {
            if (!got.exists()) throw Trouble("The download is gone. Try again.")
            if (p.packed) unpack(got, draft, p.files, p.sha) { tell(p, Status.Coming(it, got.length(), Step.UNPACK)) }
            else {
                if (p.sha != null && hash(got) != p.sha) throw Trouble(DAMAGED)
                val to = File(draft, p.files.single())
                if (!got.renameTo(to)) got.copyTo(to)
            }
            check(p, draft)
        } finally {
            got.delete()
            numbers.edit().remove(p.id).apply()
            // Forgets it, which also takes the notification away.
            dm.remove(number)
        }
    }

    private fun check(p: Part, draft: File) {
        if (p.files.any { !File(draft, it).isFile }) throw Trouble("The model is not what was expected.")
        if (p.trade == Trade.WRITING) {
            val f = File(draft, p.files.single())
            // By what it is, and not by its exact size: another edition of a model is as good. The rough size tells one that was cut short.
            if (!f.inputStream().use(::isWriter) || f.length() < p.bytes / 10 * 9) throw Trouble("That is not a model that Tritomite can run")
        }
    }

    /** Has [make] fill a new folder, and puts it in the place of the old one. */
    private suspend fun bring(p: Part, make: (File) -> Unit) {
        val draft = draft(p)
        try {
            runInterruptible(Dispatchers.IO) {
                draft.deleteRecursively()
                draft.mkdirs()
                make(draft)
                home(p).deleteRecursively()
                if (!draft.renameTo(home(p))) throw IOException("Could not put the model in its place")
            }
            tell(p, Status.Ready)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            tell(p, Status.Failed(when { e is Trouble -> e.message!!; free() < 50_000_000 -> "There is not enough free space on this phone"; else -> "It could not be saved: ${e.message}" }))
        } finally {
            draft.deleteRecursively()
        }
    }

    /** Copies a model of the person's own. Goes on when its page is left. */
    suspend fun import(uri: Uri) = lock.withLock {
        val p = Part.OWN_TEXT
        if (now.value[p] is Status.Coming) return@withLock
        // The one before may still be tidying up.
        busy[p]?.join()
        tell(p, Status.Coming(0, 0, Step.COPY))
        busy[p] = scope.launch {
            var name = uri.lastPathSegment.orEmpty().substringAfterLast('/')
            val had = whole(p)
            bring(p) { draft ->
                val cr = context.contentResolver
                var total = 0L
                try {
                    cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { if (it.moveToFirst()) { it.getString(0)?.let { n -> name = n }; total = it.getLong(1) } }
                    // Looked at before copying gigabytes.
                    if (cr.openInputStream(uri)?.use(::isWriter) != true) throw Trouble("$name is not a model that Tritomite can run. Pick a .litertlm file.")
                    room(total)
                    val done = cr.openInputStream(uri)!!.use { from -> File(draft, p.files.single()).outputStream().use { to -> copy(from, to) { tell(p, Status.Coming(it, total, Step.COPY)) } } }
                    if (total > 0 && done != total) throw Trouble("Only a part of the file could be read")
                } catch (e: SecurityException) {
                    throw Trouble("Android does not let Tritomite read that file", e)
                }
                names.edit().putString(p.id, name).apply()
            }
            // The old one is still there after a failure, and can be used again after a look at the reason.
            if (had && now.value[p] is Status.Failed) refused.value = (now.value[p] as Status.Failed).why.also { tell(p, Status.Ready) }
        }
    }

    /** Why the last file was not taken, while there is still an older one. */
    val refused = MutableStateFlow<String?>(null)

    private fun room(bytes: Long) { if (free() < bytes + 50_000_000) throw Trouble("There is not enough free space on this phone") }

    /**
     * Takes the file [name] of [p], which an app has had for itself, out of [from]. The files of a part may come one by one;
     * it is there with the last. What is already here is not replaced.
     */
    suspend fun take(p: Part, name: String, size: Long, label: String?, from: InputStream, onFar: (Long) -> Unit) = taking.withLock {
        if (name !in p.files) throw Trouble("There is no such file in ${p.label}")
        if (ready(p)) return@withLock
        if (now.value[p] is Status.Coming) throw Trouble("${p.label} is already on its way")
        val draft = File(root, "${p.id}.given")
        runInterruptible(Dispatchers.IO) {
            room(size)
            draft.mkdirs()
            val part = File(draft, "$name.part")
            try {
                if (part.outputStream().use { copy(from, it, onFar) } != size) throw Trouble("Only a part of the file has come")
                if (!part.renameTo(File(draft, name))) throw Trouble("The file could not be saved")
            } finally {
                part.delete()
            }
        }
        if (p.files.any { !File(draft, it).isFile }) return@withLock
        bring(p) { new ->
            try { for (f in p.files) if (!File(draft, f).renameTo(File(new, f))) throw Trouble("The file could not be saved"); check(p, new) } finally { draft.deleteRecursively() }
            if (label != null) names.edit().putString(p.id, label).apply()
        }
        (now.value[p] as? Status.Failed)?.let { throw Trouble(it.why) }
        Unit
    }
}
