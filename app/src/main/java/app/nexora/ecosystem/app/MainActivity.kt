package app.nexora.ecosystem.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.nexora.ecosystem.core.data.AppSettings
import app.nexora.ecosystem.ui.theme.NexoraTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }

        val appContainer = (application as NexoraApplication).container

        setContent {
            val settings by appContainer.settingsRepository.settings.collectAsStateWithLifecycle(
                initialValue = AppSettings()
            )
            NexoraTheme(
                themeMode = settings.themeMode,
                qualityTier = settings.qualityTier,
                reducedMotion = settings.reducedMotion
            ) {
                NexoraAppShell(
                    container = appContainer,
                    settings = settings
                )
            }
        }
    }
}
