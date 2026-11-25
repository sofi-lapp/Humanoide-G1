package ar.habitat.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Contraste WCAG 2.x para los pares de la paleta corregidos: evita que vuelvan a quedar por debajo de AA
class ContrastTest {

    private fun channel(c: Int): Double {
        val v = c / 255.0
        return if (v <= 0.03928) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double {
        val argb = color.toArgb()
        val r = channel((argb shr 16) and 0xFF)
        val g = channel((argb shr 8) and 0xFF)
        val b = channel(argb and 0xFF)
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun ratio(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    private fun assertAtLeast(name: String, fg: Color, bg: Color, min: Double) {
        val r = ratio(fg, bg)
        assertTrue("$name: contraste ${"%.2f".format(r)}:1 < $min:1", r >= min)
    }

    @Test
    fun formulaCoincideConReferencia() {
        // Negro sobre blanco es 21:1 por definición
        assertTrue(ratio(Color.Black, Color.White) in 20.99..21.01)
    }

    @Test
    fun textoSecundarioCumpleAA() {
        assertAtLeast("SlateSubtle/blanco", SlateSubtle, Color.White, 4.5)
        assertAtLeast("SlateSubtle/MdSurface", SlateSubtle, MdSurface, 4.5)
        assertAtLeast("SlateSubtle/MdSurfaceContainer", SlateSubtle, MdSurfaceContainer, 4.5)
        assertAtLeast("SlateMuted/MdSurfaceContainer", SlateMuted, MdSurfaceContainer, 4.5)
    }

    @Test
    fun horaDeAlertaCumpleAA() {
        // Hora en el detalle de alerta (hoja sobre MdSurface)
        assertAtLeast("ScenarioHelpText/MdSurface", ScenarioHelpText, MdSurface, 4.5)
    }

    @Test
    fun elementosNoTextualesCumplen3a1() {
        // Chevron de la tarjeta de alerta sobre blanco
        assertAtLeast("MdOutline/blanco", MdOutline, Color.White, 3.0)
        // Relleno de la barra de avance contra su pista
        assertAtLeast("SteelCardBg/ProgressTrack", SteelCardBg, ProgressTrack, 3.0)
    }
}
