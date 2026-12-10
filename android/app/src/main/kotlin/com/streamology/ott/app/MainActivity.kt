package com.streamology.ott.app

import android.app.PictureInPictureParams
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color
import com.streamology.ott.config.BrandConfig

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scheme = darkColorScheme(
            primary = Color(BrandConfig.PRIMARY_COLOR),
            secondary = Color(BrandConfig.ACCENT_COLOR),
            background = Color(BrandConfig.BACKGROUND_COLOR),
            surface = Color(BrandConfig.BACKGROUND_COLOR),
        )
        setContent { MaterialTheme(colorScheme = scheme) { OttNav() } }
    }

    // PiP only while the player screen is showing; ignored on devices without PiP.
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (PlayerState.active && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build())
            }
        }
    }
}

object PlayerState {
    @Volatile var active = false
}
