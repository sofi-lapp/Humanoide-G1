package ar.habitat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import ar.habitat.ui.HabitatApp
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
        setContent {
            HabitatTheme {
                HabitatApp(viewModel = viewModel)
            }
        }
    }
}
