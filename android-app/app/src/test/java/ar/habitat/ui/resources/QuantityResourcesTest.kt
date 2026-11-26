package ar.habitat.ui.resources

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.w3c.dom.Element
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/** XML/format contract only: JVM Android stubs do not implement runtime plural selection. */
@RunWith(Parameterized::class)
class QuantityResourcesTest(
    private val resource: String,
    private val count: Int,
    private val expected: String,
) {
    @Test fun `Spanish quantity preserves grammar and displayed metrics`() {
        val values = File("src/main/res/values")
        val elements = values.listFiles { file -> file.extension == "xml" }!!
            .flatMap { file ->
                val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
                    .documentElement.childNodes
                (0 until nodes.length).mapNotNull { nodes.item(it) as? Element }
            }
        val plural = elements.singleOrNull { it.tagName == "plurals" && it.getAttribute("name") == resource }
        // Legacy fallback makes a regression to the old strings fail on actual Spanish output too.
        val template = if (plural == null) {
            elements.single { it.tagName == "string" && it.getAttribute("name") == resource }.textContent
        } else {
            val quantity = if (count == 1) "one" else "other"
            val items = plural.getElementsByTagName("item")
            (0 until items.length).map { items.item(it) as Element }
                .single { it.getAttribute("quantity") == quantity }.textContent
        }
        val args: Array<Any> = when (resource) {
            "sim_leg_status" -> arrayOf(2.4, count)
            "report_summary" -> arrayOf(73, count)
            else -> arrayOf(count)
        }
        assertEquals("$resource, count=$count", expected, String.format(Locale.forLanguageTag("es"), template, *args))
    }

    companion object {
        @JvmStatic
        @Parameterized.Parameters(name = "{0}[{1}]")
        fun quantities(): List<Array<Any>> = (0..2).flatMap { count ->
            val one = count == 1
            listOf(
                arrayOf<Any>("sim_leg_status", count, "Tramo: 2,4× · $count ${if (one) "pedido" else "pedidos"} de estabilización"),
                arrayOf<Any>("plan_points_count", count, "$count ${if (one) "punto" else "puntos"}"),
                arrayOf<Any>("alerts_active_count", count, "$count ${if (one) "activa" else "activas"}"),
                arrayOf<Any>("alerts_events_count", count, "$count ${if (one) "evento" else "eventos"}"),
                arrayOf<Any>("report_summary", count, "Cobertura evaluada 73% · $count ${if (one) "obstáculo único" else "obstáculos únicos"}"),
                arrayOf<Any>("properties_count", count, "$count ${if (one) "configuración disponible" else "configuraciones disponibles"}"),
                arrayOf<Any>("properties_rooms_count", count, "$count ${if (one) "ambiente" else "ambientes"}"),
                arrayOf<Any>("properties_points_saved", count, "$count ${if (one) "punto guardado" else "puntos guardados"}"),
                arrayOf<Any>("map_rooms_no_scale", count, "$count ${if (one) "ambiente" else "ambientes"}"),
            )
        }
    }
}
