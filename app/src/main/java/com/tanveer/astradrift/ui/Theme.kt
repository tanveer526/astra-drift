package com.tanveer.astradrift.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val DeepSpace = Color(0xFF05030C)
val NebulaViolet = Color(0xFF9C7BFF)
val StarCyan = Color(0xFF6FE6FF)
val StardustGold = Color(0xFFFFC96B)
val Moonlight = Color(0xFFF4EEFF)
val MutedText = Color(0xFF9D93B8)
val PanelInk = Color(0xFF0B0619)

@Composable
fun AstraDriftTheme(content: @Composable () -> Unit) {
    @Suppress("UNUSED_EXPRESSION")
    isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = NebulaViolet,
            secondary = StarCyan,
            tertiary = StardustGold,
            background = DeepSpace,
            surface = PanelInk,
            onPrimary = DeepSpace,
            onSecondary = DeepSpace,
            onBackground = Moonlight,
            onSurface = Moonlight
        ),
        content = content
    )
}
