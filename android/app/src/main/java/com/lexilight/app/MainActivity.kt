package com.lexilight.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.lexilight.app.data.remote.SupabaseModule
import com.lexilight.app.feature.nav.AppNav
import com.lexilight.app.feature.reminder.ReminderScheduler
import com.lexilight.app.theme.LexiTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        ReminderScheduler.ensureChannel(this)
        val darkPrefs = getSharedPreferences("lexilight_ui", MODE_PRIVATE)
        var darkTheme = darkPrefs.getBoolean("dark_theme", false)
        var fontScale = com.lexilight.app.theme.normalizeFontScale(darkPrefs.getFloat("font_scale", com.lexilight.app.theme.DEFAULT_FONT_SCALE))

        // 回到前台时触发一次增量同步
        lifecycle.addObserver(LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START) {
                SupabaseModule.syncManager.syncAuto()
                com.lexilight.app.core.RemoteConfigManager.refresh()
                com.lexilight.app.core.AppUpdater.checkAsync()
            }
        })

        setContent {
            var isDark by remember { mutableStateOf(darkTheme) }
            var scale by remember { mutableStateOf(fontScale) }
            LexiTheme(darkTheme = isDark, fontScale = scale) {
                AppNav(
                    darkTheme = isDark,
                    onToggleTheme = {
                        isDark = !isDark
                        darkTheme = isDark
                        darkPrefs.edit().putBoolean("dark_theme", isDark).apply()
                    },
                    fontScale = scale,
                    onFontScaleChange = { next ->
                        val fixed = com.lexilight.app.theme.normalizeFontScale(next)
                        scale = fixed
                        fontScale = fixed
                        darkPrefs.edit().putFloat("font_scale", fixed).apply()
                    }
                )
            }
        }
    }
}
