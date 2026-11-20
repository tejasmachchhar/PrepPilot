package com.preppilot.app

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.preppilot.app.ui.AppViewModel
import com.preppilot.app.ui.PrepPilotRoot
import com.preppilot.app.ui.components.LoadingState
import com.preppilot.app.ui.viewModelFactory
import com.preppilot.app.ui.isDark
import com.preppilot.app.ui.theme.PrepPilotTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val appVm: AppViewModel = viewModel(
                factory = viewModelFactory { AppViewModel(context.applicationContext as Application) },
            )
            val settings by appVm.settings.collectAsStateWithLifecycle()
            val ready by appVm.ready.collectAsStateWithLifecycle()
            val dark = settings.isDark(isSystemInDarkTheme())

            PrepPilotTheme(darkTheme = dark) {
                Surface(Modifier.fillMaxSize()) {
                    if (ready) {
                        PrepPilotRoot(appVm)
                    } else {
                        LoadingState("Opening your plans…")
                    }
                }
            }
        }
    }
}
