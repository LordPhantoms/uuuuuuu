package com.agon.app.ui.theme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
private val Dark = darkColorScheme(primary = Color(0xFFFF2929), onPrimary = Color.White, secondary = Color(0xFFFF4545), background = Color(0xFF080808), onBackground = Color.White, surface = Color(0xFF171717), onSurface = Color.White, surfaceVariant = Color(0xFF242424), onSurfaceVariant = Color(0xFFA0A0A0), outline = Color(0xFF606060))
private val Light = lightColorScheme(primary = Color(0xFFB80000), onPrimary = Color.White, secondary = Color(0xFFD32020), background = Color(0xFFF8F8F8), onBackground = Color(0xFF101010), surface = Color.White, onSurface = Color(0xFF101010))
@Composable fun AgonAppTheme(darkTheme: Boolean = true, dynamicColor: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (darkTheme) Dark else Light, content = content)
}
