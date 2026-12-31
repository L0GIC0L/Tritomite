package com.l0gic0l.tritomite.store

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.l0gic0l.tritomite.TritomiteApp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hears from Android that a download has ended, and puts it in its place, so that an app can use the model without anybody opening
 * Tritomite. Android allows a few seconds for that. What takes longer is begun again by the next look at the downloads.
 */
class Arrivals : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
        val app = context.applicationContext as TritomiteApp
        val end = goAsync()
        app.scope.launch { try { withTimeoutOrNull(8_000) { app.store.settle(); app.store.arrived() } } finally { end?.finish() } }
    }
}
