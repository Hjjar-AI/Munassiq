package org.munassiq.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import org.munassiq.app.ui.AppScreen
import org.munassiq.app.ui.AppViewModel

class MainActivity : ComponentActivity() {
    private val model:AppViewModel by viewModels()
    override fun attachBaseContext(base:Context) {
        super.attachBaseContext(base.withDisplayLanguage())
    }
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);enableEdgeToEdge();setContent{AppScreen(model)};if(savedInstanceState==null)model.navigateLink(intent.data)}
    override fun onNewIntent(intent:Intent){super.onNewIntent(intent);setIntent(intent);model.navigateLink(intent.data)}
    override fun onResume(){super.onResume();model.refresh()}
}
