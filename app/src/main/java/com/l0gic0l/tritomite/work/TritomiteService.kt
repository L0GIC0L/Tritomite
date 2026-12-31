package com.l0gic0l.tritomite.work

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.Process
import com.l0gic0l.tritomite.TritomiteApp
import com.l0gic0l.tritomite.client.IAnswer
import com.l0gic0l.tritomite.client.ITritomite
import kotlinx.coroutines.launch

/**
 * The door for the other apps. Any app can knock, but only those with the same signature get in. That is looked up at each
 * call, and not left to a permission: Android would not give a permission to an app that was installed before this one made it.
 */
class TritomiteService : Service() {
    private val app get() = application as TritomiteApp

    private val door = object : ITritomite.Stub() {
        /** The name of the app that calls, if it may. */
        private fun guest(): String {
            val uid = Binder.getCallingUid()
            if (uid != Process.myUid() && packageManager.checkSignatures(uid, Process.myUid()) != PackageManager.SIGNATURE_MATCH) throw SecurityException("Tritomite only works for apps with its own signature")
            return packageManager.getPackagesForUid(uid)?.firstOrNull() ?: "?"
        }

        override fun state(): Bundle {
            guest()
            // Perhaps a download has ended while nobody looked.
            app.scope.launch { app.store.settle() }
            return app.desk.state()
        }

        override fun work(job: String?, settings: Bundle?, input: ParcelFileDescriptor?, output: ParcelFileDescriptor?, answer: IAnswer?) {
            val who = try { guest() } catch (e: SecurityException) { input?.close(); output?.close(); throw e }
            app.desk.begin(who, job.orEmpty(), settings ?: Bundle(), input, output, answer ?: return)
        }

        override fun stop(answer: IAnswer?) { guest(); app.desk.stop(answer ?: return) }
    }

    override fun onBind(intent: Intent?): IBinder = door

    /** The last app has hung up, so the memory is needed elsewhere. */
    override fun onUnbind(intent: Intent?): Boolean { app.scope.launch { app.desk.close() }; return false }
}
