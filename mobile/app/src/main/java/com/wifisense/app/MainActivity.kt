package com.wifisense.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import com.wifisense.app.ui.navigasi.WiFiSenseNavigasi
import com.wifisense.app.ui.theme.WiFiSenseTheme

/** Satu-satunya Activity; seluruh layar dibuat dengan Compose. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Header biru → ikon status bar putih; bottom nav putih → ikon navigasi gelap.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val container = (application as WiFiSenseApp).container
        setContent {
            WiFiSenseTheme {
                WiFiSenseNavigasi(container)
            }
        }
    }
}
