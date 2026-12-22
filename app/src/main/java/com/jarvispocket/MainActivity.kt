package com.jarvispocket

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.jarvispocket.ui.JarvisApp
import com.jarvispocket.ui.theme.JarvisTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = getSharedPreferences("jarvis-settings", MODE_PRIVATE)
        setContent {
            val systemDarkTheme = isSystemInDarkTheme()
            var darkTheme by remember {
                mutableStateOf(settings.getBoolean("dark_theme", systemDarkTheme))
            }
            JarvisTheme(darkTheme) {
                JarvisApp(darkTheme = darkTheme) { selected ->
                    darkTheme = selected
                    settings.edit().putBoolean("dark_theme", selected).apply()
                }
            }
        }
    }
}
