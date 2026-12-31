package com.l0gic0l.tritomite

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.ui.platform.createLifecycleAwareWindowRecomposer
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.l0gic0l.tritomite.client.Jobs
import com.l0gic0l.tritomite.ui.AppModel
import com.l0gic0l.tritomite.ui.Shell
import com.l0gic0l.tritomite.ui.motion.AnimationSpeed

class MainActivity : ComponentActivity() {
    private val model by viewModels<AppModel> { viewModelFactory { initializer { AppModel(application as TritomiteApp) } } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) asked(intent)
        AnimationSpeed.refresh(this)
        // The same recomposer setContent would make, except that animations run at the app's own speed.
        val recomposer = window.decorView.createLifecycleAwareWindowRecomposer(AnimationSpeed, lifecycle)
        setContent(parent = recomposer) { Shell(model) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        asked(intent)
    }

    private fun asked(intent: Intent) = model.ask(intent.getStringArrayExtra(Jobs.PART).orEmpty().toList())

    override fun onStart() {
        super.onStart()
        AnimationSpeed.refresh(this)
    }
}
