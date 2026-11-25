package ar.habitat.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

// Contraste WCAG 2.x de los pares clave en la paleta clara y la oscura: evita que queden por debajo de AA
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

    private val paletas = listOf("claro" to LightHabitatColors, "oscuro" to DarkHabitatColors)

    // Corre la misma aserción sobre ambas paletas: el modo oscuro no puede bajar de AA
    private fun enAmbas(min: Double, vararg pares: Pair<String, (HabitatColors) -> Pair<Color, Color>>) {
        paletas.forEach { (modo, p) ->
            pares.forEach { (nombre, par) ->
                val (fg, bg) = par(p)
                assertAtLeast("$modo · $nombre", fg, bg, min)
            }
        }
    }

    @Test
    fun textoPrincipalCumpleAA() = enAmbas(
        4.5,
        "onSurface/surface" to { it.onSurface to it.surface },
        // Texto de ayuda en campos vacíos y tarjeta «Completadas»: no llegaban a AA en claro
        "placeholder/tarjeta" to { it.placeholder to it.surfaceContainerLowest },
        "estadística" to { it.onAccentStrong to it.accentStrong },
        "onSurface/tarjeta" to { it.onSurface to it.surfaceContainerLowest },
        "ink/tarjeta" to { it.ink to it.surfaceContainerLowest },
        "ink/hoja conexión" to { it.ink to it.connectSheet },
        "primary/surface" to { it.primary to it.surface },
        "primary/tarjeta" to { it.primary to it.surfaceContainerLowest },
    )

    @Test
    fun textoSecundarioCumpleAA() = enAmbas(
        4.5,
        "onSurfaceVariant/surface" to { it.onSurfaceVariant to it.surface },
        "onSurfaceVariant/surfaceContainer" to { it.onSurfaceVariant to it.surfaceContainer },
        "textSubtle/tarjeta" to { it.textSubtle to it.surfaceContainerLowest },
        "textSubtle/surface" to { it.textSubtle to it.surface },
        "textSubtle/surfaceContainer" to { it.textSubtle to it.surfaceContainer },
        "textMuted/surfaceContainer" to { it.textMuted to it.surfaceContainer },
        "textMuted/tarjeta" to { it.textMuted to it.surfaceContainerLowest },
        "textLabel/tarjeta" to { it.textLabel to it.surfaceContainerLowest },
    )

    @Test
    fun horaDeAlertaCumpleAA() = enAmbas(
        // Hora en el detalle de alerta (hoja sobre surface) y ayuda del escenario
        4.5,
        "textHelp/surface" to { it.textHelp to it.surface },
        "textHelp/infoContainer" to { it.textHelp to it.infoContainer },
    )

    @Test
    fun estadosCumplenAA() = enAmbas(
        4.5,
        "advertencia banner" to { it.onWarningBanner to it.warningBanner },
        "advertencia tarjeta" to { it.onWarningBanner to it.warningCard },
        "advertencia pill" to { it.onWarningContainer to it.warningContainer },
        "advertencia acento/tarjeta" to { it.warningAccent to it.surfaceContainerLowest },
        "error pill" to { it.onErrorContainer to it.errorContainer },
        "error banner" to { it.onErrorBanner to it.errorContainer },
        "error ícono/tarjeta" to { it.errorIcon to it.surfaceContainerLowest },
        "error suave" to { it.onErrorSoft to it.errorSoft },
        "éxito pill" to { it.onSuccessContainer to it.successContainer },
        "éxito banner" to { it.onSuccessBanner to it.successBanner },
        "botón primario" to { it.onPrimary to it.primary },
        "botón peligro" to { it.onError to it.error },
        "crítico" to { it.onCritical to it.critical },
        "badge de alertas" to { it.onErrorBadge to it.errorBadge },
        "hero" to { it.onHero to it.heroSurface },
        "veredicto desfavorable" to { it.onHero to it.warningStrong },
        "ícono sobre ámbar" to { it.onWarning to it.warning },
    )

    @Test
    fun elementosNoTextualesCumplen3a1() = enAmbas(
        3.0,
        // Chevron de la tarjeta de alerta sobre la tarjeta
        "outline/tarjeta" to { it.outline to it.surfaceContainerLowest },
        // Relleno de la barra de avance contra su pista
        "avance/pista" to { it.accentStrong to it.progressTrack },
        "ícono error/contenedor" to { it.errorIcon to it.errorIconContainer },
        "ícono advertencia/tarjeta" to { it.warningAccent to it.warningCard },
    )

    @Test
    fun estadosSeDistinguenEntreSi() {
        // Éxito, advertencia y error deben diferir en tono (no solo en brillo) en ambas paletas
        paletas.forEach { (modo, p) ->
            val tonos = listOf(
                "éxito" to hue(p.onSuccessContainer),
                "advertencia" to hue(p.warning),
                "error" to hue(p.errorIcon),
            )
            for (i in tonos.indices) for (j in i + 1 until tonos.size) {
                val d = abs(tonos[i].second - tonos[j].second).let { min(it, 360 - it) }
                assertTrue("$modo · ${tonos[i].first} vs ${tonos[j].first}: Δtono $d°", d >= 30)
            }
        }
    }

    private fun hue(color: Color): Double {
        val r = color.red.toDouble()
        val g = color.green.toDouble()
        val b = color.blue.toDouble()
        val mx = max(r, max(g, b))
        val mn = min(r, min(g, b))
        val d = mx - mn
        if (d == 0.0) return 0.0
        val h = when (mx) {
            r -> ((g - b) / d).mod(6.0)
            g -> (b - r) / d + 2
            else -> (r - g) / d + 4
        }
        return h * 60
    }
}
