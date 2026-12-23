package org.munassiq.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.munassiq.app.ui.AppScreen
import org.munassiq.app.ui.AppViewModel
import org.munassiq.app.ui.isFirstLaunch
import org.munassiq.app.ui.showMunassiqStartup

class MainActivity : ComponentActivity() {
    private val model:AppViewModel by viewModels()
    override fun attachBaseContext(base:Context) {
        super.attachBaseContext(base.withDisplayLanguage(westernDigits = true))
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appModel = model
        if (savedInstanceState == null) appModel.navigateLink(intent.data)
        val startup = showMunassiqStartup(splash, playIntro = savedInstanceState == null && isFirstLaunch())
        lifecycleScope.launch {
            if (startup != null) {
                startup.awaitAnimation()
                // Let the normal loading screen handle slow or unavailable servers.
                withTimeoutOrNull(3_000) { appModel.state.first { !it.waiting } }
            }
            setContent { AppScreen(appModel) }
        }
    }
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);model.navigateLink(intent.data)}
    override fun onResume(){super.onResume();model.resume()}
}
