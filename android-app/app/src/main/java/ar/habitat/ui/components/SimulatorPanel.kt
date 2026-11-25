package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.domain.DomainAction
import ar.habitat.ui.state.HabitatUiState
import ar.habitat.ui.theme.*

// "Simulador de pruebas" plegable (App.tsx:1321-1406)
@Composable
fun SimulatorPanel(
    uiState: HabitatUiState,
    onToggle: () -> Unit,
    onDispatch: (DomainAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val domain = uiState.domain
    Column(modifier = modifier.fillMaxWidth()) {
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(16.dp),
            color = HabitatTheme.colors.simulatorSurface,
            border = BorderStroke(1.dp, HabitatTheme.colors.simulatorBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = HabitatTheme.colors.textHelp,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = stringResource(R.string.mission_simulator_toggle),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HabitatTheme.colors.textHelp,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = HabitatTheme.colors.textHelp,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(if (uiState.showSimulator) 180f else 0f),
                )
            }
        }

        if (uiState.showSimulator) {
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = HabitatTheme.colors.simulatorSurface,
                border = BorderStroke(1.dp, HabitatTheme.colors.simulatorBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = HabitatTheme.colors.surfaceContainerLowest,
                    ) {
                        Text(
                            text = stringResource(R.string.mission_simulator_notice),
                            fontSize = 11.sp,
                            lineHeight = 16.sp,
                            color = HabitatTheme.colors.textHelp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    val hasActive = uiState.activeMission != null
                    val online = domain.link
                    SimButtonRow(
                        left = SimAction("Simular caída", hasActive, true) {
                            onDispatch(DomainAction.SimulateFall)
                        },
                        right = SimAction(
                            if (domain.rejectNext) "Rechazo preparado" else "Rechazar próxima orden",
                            !domain.rejectNext,
                        ) {
                            onDispatch(DomainAction.RejectNext)
                        },
                    )
                    SimButtonRow(
                        left = SimAction(
                            if (online) "Cortar enlace" else "Reconectar",
                            true,
                            borderColor = HabitatTheme.colors.outline,
                        ) {
                            onDispatch(DomainAction.SetNetwork(!online))
                        },
                        right = SimAction("Batería 20%", online) {
                            onDispatch(DomainAction.SetBattery(20))
                        },
                    )
                    SimButtonRow(
                        left = SimAction("Batería 10%", online) {
                            onDispatch(DomainAction.SetBattery(10))
                        },
                        right = SimAction("Batería 0%", online) {
                            onDispatch(DomainAction.SetBattery(0))
                        },
                    )
                    SimButtonRow(
                        left = SimAction("Batería 100%", online) {
                            onDispatch(DomainAction.SetBattery(100))
                        },
                        right = SimAction("Bloquear paso", hasActive && online) {
                            onDispatch(DomainAction.BlockPath)
                        },
                    )
                    SimButtonRow(
                        left = SimAction("Demora 2,1×", hasActive && online) {
                            onDispatch(DomainAction.SetTimeRatio(2.1f))
                        },
                        right = SimAction("Estabilización", hasActive && online) {
                            onDispatch(DomainAction.RequestStabilization)
                        },
                    )
                    SimButtonRow(
                        left = SimAction("Resolver causa", hasActive && online) {
                            onDispatch(DomainAction.ResolveCause)
                        },
                        right = null,
                    )
                    uiState.activeRoom?.let { room ->
                        Text(
                            text = "Tramo: ${"%.1f".format(room.timeRatio)}× · ${room.stabilizationRequests} pedidos de estabilización",
                            fontSize = 11.sp,
                            color = HabitatTheme.colors.textMuted,
                        )
                    }
                }
            }
        }
    }
}

private data class SimAction(
    val label: String,
    val enabled: Boolean,
    val danger: Boolean = false,
    // null = borde de tarjeta del tema (la data class no puede leer el tema)
    val borderColor: Color? = null,
    val onClick: () -> Unit,
)

@Composable
private fun SimButtonRow(left: SimAction, right: SimAction?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SimChipButton(action = left, modifier = Modifier.weight(1f))
        if (right != null) {
            SimChipButton(action = right, modifier = Modifier.weight(1f))
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun SimChipButton(action: SimAction, modifier: Modifier = Modifier) {
    val border = if (action.danger) HabitatTheme.colors.error else action.borderColor ?: HabitatTheme.colors.cardBorder
    val fg = if (action.danger) HabitatTheme.colors.onErrorContainer else HabitatTheme.colors.onSurface
    Surface(
        onClick = action.onClick,
        enabled = action.enabled,
        shape = RoundedCornerShape(12.dp),
        color = HabitatTheme.colors.surfaceContainerLowest.copy(alpha = if (action.enabled) 1f else 0.55f),
        border = BorderStroke(1.dp, border.copy(alpha = if (action.enabled) 1f else 0.4f)),
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = action.label,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = fg.copy(alpha = if (action.enabled) 1f else 0.4f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
