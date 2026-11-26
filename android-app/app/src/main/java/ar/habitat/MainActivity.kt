package ar.habitat

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ar.habitat.model.Screen
import ar.habitat.ui.HabitatApp
import ar.habitat.ui.notifications.AndroidAlertNotifier
import ar.habitat.ui.state.HabitatViewModel
import ar.habitat.ui.theme.HabitatTheme

class MainActivity : ComponentActivity() {
    private val viewModel: HabitatViewModel by viewModels { HabitatViewModel.Factory }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = android.graphics.Color.TRANSPARENT,
                darkScrim = android.graphics.Color.TRANSPARENT,
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = android.graphics.Color.TRANSPARENT,
                darkScrim = android.graphics.Color.TRANSPARENT,
            ),
        )
        // Si se recrea (rotación), el intent original no se vuelve a procesar: no pisa la navegación del operador.
        if (savedInstanceState == null) handleNotificationIntent(intent)
        setContent {
            HabitatTheme {
                HabitatApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNotificationIntent(intent)
    }

    /** Tocar la notificación de alerta crítica abre la pantalla Alertas. */
    private fun handleNotificationIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(AndroidAlertNotifier.EXTRA_OPEN_ALERTS, false) == true) {
            viewModel.navigate(Screen.Alerts)
            intent.removeExtra(AndroidAlertNotifier.EXTRA_OPEN_ALERTS)
        }
    }
}
