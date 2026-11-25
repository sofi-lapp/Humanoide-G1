package ar.habitat.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

// static: la paleta cambia solo al alternar claro/oscuro, no hace falta seguir lecturas finas
val LocalHabitatColors = staticCompositionLocalOf { LightHabitatColors }

object HabitatTheme {
    val colors: HabitatColors
        @Composable
        @ReadOnlyComposable
        get() = LocalHabitatColors.current
}

// El esquema M3 se arma desde los mismos tokens para que NavigationBar, BottomSheet,
// TextField, Checkbox o Badge sigan la paleta sin pasarles colores a mano.
private fun HabitatColors.toColorScheme(dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = primary,
        onSecondary = onPrimary,
        secondaryContainer = primaryContainer,
        onSecondaryContainer = onPrimaryContainer,
        background = surface,
        onBackground = onSurface,
        // M3 surface = tarjetas (blanco en claro); el fondo de pantalla es background
        surface = surfaceContainerLowest,
        onSurface = onSurface,
        surfaceVariant = surfaceContainer,
        onSurfaceVariant = onSurfaceVariant,
        outline = outline,
        outlineVariant = outlineVariant,
        error = error,
        onError = onError,
        errorContainer = errorContainer,
        onErrorContainer = onErrorContainer,
    ).let { scheme ->
        // En claro se dejan los contenedores base de M3 para no alterar el aspecto actual;
        // en oscuro se alinean con la paleta para que menús y diálogos no queden violetas.
        if (!dark) scheme else scheme.copy(
            surfaceContainerLowest = surfaceContainerLowest,
            surfaceContainerLow = surface,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHigh,
            surfaceTint = primary,
        )
    }
}

private val HabitatShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun HabitatTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkHabitatColors else LightHabitatColors
    CompositionLocalProvider(LocalHabitatColors provides colors) {
        MaterialTheme(
            colorScheme = colors.toColorScheme(darkTheme),
            typography = HabitatTypography,
            shapes = HabitatShapes,
            content = content,
        )
    }
}
