package ar.habitat.ui.screens

import ar.habitat.ui.state.ui
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.domain.DomainAction
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.*
import ar.habitat.ui.components.*
import ar.habitat.ui.state.HabitatUiState
import ar.habitat.ui.theme.*

@Composable
fun InspectionScreen(
    uiState: HabitatUiState,
    onGoToProperties: () -> Unit,
    onSelectViewedMission: (String) -> Unit,
    onRequestCommand: (Command) -> Unit,
    onToggleSimulator: () -> Unit,
    onDispatchSimulator: (DomainAction) -> Unit,
    onRecoveryPresenceChange: (Boolean) -> Unit,
    onRecoverRobot: () -> Unit,
    onOpenReport: (String) -> Unit,
    modifier: Modifier = Modifier,
    onClearPathPresenceChange: (Boolean) -> Unit = {},
    onClearPath: () -> Unit = {},
) {
    val domain = uiState.domain
    val latest = uiState.latestMission
    val active = uiState.activeMission
    val reversedMissions = domain.missions.asReversed()

    val pulse = rememberInfiniteTransition(label = "movePulse")
    val moveAlpha by pulse.animateFloat(
        initialValue = 0.5f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "moveAlpha",
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.surface),
    ) {
        TopBar(
            title = stringResource(R.string.mission_title),
            eyebrow = latest?.status?.label?.ui() ?: stringResource(R.string.mission_no_active_eyebrow),
            action = {
                if (reversedMissions.isNotEmpty() && latest != null) {
                    ChoiceField(
                        value = latest.property.name,
                        options = reversedMissions.map { it.property.name },
                        onSelect = { idx -> onSelectViewedMission(reversedMissions[idx].id) },
                        enabled = active == null,
                        containerColor = HabitatTheme.colors.surfaceContainerLowest,
                        borderColor = HabitatTheme.colors.cardBorder,
                        textColor = HabitatTheme.colors.primary,
                        cornerRadiusDp = 50,
                        minHeightDp = 48,
                        singleLine = true,
                        modifier = Modifier.width(150.dp),
                    )
                }
            },
        )

        if (latest == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = Spacing.xxl),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(MaterialTheme.shapes.large)
                            .background(HabitatTheme.colors.iconContainerAlt),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = HabitatTheme.colors.onSurface,
                            modifier = Modifier.size(IconSize.hero),
                        )
                    }
                    Spacer(modifier = Modifier.height(Spacing.xl))
                    Text(
                        text = stringResource(R.string.mission_empty_title),
                        style = MaterialTheme.typography.headlineSmall,
                        color = HabitatTheme.colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(Spacing.sm))
                    Text(
                        text = stringResource(R.string.mission_empty_body),
                        style = MaterialTheme.typography.bodyLarge,
                        color = HabitatTheme.colors.textSubtle,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(Spacing.xxl))
                    if (domain.robot == RobotState.Fallen || domain.robot == RobotState.Stopped) {
                        RecoveryGuidance(uiState, onRecoveryPresenceChange, onRecoverRobot)
                    } else {
                        HabitatButton(
                            text = stringResource(R.string.mission_choose_property),
                            onClick = onGoToProperties,
                        )
                    }
                }
            }
            return@Column
        }

        val shownIndex = uiState.shownIndex
        val primaryCmd = if (latest.status == MissionStatus.Running) Command.C02 else Command.C03
        val pauseOrResumeReason = HabitatDomain.disabledReason(
            domain, primaryCmd, uiState.nowMs, CommandArgs(confirmed = true),
        )
        val returnReason = HabitatDomain.disabledReason(
            domain, Command.C05, uiState.nowMs, CommandArgs(confirmed = true),
        )
        val cancelReason = HabitatDomain.disabledReason(
            domain, Command.C04, uiState.nowMs, CommandArgs(confirmed = true),
        )
        // El Scaffold reserva el alto real de la detención global; no hay barra flotante local.
        val currentPointLabel = when {
            latest.status == MissionStatus.Returning -> stringResource(R.string.mission_returning_to_safe_point)
            shownIndex >= latest.property.route.size -> stringResource(R.string.mission_safe_point)
            else -> stringResource(R.string.mission_point_label, shownIndex + 1, latest.property.route[shownIndex])
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = ScreenContentPadding,
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                item(key = "next_action") {
                    NextActionBanner(action = uiState.nextAction)
                }

                if (domain.robot == RobotState.Fallen || domain.robot == RobotState.Stopped) {
                    item(key = "recovery_card") {
                        RecoveryGuidance(uiState, onRecoveryPresenceChange, onRecoverRobot)
                    }
                }

                if (uiState.showClearPath) {
                    item(key = "clear_path") {
                        ClearPathCard(
                            presenceChecked = uiState.clearPathPresenceChecked,
                            actionEnabled = uiState.clearPathPresenceChecked && uiState.canClearPath,
                            onPresenceChange = onClearPathPresenceChange,
                            onClearPath = onClearPath,
                        )
                    }
                }

                item(key = "progress_header") {
                    InspectionProgressHeader(
                        currentPointLabel = currentPointLabel,
                        progress = uiState.progress,
                    )
                }

                // Sin inspección activa la última orden es historia vieja: el aviso de arriba y el informe ya explican el resultado.
                uiState.lastOrder?.takeIf { active != null }?.let { order ->
                    item(key = "last_order") {
                        val tone = when (order.status) {
                            OrderStatus.Pending -> PillTone.Warning
                            OrderStatus.Confirmed -> PillTone.Success
                            OrderStatus.Rejected, OrderStatus.NoResponse -> PillTone.Error
                        }
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = HabitatTheme.colors.surfaceContainerLowest,
                            border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(Spacing.lg)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.mission_last_order),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = HabitatTheme.colors.textMuted,
                                    )
                                    StatusPill(text = order.status.label.ui(), tone = tone)
                                }
                                Spacer(modifier = Modifier.height(Spacing.sm))
                                Text(
                                    text = order.command.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HabitatTheme.colors.onSurface,
                                )
                                val detail = order.reason.ifBlank { order.effect }
                                if (detail.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(Spacing.xs))
                                    Text(
                                        text = if (detail.startsWith("efecto verificado"))
                                            stringResource(R.string.mission_effect_verified) else detail.ui(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HabitatTheme.colors.textSubtle,
                                    )
                                }
                            }
                        }
                    }
                }

                if (active != null) {
                    item(key = "operator_controls") {
                        OperatorControls(
                            missionStatus = latest.status,
                            pauseOrResumeReason = pauseOrResumeReason,
                            returnReason = returnReason,
                            cancelReason = cancelReason,
                            onRequestCommand = onRequestCommand,
                        )
                    }
                } else {
                    // Sin inspección activa los comandos del operador no aplican: en vez de botones apagados
                    // con la misma explicación, se ofrece el próximo paso.
                    item(key = "finished_actions") {
                        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                            HabitatButton(
                                text = stringResource(R.string.mission_new_inspection),
                                onClick = onGoToProperties,
                                modifier = Modifier.fillMaxWidth(),
                                icon = Icons.Outlined.Add,
                            )
                            HabitatButton(
                                text = stringResource(R.string.mission_view_report),
                                onClick = { onOpenReport(latest.id) },
                                modifier = Modifier.fillMaxWidth(),
                                tone = ButtonTone.Secondary,
                                icon = Icons.Outlined.Description,
                            )
                        }
                    }
                }

                item(key = "floor_map") {
                    val effectiveStatus = if (
                        shownIndex >= latest.property.route.size && latest.status != MissionStatus.Completed
                    ) {
                        MapStatus.Idle
                    } else {
                        uiState.mapStatus
                    }
                    FloorMap(
                        rooms = latest.property.route,
                        activeIndex = latest.index,
                        status = effectiveStatus,
                        riskMode = domain.robot == RobotState.Fallen || latest.status == MissionStatus.Stuck,
                    )
                }

                // Dark "Instrucción actual" bar
                item(key = "current_instruction") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = HabitatTheme.colors.heroSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // Ícono + columna (rótulo arriba, instrucción abajo): nada compite por el ancho. La antigüedad del
                        // dato va debajo como pie de tarjeta y solo cuando aporta (la telemetría ya muestra la última actualización).
                        Column(modifier = Modifier.padding(Spacing.lg)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(MaterialTheme.shapes.small)
                                        .background(HabitatTheme.colors.onHero.copy(alpha = 0.10f))
                                        .alpha(if (domain.movement) moveAlpha else 1f),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.SmartToy,
                                        contentDescription = null,
                                        tint = HabitatTheme.colors.onHero,
                                        modifier = Modifier.size(IconSize.action),
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.mission_current_instruction),
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = HabitatTheme.colors.onHero.copy(alpha = 0.55f),
                                    )
                                    Text(
                                        text = if (domain.movement) {
                                            stringResource(R.string.mission_instruction_moving, domain.location)
                                        } else {
                                            stringResource(R.string.mission_instruction_status, latest.status.label)
                                        },
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.ExtraBold),
                                        color = HabitatTheme.colors.onHero,
                                    )
                                }
                            }
                            if (!(uiState.isRemote && uiState.freshness == TelemetryFreshness.Recent)) {
                                Spacer(modifier = Modifier.height(Spacing.sm))
                                Row(
                                    verticalAlignment = Alignment.Top,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Schedule,
                                        contentDescription = null,
                                        tint = HabitatTheme.colors.accentLight,
                                        modifier = Modifier.size(IconSize.inline),
                                    )
                                    Text(
                                        text = uiState.latencyLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HabitatTheme.colors.accentLight,
                                    )
                                }
                            }
                        }
                    }
                }

                // 3 MetricCards
                item(key = "metrics_row") {
                    TelemetryMetricsRow(uiState = uiState)
                }

                // 6-field telemetry grid
                item(key = "telemetry_grid") {
                    TelemetryGrid(uiState = uiState)
                }

                // Collapsible "Simulador de pruebas". Solo si el backend acepta acciones de prueba:
                // ofrecer botones que siempre responden 403 sería una trampa para el operador.
                if (uiState.testActionsEnabled) {
                    item(key = "simulator") {
                        SimulatorPanel(
                            uiState = uiState,
                            onToggle = onToggleSimulator,
                            onDispatch = onDispatchSimulator,
                        )
                    }
                }

                // Evidence card opening MissionReport sheet (terminada: el informe ya está en las acciones de arriba)
                if (active != null) item(key = "evidence_card") {
                    Surface(
                        onClick = { onOpenReport(latest.id) },
                        shape = MaterialTheme.shapes.medium,
                        color = HabitatTheme.colors.iconContainerSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.lg),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.mission_evidence_label),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = HabitatTheme.colors.textMuted,
                                )
                                Spacer(modifier = Modifier.height(Spacing.xs))
                                Text(
                                    text = stringResource(R.string.mission_evidence_cta),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HabitatTheme.colors.onSurface,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = HabitatTheme.colors.onSurface,
                                modifier = Modifier.size(IconSize.action),
                            )
                        }
                    }
                }
            }

        }
    }
}

@Composable
private fun RecoveryGuidance(
    uiState: HabitatUiState,
    onPresenceChange: (Boolean) -> Unit,
    onRecover: () -> Unit,
) {
    RecoveryCard(
        presenceChecked = uiState.recoveryPresenceChecked,
        recoverEnabled = uiState.recoveryPresenceChecked && uiState.domain.battery > 10 && uiState.activeMission == null &&
            uiState.domain.link && uiState.freshness == TelemetryFreshness.Recent &&
            uiState.dataSource != ar.habitat.data.repository.DataSource.Cache,
        onPresenceChange = onPresenceChange,
        onRecover = onRecover,
    )
}

@Preview(name = "Inspección con simulador", showBackground = true)
@Composable
private fun InspectionPreview() {
    val now = System.currentTimeMillis()
    val state = HabitatUiState(
        connected = true,
        screen = Screen.Mission,
        domain = MockData.createDemoState(now),
        nowMs = now,
        showSimulator = true,
    )
    HabitatTheme {
        InspectionScreen(
            uiState = state,
            onGoToProperties = {},
            onSelectViewedMission = {},
            onRequestCommand = {},
            onToggleSimulator = {},
            onDispatchSimulator = {},
            onRecoveryPresenceChange = {},
            onRecoverRobot = {},
            onOpenReport = {},
        )
    }
}
