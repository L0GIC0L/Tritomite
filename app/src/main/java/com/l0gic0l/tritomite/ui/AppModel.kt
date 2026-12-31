package com.l0gic0l.tritomite.ui

import android.app.ActivityManager
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.l0gic0l.tritomite.TritomiteApp
import com.l0gic0l.tritomite.data.UiPrefs
import com.l0gic0l.tritomite.engine.Wish
import com.l0gic0l.tritomite.store.Part
import com.l0gic0l.tritomite.work.Task
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** A question to the model, to see that it works. */
data class Trial(val answer: String = "", val going: Boolean = false, val waits: Boolean = false, val trouble: String? = null, val pace: String? = null)

/** How quick an answer was, in words: [first] and [whole] are the ms until its first piece and its end. */
internal fun pace(answer: String, first: Long, whole: Long): String? {
    val words = answer.split(Regex("\\s+")).count { it.isNotBlank() }
    val writing = (whole - first) / 1000.0
    val began = "Began after ${String.format(Locale.getDefault(), "%.1f", first / 1000.0)} s"
    return if (words == 0) null else if (words < 5 || writing < 0.2) began else "$began, then ${String.format(Locale.getDefault(), "%.0f", words / writing)} words a second"
}

class AppModel(private val app: TritomiteApp) : ViewModel() {
    val prefs get() = app.prefs
    val status get() = app.store.status
    val refused get() = app.store.refused
    val doing get() = app.desk.doing
    val guests get() = app.guests.all
    val tasks get() = app.desk.tasks

    private val wanted = MutableStateFlow<List<Part>>(emptyList())
    /** What the app needs that has sent the person here. */
    val asked: StateFlow<List<Part>> = wanted.asStateFlow()

    private val tried = MutableStateFlow<Trial?>(null)
    val trial: StateFlow<Trial?> = tried.asStateFlow()
    private var trying: Job? = null

    fun change(how: UiPrefs.() -> UiPrefs) = app.change(how)
    fun ask(parts: List<String>) { wanted.value = parts.mapNotNull(Part::of).filter { it in Part.possible } }

    /** How much memory the phone has, in bytes. */
    val memory: Long by lazy { ActivityManager.MemoryInfo().also { app.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem }

    fun name(p: Part) = app.store.name(p)
    fun size(p: Part) = app.store.size(p)
    /** The part that writes now. */
    fun writing() = app.desk.writing()

    /** Follows the downloads while the app is in sight. */
    fun look(): Job = viewModelScope.launch { while (true) { app.store.settle(); delay(700) } }

    fun fetch(parts: List<Part>) = app.scope.launch { parts.forEach { app.store.fetch(it, wifi = prefs.value.wifiOnly) } }
    /** Over mobile data after all. */
    fun fetchNow(p: Part) = app.scope.launch { app.store.stop(p); app.store.fetch(p) }
    fun stop(t: Task) = app.desk.stop(t)
    /** Takes the models out of the memory at once. */
    fun letGo() { app.scope.launch { app.desk.close() } }
    fun stop(p: Part) = app.scope.launch { app.store.stop(p) }
    fun import(uri: Uri) = app.scope.launch { app.store.refused.value = null; app.store.import(uri) }
    fun use(p: Part) = change { copy(writer = p.id) }
    /** The engines let go of it first, or its space would stay taken. */
    fun delete(p: Part) = app.scope.launch { app.desk.close(); app.store.delete(p) }

    fun tryOut(question: String) {
        if (question.isBlank() || trying?.isActive == true) return
        tried.value = Trial(going = true, waits = true)
        trying = viewModelScope.launch {
            val began = SystemClock.elapsedRealtime()
            var first = -1L
            try {
                app.desk.write(Wish("Answer in one or two short sentences.", question.trim(), most = 200), onTurn = { tried.update { it?.copy(waits = false) } }) { piece -> if (first < 0) first = SystemClock.elapsedRealtime() - began; tried.update { it?.copy(answer = it.answer + piece) } }
                tried.update { it?.copy(going = false, pace = pace(it.answer, first, SystemClock.elapsedRealtime() - began)) }
            } catch (e: IOException) {
                tried.update { it?.copy(going = false, trouble = e.message) }
            } finally {
                app.desk.rest()
            }
        }
    }
    fun stopTrial() { trying?.cancel(); tried.update { it?.copy(going = false) } }
}
