package com.l0gic0l.tritomite.work

import com.l0gic0l.tritomite.data.Kept
import com.l0gic0l.tritomite.store.Trade
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/** An app that has asked for something: when it did last, and how often for each kind of work. What it asked is not kept. */
@Serializable
data class Guest(val app: String, val last: Long, val writing: Int = 0, val listening: Int = 0)

class Guests(folder: File, private val scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis) {
    private val file = Kept(File(folder, "guests.json"), ListSerializer(Guest.serializer()), emptyList())
    private val now = MutableStateFlow(file.load())
    /** The last one first. */
    val all: StateFlow<List<Guest>> = now.asStateFlow()

    fun came(app: String, trade: Trade) {
        now.update { had ->
            val g = had.firstOrNull { it.app == app } ?: Guest(app, 0)
            listOf(g.copy(last = clock(), writing = g.writing + if (trade == Trade.WRITING) 1 else 0, listening = g.listening + if (trade == Trade.LISTENING) 1 else 0)) + had.filter { it.app != app }
        }
        scope.launch(Dispatchers.IO) { file.save(now.value) }
    }
}
