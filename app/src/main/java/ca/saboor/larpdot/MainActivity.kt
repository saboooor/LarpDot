package ca.saboor.larpdot

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import ca.saboor.larpdot.service.CustomIslandWidgets
import ca.saboor.larpdot.ui.theme.LarpDotTheme

class MainActivity : ComponentActivity() {
    private val bindWidgetLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        CustomIslandWidgets.onBindResult(this, result.resultCode, result.data)
    }

    @Deprecated("Handles app widget configure results delivered by AppWidgetHost.startAppWidgetConfigureActivityForResult")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (!CustomIslandWidgets.onActivityResult(this, requestCode, resultCode, data)) {
            super.onActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CustomIslandWidgets.registerBindLauncher(this, bindWidgetLauncher)
        enableEdgeToEdge()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            try {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            } catch (_: Exception) {}
        }

        setContent {
            LarpDotTheme {
                LarpDotApp()
            }
        }
    }

    override fun onDestroy() {
        CustomIslandWidgets.unregisterBindLauncher(this)
        super.onDestroy()
    }
}
