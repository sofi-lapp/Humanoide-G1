package ar.habitat.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Escala tipográfica de la app. Las pantallas usan `MaterialTheme.typography.<rol>` (y `copy()` solo para el peso
 * o el color), nunca un `fontSize` suelto. Mínimos de accesibilidad: texto de lectura ≥ 12 sp y valores de
 * telemetría de 14 sp; los 11 sp quedan para rótulos cortos en mayúsculas.
 *
 * | Rol            | Uso                                                     |
 * |----------------|---------------------------------------------------------|
 * | headlineMedium | título principal de pantalla u hoja (24)                |
 * | headlineSmall  | título de diálogo, porcentaje y punto actual (20)       |
 * | titleLarge     | título de la barra superior (20)                        |
 * | titleMedium    | valor de métrica y títulos de tarjeta destacados (16)   |
 * | titleSmall     | título de tarjeta y valor de telemetría (14)            |
 * | bodyLarge      | texto de lectura principal (14)                         |
 * | bodyMedium     | texto de lectura secundario (13)                        |
 * | bodySmall      | texto de ayuda y metadatos; con `copy` para rótulos (12)|
 * | labelLarge     | texto de botón (13)                                     |
 * | labelMedium    | «eyebrow»: rótulo en minúsculas y sin tracking, no compite con el título (11)       |
 * | labelSmall     | chip, estado y rótulo de métrica (11)                   |
 */
val HabitatTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.7).sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 20.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 16.sp,
        lineHeight = 21.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.25.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.25.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
)

/** Texto que se escribe en un campo: 16 sp como el default de Material, más cómodo para tipear. */
val FieldTextStyle: TextStyle
    @Composable get() = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Normal)

/** Interletrado de los rótulos de marca (encabezado del hero y chip del plano); el resto vive en HabitatTypography. */
object HabitatLetterSpacing {
    val brand = 2.sp
    val badge = 1.sp
}
