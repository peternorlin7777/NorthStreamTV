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

        // A recreation (a configuration change the activity does not handle itself, or a restore
        // after process death) is not a start: the shells keep their documented behaviour and
        // compose the profile list again. Only a fresh creation may open the one saved profile by
        // itself, so the decision is taken here and handed to the shell once.
        val coldStart = savedInstanceState == null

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
                        NorthStreamApp(container, autoOpenSingleProfile = coldStart)
                    }
                }
            } else {
                NorthStreamMobileTheme {
                    NorthStreamMobileApp(container, autoOpenSingleProfile = coldStart)
                }
            }
        }
    }
}
