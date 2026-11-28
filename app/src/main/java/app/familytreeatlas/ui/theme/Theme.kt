package app.familytreeatlas.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

// Placeholder brand colors (forest green). Final palette comes with the app icon (phase 5).
private val LightColors = lightColorScheme(
    primary = Color(0xFF3B6939),
    secondary = Color(0xFF53634E),
    tertiary = Color(0xFF7A5900),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFA1D39A),
    secondary = Color(0xFFBACBB2),
    tertiary = Color(0xFFF2BF48),
)

@Composable
fun FamilyTreeAtlasTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Material You colors from the wallpaper on Android 12+.
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}
