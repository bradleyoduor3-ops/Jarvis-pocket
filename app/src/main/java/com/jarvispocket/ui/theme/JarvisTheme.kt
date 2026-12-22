package com.jarvispocket.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Navy = Color(0xFF071321)
private val Cyan = Color(0xFF48D8F2)

@Composable
fun JarvisTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (darkTheme) {
            darkColorScheme(primary = Cyan, secondary = Color(0xFF8BE8F8), background = Navy, surface = Color(0xFF102338))
        } else {
            lightColorScheme(
                primary = Color(0xFF007D9E),
                secondary = Color(0xFF276F94),
                background = Color(0xFFF4F8FC),
                surface = Color.White
            )
        },
        content = content
    )
}
