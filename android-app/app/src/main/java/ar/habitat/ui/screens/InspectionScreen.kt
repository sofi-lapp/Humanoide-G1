package ar.habitat.ui.screens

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
import androidx.compose.ui.unit.sp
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
            eyebrow = latest?.status?.label ?: stringResource(R.string.mission_no_active_eyebrow),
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
                        modifier = Modifier.width(150.dp),
                    )
                }
            },
        )

        if (latest == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        modifier = Modifier
                            .size(80.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(HabitatTheme.colors.iconContainerAlt),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = HabitatTheme.colors.onSurface,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.mission_empty_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = HabitatTheme.colors.onSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.mission_empty_body),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = HabitatTheme.colors.textSubtle,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    HabitatButton(
                        text = stringResource(R.string.mission_choose_property),
                        onClick = onGoToProperties,
                    )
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
        val stopReason = HabitatDomain.disabledReason(
            domain, Command.C06, uiState.nowMs, CommandArgs(confirmed = true),
        )
        // Fitts: la acción principal y la detención quedan fijas justo encima de la NavigationBar
        // (el Scaffold ya descuenta su alto vía innerPadding)
        val showQuickBar = active != null || domain.robot == RobotState.Fallen
        val quickBarBottom = 12.dp
        // Con la barra rápida, la lista reserva su alto (~72dp) para que el último ítem quede visible
        val listBottomPadding = if (showQuickBar) quickBarBottom + 72.dp + 12.dp else 24.dp
        val currentPointLabel = when {
            latest.status == MissionStatus.Returning -> stringResource(R.string.mission_returning_to_safe_point)
            shownIndex >= latest.property.route.size -> stringResource(R.string.mission_safe_point)
            else -> "${shownIndex + 1}. ${latest.property.route[shownIndex]}"
        }

        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = listBottomPadding),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(key = "next_action") {
                    NextActionBanner(action = uiState.nextAction)
                }

                item(key = "progress_header") {
                    InspectionProgressHeader(
                        currentPointLabel = currentPointLabel,
                        progress = uiState.progress,
                    )
                }

                uiState.lastOrder?.let { order ->
                    item(key = "last_order") {
                        val tone = when (order.status) {
                            OrderStatus.Pending -> PillTone.Warning
                            OrderStatus.Confirmed -> PillTone.Success
                            OrderStatus.Rejected, OrderStatus.NoResponse -> PillTone.Error
                        }
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = HabitatTheme.colors.surfaceContainerLowest,
                            border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.mission_last_order).uppercase(),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        letterSpacing = 1.1.sp,
                                        color = HabitatTheme.colors.textMuted,
                                    )
                                    StatusPill(text = order.status.label, tone = tone)
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = order.command.label,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = HabitatTheme.colors.onSurface,
                                )
                                val detail = order.reason.ifBlank { order.effect }
                                if (detail.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = detail,
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = HabitatTheme.colors.textSubtle,
                                    )
                                }
                            }
                        }
                    }
                }

                item(key = "operator_controls") {
                    OperatorControls(
                        missionStatus = latest.status,
                        pauseOrResumeReason = pauseOrResumeReason,
                        returnReason = returnReason,
                        cancelReason = cancelReason,
                        stopReason = stopReason,
                        onRequestCommand = onRequestCommand,
                    )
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

                // Dark "Instrucción actual" bar (App.tsx:1243-1263)
                item(key = "current_instruction") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = HabitatTheme.colors.heroSurface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(HabitatTheme.colors.onHero.copy(alpha = 0.10f))
                                    .alpha(if (domain.movement) moveAlpha else 1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.SmartToy,
                                    contentDescription = null,
                                    tint = HabitatTheme.colors.onHero,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.mission_current_instruction).uppercase(),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.0.sp,
                                    color = HabitatTheme.colors.onHero.copy(alpha = 0.55f),
                                )
                                Text(
                                    text = if (domain.movement) {
                                        "Avanzar hacia ${domain.location}"
                                    } else {
                                        "Inspección ${latest.status.label}"
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = HabitatTheme.colors.onHero,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = uiState.latencyLabel,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = HabitatTheme.colors.accentLight,
                                maxLines = 1,
                            )
                        }
                    }
                }

                // 3 MetricCards (App.tsx:1264-1297)
                item(key = "metrics_row") {
                    TelemetryMetricsRow(uiState = uiState)
                }

                // 6-field telemetry grid (App.tsx:1298-1320)
                item(key = "telemetry_grid") {
                    TelemetryGrid(uiState = uiState)
                }

                // Collapsible "Simulador de pruebas" (App.tsx:1321-1406). Solo si el backend acepta acciones de prueba:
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

                // Recovery card when fallen or stopped (App.tsx:1407-1428)
                if (domain.robot == RobotState.Fallen || domain.robot == RobotState.Stopped) {
                    item(key = "recovery_card") {
                        RecoveryCard(
                            presenceChecked = uiState.recoveryPresenceChecked,
                            recoverEnabled = uiState.recoveryPresenceChecked && domain.battery > 10 && active == null,
                            onPresenceChange = onRecoveryPresenceChange,
                            onRecover = onRecoverRobot,
                        )
                    }
                }

                // Evidence card opening MissionReport sheet (App.tsx:1429-1442)
                item(key = "evidence_card") {
                    Surface(
                        onClick = { onOpenReport(latest.id) },
                        shape = RoundedCornerShape(16.dp),
                        color = HabitatTheme.colors.iconContainerSoft,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.mission_evidence_label).uppercase(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.1.sp,
                                    color = HabitatTheme.colors.textMuted,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.mission_evidence_cta),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = HabitatTheme.colors.onSurface,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = HabitatTheme.colors.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            if (showQuickBar) {
                OperatorQuickBar(
                    missionStatus = latest.status,
                    pauseOrResumeReason = pauseOrResumeReason,
                    stopReason = stopReason,
                    onRequestCommand = onRequestCommand,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 20.dp, end = 20.dp, bottom = quickBarBottom),
                )
            }
        }
    }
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
