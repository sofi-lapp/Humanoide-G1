package ar.habitat.ui.components

import ar.habitat.ui.state.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.model.TelemetryFreshness
import ar.habitat.ui.state.HabitatFormatters
import ar.habitat.ui.state.HabitatUiState
import ar.habitat.ui.theme.*
import kotlin.math.roundToInt

// 3 MetricCards: batería, enlace y objetos del ambiente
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
            R.string.metric_link_none to MetricTone.Error
        uiState.freshness == TelemetryFreshness.Stale ->
            R.string.metric_link_stale to MetricTone.Warning
        else -> R.string.metric_link_recent to MetricTone.Normal
    }
    // La regla es por ambiente (6+ obstáculos únicos en UNO lo vuelve desfavorable), nunca la suma de la inspección.
    val obstacles = uiState.roomObstacles
    val obstaclesTone = if (obstacles.unfavorable) MetricTone.Warning else MetricTone.Normal

    // Con fuente grande las tres tarjetas pasan a una columna de filas (antes scrolleaban de costado y quedaban cortadas).
    val largeText = isLargeFont()
    val battery = stringResource(R.string.percent_value, domain.battery)
    if (largeText) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            MetricCard(Icons.Outlined.BatteryChargingFull, stringResource(R.string.metric_battery), battery, Modifier.fillMaxWidth(), batteryTone, inline = true)
            MetricCard(
                if (domain.link) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                stringResource(R.string.metric_link), stringResource(linkText), Modifier.fillMaxWidth(), linkTone, inline = true,
            )
            MetricCard(Icons.Outlined.WarningAmber, stringResource(R.string.metric_room_objects), obstacles.count.toString(), Modifier.fillMaxWidth(), obstaclesTone, inline = true)
        }
        return
    }
    Row(
        modifier = modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        MetricCard(
            icon = Icons.Outlined.BatteryChargingFull,
            label = stringResource(R.string.metric_battery),
            value = battery,
            tone = batteryTone,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        MetricCard(
            icon = if (domain.link) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
            label = stringResource(R.string.metric_link),
            value = stringResource(linkText),
            tone = linkTone,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
        MetricCard(
            icon = Icons.Outlined.WarningAmber,
            label = stringResource(R.string.metric_room_objects),
            value = obstacles.count.toString(),
            tone = obstaclesTone,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

// Grilla de 6 campos de telemetría
@Composable
fun TelemetryGrid(uiState: HabitatUiState, modifier: Modifier = Modifier) {
    val domain = uiState.domain
    val ageSec = (uiState.telemetryAgeMs / 1000.0).roundToInt()
    val activeRoom = uiState.activeRoom
    val none = stringResource(R.string.value_none)
    val movement = stringResource(if (domain.movement) R.string.telemetry_moving else R.string.telemetry_stopped)
    val lastUpdate = stringResource(
        R.string.telemetry_last_update_value, HabitatFormatters.formatTime(domain.lastUpdateMs), ageSec,
    )
    val location = if (domain.location.isBlank() || domain.location == "P") {
        stringResource(R.string.telemetry_safe_point)
    } else {
        domain.location
    }
    val legTime = activeRoom?.let { stringResource(R.string.telemetry_leg_time_value, it.timeRatio) } ?: none
    val stabilizations = activeRoom?.let {
        stringResource(R.string.telemetry_stabilizations_value, it.stabilizationRequests)
    } ?: none
    val rows = listOf(
        (stringResource(R.string.telemetry_robot_state) to domain.robot.label.ui()) to
            (stringResource(R.string.telemetry_movement) to movement),
        (stringResource(R.string.telemetry_last_update) to lastUpdate) to
            (stringResource(R.string.telemetry_location) to location),
        (stringResource(R.string.telemetry_leg_time) to legTime) to
            (stringResource(R.string.telemetry_stabilizations) to stabilizations),
    )
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(Spacing.lg),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            val largeText = isLargeFont()
            rows.forEach { (left, right) ->
                if (largeText) {
                    // Una celda por fila: en media columna los rótulos largos se partían en medio de la palabra.
                    TelemetryCell(left.first, left.second, Modifier.fillMaxWidth())
                    TelemetryCell(right.first, right.second, Modifier.fillMaxWidth())
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        TelemetryCell(left.first, left.second, Modifier.weight(1f))
                        TelemetryCell(right.first, right.second, Modifier.weight(1f))
                    }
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
            text = label,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(Spacing.xs))
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            color = HabitatTheme.colors.onSurface,
        )
    }
}
