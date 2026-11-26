package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.domain.DomainAction
import ar.habitat.ui.state.HabitatUiState
import ar.habitat.ui.theme.*

// "Simulador de pruebas" plegable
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
            shape = MaterialTheme.shapes.medium,
            color = HabitatTheme.colors.simulatorSurface,
            border = BorderStroke(1.dp, HabitatTheme.colors.simulatorBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.lg),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Tune,
                        contentDescription = null,
                        tint = HabitatTheme.colors.textHelp,
                        modifier = Modifier.size(IconSize.inline),
                    )
                    Text(
                        text = stringResource(R.string.mission_simulator_toggle),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = HabitatTheme.colors.textHelp,
                    )
                }
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = HabitatTheme.colors.textHelp,
                    modifier = Modifier
                        .size(IconSize.action)
                        .rotate(if (uiState.showSimulator) 180f else 0f),
                )
            }
        }

        if (uiState.showSimulator) {
            Spacer(modifier = Modifier.height(Spacing.md))
            Surface(
                shape = MaterialTheme.shapes.large,
                color = HabitatTheme.colors.simulatorSurface,
                border = BorderStroke(1.dp, HabitatTheme.colors.simulatorBorder),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = HabitatTheme.colors.surfaceContainerLowest,
                    ) {
                        Text(
                            text = stringResource(R.string.mission_simulator_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = HabitatTheme.colors.textHelp,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                    val hasActive = uiState.activeMission != null
                    val online = domain.link
                    SimButtonRow(
                        left = SimAction(stringResource(R.string.sim_fall), hasActive, true) {
                            onDispatch(DomainAction.SimulateFall)
                        },
                        right = SimAction(
                            stringResource(if (domain.rejectNext) R.string.sim_reject_armed else R.string.sim_reject_next),
                            !domain.rejectNext,
                        ) {
                            onDispatch(DomainAction.RejectNext)
                        },
                    )
                    SimButtonRow(
                        left = SimAction(
                            stringResource(if (online) R.string.sim_cut_link else R.string.sim_reconnect),
                            true,
                            borderColor = HabitatTheme.colors.outline,
                        ) {
                            onDispatch(DomainAction.SetNetwork(!online))
                        },
                        right = SimAction(stringResource(R.string.sim_battery, 20), online) {
                            onDispatch(DomainAction.SetBattery(20))
                        },
                    )
                    SimButtonRow(
                        left = SimAction(stringResource(R.string.sim_battery, 10), online) {
                            onDispatch(DomainAction.SetBattery(10))
                        },
                        right = SimAction(stringResource(R.string.sim_battery, 0), online) {
                            onDispatch(DomainAction.SetBattery(0))
                        },
                    )
                    SimButtonRow(
                        left = SimAction(stringResource(R.string.sim_battery, 100), online) {
                            onDispatch(DomainAction.SetBattery(100))
                        },
                        right = SimAction(stringResource(R.string.sim_block_path), hasActive && online) {
                            onDispatch(DomainAction.BlockPath)
                        },
                    )
                    SimButtonRow(
                        left = SimAction(stringResource(R.string.sim_delay), hasActive && online) {
                            onDispatch(DomainAction.SetTimeRatio(2.1f))
                        },
                        right = SimAction(stringResource(R.string.sim_stabilization), hasActive && online) {
                            onDispatch(DomainAction.RequestStabilization)
                        },
                    )
                    SimButtonRow(
                        left = SimAction(stringResource(R.string.sim_resolve_cause), hasActive && online) {
                            onDispatch(DomainAction.ResolveCause)
                        },
                        right = null,
                    )
                    uiState.activeRoom?.let { room ->
                        Text(
                            text = pluralStringResource(R.plurals.sim_leg_status, room.stabilizationRequests, room.timeRatio, room.stabilizationRequests),
                            style = MaterialTheme.typography.bodySmall,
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
    // IntrinsicSize.Min: los dos chips miden lo mismo aunque una etiqueta ocupe dos líneas.
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        SimChipButton(action = left, modifier = Modifier.weight(1f).fillMaxHeight())
        if (right != null) {
            SimChipButton(action = right, modifier = Modifier.weight(1f).fillMaxHeight())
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
        shape = MaterialTheme.shapes.small,
        color = HabitatTheme.colors.surfaceContainerLowest.copy(alpha = if (action.enabled) 1f else 0.55f),
        border = BorderStroke(1.dp, border.copy(alpha = if (action.enabled) 1f else 0.4f)),
        modifier = modifier.defaultMinSize(minHeight = 44.dp),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = action.label,
                style = MaterialTheme.typography.labelSmall,
                color = fg.copy(alpha = if (action.enabled) 1f else 0.4f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
