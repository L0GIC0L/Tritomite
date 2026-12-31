package com.l0gic0l.tritomite

import android.app.Application
import com.l0gic0l.tritomite.data.Kept
import com.l0gic0l.tritomite.data.UiPrefs
import com.l0gic0l.tritomite.engine.LiteRtWriter
import com.l0gic0l.tritomite.engine.SherpaListener
import com.l0gic0l.tritomite.store.Store
import com.l0gic0l.tritomite.work.Desk
import com.l0gic0l.tritomite.work.Guests
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the pages and the service share. */
open class TritomiteApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val file by lazy { Kept(File(filesDir, "settings.json"), UiPrefs.serializer(), UiPrefs()) }
    private val chosen by lazy { MutableStateFlow(file.load()) }
    val prefs: StateFlow<UiPrefs> get() = chosen.asStateFlow()
    val store by lazy { Store(this, scope) }
    val guests by lazy { Guests(filesDir, scope) }
    open val desk by lazy { Desk(store, LiteRtWriter(cacheDir), SherpaListener(store::file), guests, { prefs.value }, scope) }

    fun change(how: UiPrefs.() -> UiPrefs) {
        chosen.update(how)
        scope.launch(Dispatchers.IO) { file.save(chosen.value) }
    }
}
