package org.anubisblack.assistral

import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.viewmodel.compose.viewModel
import org.anubisblack.assistral.ui.cabin.CabinScreen
import org.anubisblack.assistral.ui.theme.AnubisTheme
import org.anubisblack.assistral.vm.CabinViewModel

/**
 * FragmentActivity (no ComponentActivity) porque BiometricPrompt la requiere.
 * Los resultados de STT y del selector de archivos se manejan con Activity Result API dentro de
 * Compose: se acabó `onActivityResult` y el campo estático al ViewModel.
 */
class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Interfaz siempre oscura: forzar iconos claros en las barras aunque el sistema esté en modo claro.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        setContent {
            AnubisTheme {
                val vm: CabinViewModel = viewModel()
                CabinScreen(vm)
            }
        }
    }
}
