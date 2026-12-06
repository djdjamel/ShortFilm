package com.shortfilm.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.shortfilm.app.navigation.ShortFilmAppShell
import com.shortfilm.core.designsystem.theme.ShortFilmTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var requestedRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedRoute = intent?.getStringExtra(EXTRA_START_ROUTE)
        enableEdgeToEdge()
        setContent {
            ShortFilmTheme {
                ShortFilmAppShell(
                    externalRouteRequest = requestedRoute,
                    onExternalRouteConsumed = { requestedRoute = null }
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_START_ROUTE)?.let { route ->
            requestedRoute = route
        }
    }

    companion object {
        const val EXTRA_START_ROUTE = "start_route"
    }
}
