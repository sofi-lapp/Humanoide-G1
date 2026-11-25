package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.model.TelemetryFreshness
import ar.habitat.ui.state.HabitatFormatters
import ar.habitat.ui.state.HabitatUiState
import ar.habitat.ui.theme.*
import kotlin.math.roundToInt

// 3 MetricCards: batería, enlace y objetos (App.tsx:1264-1297)
@Composable
fun TelemetryMetricsRow(uiState: HabitatUiState, modifier: Modifier = Modifier) {
    val domain = uiState.domain
    val batteryTone = when {
        domain.battery <= 10 -> MetricTone.Error
        domain.battery <= 20 -> MetricTone.Warning
        else -> MetricTone.Normal
    }
    val (linkText, linkTone) = when {
        !domain.link || uiState.freshness == TelemetryFreshness.Disconnected ->
            "Sin señal" to MetricTone.Error
        uiState.freshness == TelemetryFreshness.Stale ->
            "Antiguo" to MetricTone.Warning
        else -> "Reciente" to MetricTone.Normal
    }
    val obstaclesTone = if (uiState.totalObstacles >= 6) MetricTone.Warning else MetricTone.Normal

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MetricCard(
            icon = Icons.Outlined.BatteryChargingFull,
            label = "Batería",
            value = "${domain.battery}%",
            tone = batteryTone,
            modifier = Modifier.weight(1f),
        )
        MetricCard(
            icon = if (domain.link) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
            label = "Enlace",
            value = linkText,
            tone = linkTone,
            modifier = Modifier.weight(1f),
        )
        MetricCard(
            icon = Icons.Outlined.WarningAmber,
            label = "Objetos",
            value = uiState.totalObstacles.toString(),
            tone = obstaclesTone,
            modifier = Modifier.weight(1f),
        )
    }
}

// Grilla de 6 campos de telemetría (App.tsx:1298-1320)
@Composable
fun TelemetryGrid(uiState: HabitatUiState, modifier: Modifier = Modifier) {
    val domain = uiState.domain
    val ageSec = (uiState.telemetryAgeMs / 1000.0).roundToInt()
    val activeRoom = uiState.activeRoom
    val rows = listOf(
        ("Estado del robot" to domain.robot.label) to
            ("Movimiento" to if (domain.movement) "En avance" else "Detenido"),
        ("Última actualización" to "${HabitatFormatters.formatTime(domain.lastUpdateMs)} · hace $ageSec s") to
            ("Ubicación" to if (domain.location.isBlank() || domain.location == "P") "Punto seguro (P)" else domain.location),
        ("Tiempo del tramo" to if (activeRoom != null) "${"%.1f".format(activeRoom.timeRatio)}× lo previsto" else "—") to
            ("Estabilizaciones" to if (activeRoom != null) "${activeRoom.stabilizationRequests} en el tramo" else "—"),
    )
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            rows.forEach { (left, right) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    TelemetryCell(left.first, left.second, Modifier.weight(1f))
                    TelemetryCell(right.first, right.second, Modifier.weight(1f))
                }
            }
        }
    }
}

// Etiqueta ≥12sp y valor ≥14sp para lectura a distancia de brazo
@Composable
private fun TelemetryCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            fontSize = 12.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.ExtraBold,
            color = HabitatTheme.colors.onSurface,
        )
    }
}
