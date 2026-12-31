package com.l0gic0l.tritomite.work

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred

/** Lets one in at a time. Who came first is first, but whoever came for [turn] with later set lets all others go ahead. */
class Line {
    private class Place(val later: Boolean) { val turn = CompletableDeferred<Unit>() }
    private val waiting = ArrayList<Place>()
    private var busy = false

    suspend fun <T> turn(later: Boolean = false, block: suspend () -> T): T {
        val place = synchronized(waiting) { if (busy) Place(later).also(waiting::add) else { busy = true; null } }
        if (place != null) try { place.turn.await() } catch (e: CancellationException) {
            // It may have been its turn at that very moment.
            if (!synchronized(waiting) { waiting.remove(place) }) next()
            throw e
        }
        try { return block() } finally { next() }
    }

    private fun next() = synchronized(waiting) {
        val n = waiting.firstOrNull { !it.later } ?: waiting.firstOrNull()
        if (n == null) busy = false else { waiting.remove(n); n.turn.complete(Unit) }
        Unit
    }
}
