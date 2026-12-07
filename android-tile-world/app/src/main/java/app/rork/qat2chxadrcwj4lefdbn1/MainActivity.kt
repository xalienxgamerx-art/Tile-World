package app.rork.qat2chxadrcwj4lefdbn1

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import app.rork.qat2chxadrcwj4lefdbn1.ui.TileWorldScreen
import app.rork.qat2chxadrcwj4lefdbn1.ui.theme.AppTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            AppTheme {
                Surface(
                    modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFF0D1520)),
                    color = androidx.compose.ui.graphics.Color(0xFF0D1520),
                ) {
                    TileWorldScreen()
                }
            }
        }
    }
}
