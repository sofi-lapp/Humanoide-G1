package ar.habitat.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val HabitatColorScheme = lightColorScheme(
    primary = MdPrimary,
    onPrimary = MdOnPrimary,
    primaryContainer = MdPrimaryContainer,
    onPrimaryContainer = MdOnPrimaryContainer,
    secondary = MdPrimary,
    onSecondary = MdOnPrimary,
    secondaryContainer = MdPrimaryContainer,
    onSecondaryContainer = MdOnPrimaryContainer,
    background = MdSurface,
    onBackground = MdOnSurface,
    surface = Color.White,
    onSurface = MdOnSurface,
    surfaceVariant = MdSurfaceContainer,
    onSurfaceVariant = MdOnSurfaceVariant,
    outline = MdOutline,
    outlineVariant = MdOutlineVariant,
    error = ErrorDanger,
    onError = Color.White,
    errorContainer = ErrorPillBg,
    onErrorContainer = ErrorDangerDark,
)

private val HabitatShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun HabitatTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = HabitatColorScheme,
        typography = HabitatTypography,
        shapes = HabitatShapes,
        content = content,
    )
}
