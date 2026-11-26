package ar.habitat.ui.theme

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/** Grilla 4/8 de DESIGN.md §2.3. Nada de 5, 6, 10, 14 ni 18 sueltos en pantallas. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val xxxl = 32.dp

    /** Gutter lateral de pantalla y de hojas. */
    val screen = xl
}

/** Tamaños de ícono de DESIGN.md §2.5. */
object IconSize {
    val inline = 16.dp
    val action = 18.dp
    val row = 22.dp
    val bar = 24.dp
    val hero = 32.dp
}

/** Umbral único de "fuente grande": por encima las filas de 2+ elementos pasan a columna. */
const val LargeFontScale = 1.15f

@Composable
@ReadOnlyComposable
fun isLargeFont(): Boolean = LocalConfiguration.current.fontScale > LargeFontScale

/** Relleno estándar de las listas de pantalla: mismo gutter que la TopBar, así los bordes izquierdos alinean. */
val ScreenContentPadding = PaddingValues(start = Spacing.screen, end = Spacing.screen, top = Spacing.lg, bottom = Spacing.xxl)
