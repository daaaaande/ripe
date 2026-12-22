package app.gblab

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import app.gblab.ui.AdaptiveShell
import app.gblab.ui.AppTheme

class MainActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val vm: AppViewModel = viewModel()
            LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
            val wide = calculateWindowSizeClass(this).widthSizeClass != WindowWidthSizeClass.Compact
            AppTheme(vm.settings.theme) {
                Surface(color = MaterialTheme.colorScheme.background) { AdaptiveShell(vm, wide) }
            }
        }
    }
}
