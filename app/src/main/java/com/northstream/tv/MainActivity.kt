package com.northstream.tv

import android.content.pm.ActivityInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.SurfaceDefaults
import com.northstream.tv.ui.DeviceForm
import com.northstream.tv.ui.NorthStreamApp
import com.northstream.tv.ui.deviceForm
import com.northstream.tv.ui.mobile.NorthStreamMobileApp
import com.northstream.tv.ui.mobile.NorthStreamMobileTheme
import com.northstream.tv.ui.theme.NorthStreamTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // One APK, two layouts: a television keeps the receiver UI in landscape with the system
        // bars hidden, while a phone gets the touch UI and is free to rotate.
        val form = deviceForm()
        val television = form == DeviceForm.TELEVISION
        val insets = WindowInsetsControllerCompat(window, window.decorView)
        if (television) {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            insets.hide(WindowInsetsCompat.Type.systemBars())
            insets.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else {
            WindowCompat.setDecorFitsSystemWindows(window, true)
            insets.show(WindowInsetsCompat.Type.systemBars())
            insets.isAppearanceLightStatusBars = false
            insets.isAppearanceLightNavigationBars = false
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }

        val container = (application as NorthStreamApplication).container

        setContent {
            if (television) {
                NorthStreamTheme {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        colors = SurfaceDefaults.colors(
                            containerColor = MaterialTheme.colorScheme.background,
                            contentColor = MaterialTheme.colorScheme.onBackground,
                        ),
                    ) {
                        NorthStreamApp(container)
                    }
                }
            } else {
                NorthStreamMobileTheme {
                    NorthStreamMobileApp(container)
                }
            }
        }
    }
}
