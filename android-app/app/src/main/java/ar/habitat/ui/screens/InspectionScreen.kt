package ar.habitat.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.rotate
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
import ar.habitat.ui.state.HabitatFormatters
import ar.habitat.ui.state.HabitatUiState
import ar.habitat.ui.theme.*
import kotlin.math.roundToInt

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
            .background(MdSurface),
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
                        containerColor = Color.White,
                        borderColor = CardBorder,
                        textColor = MdPrimary,
                        cornerRadiusDp = 50,
                        minHeightDp = 40,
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
                            .background(Color(0xFFE8EEEB)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = MdOnSurface,
                            modifier = Modifier.size(34.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.mission_empty_title),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MdOnSurface,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.mission_empty_body),
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = SlateSubtle,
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

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 112.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "next_action") {
                NextActionBanner(action = uiState.nextAction)
            }

            item(key = "progress_header") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.mission_current_point).uppercase(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.32.sp,
                                color = SlateMuted,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (shownIndex >= latest.property.route.size) {
                                    stringResource(R.string.mission_safe_point)
                                } else {
                                    "${shownIndex + 1}. ${latest.property.route[shownIndex]}"
                                },
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MdOnSurface,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "${uiState.progress}%",
                                fontSize = 20.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MdOnSurface,
                            )
                            Text(
                                text = stringResource(R.string.mission_evaluated),
                                fontSize = 11.sp,
                                color = SlateMuted,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE0E5E2)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth((uiState.progress / 100f).coerceIn(0f, 1f))
                                .clip(CircleShape)
                                .background(SteelAccent),
                        )
                    }
                }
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
                        color = Color.White,
                        border = BorderStroke(1.dp, CardBorder),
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
                                    color = SlateMuted,
                                )
                                StatusPill(text = order.status.label, tone = tone)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = order.command.label,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MdOnSurface,
                            )
                            val detail = order.reason.ifBlank { order.effect }
                            if (detail.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = detail,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = SlateSubtle,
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
                    color = DarkInk,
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
                                .background(Color.White.copy(alpha = 0.10f))
                                .alpha(if (domain.movement) moveAlpha else 1f),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SmartToy,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.mission_current_instruction).uppercase(),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 1.0.sp,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                            Text(
                                text = if (domain.movement) {
                                    "Avanzar hacia ${domain.location}"
                                } else {
                                    "Inspección ${latest.status.label}"
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = uiState.latencyLabel,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = SteelLight,
                            maxLines = 1,
                        )
                    }
                }
            }

            // 3 MetricCards (App.tsx:1264-1297)
            item(key = "metrics_row") {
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
                    modifier = Modifier.fillMaxWidth(),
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

            // 6-field telemetry grid (App.tsx:1298-1320)
            item(key = "telemetry_grid") {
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
                    color = Color.White,
                    border = BorderStroke(1.dp, CardBorder),
                    modifier = Modifier.fillMaxWidth(),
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

            // Collapsible "Simulador de pruebas" (App.tsx:1321-1406)
            item(key = "simulator") {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        onClick = onToggleSimulator,
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFFF4F6F7),
                        border = BorderStroke(1.dp, Color(0xFF9AA5AB)),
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
                                    tint = ScenarioHelpText,
                                    modifier = Modifier.size(16.dp),
                                )
                                Text(
                                    text = stringResource(R.string.mission_simulator_toggle),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = ScenarioHelpText,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ExpandMore,
                                contentDescription = null,
                                tint = ScenarioHelpText,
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
                            color = Color(0xFFF4F6F7),
                            border = BorderStroke(1.dp, Color(0xFF9AA5AB)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = Color.White,
                                ) {
                                    Text(
                                        text = stringResource(R.string.mission_simulator_notice),
                                        fontSize = 11.sp,
                                        lineHeight = 16.sp,
                                        color = ScenarioHelpText,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                                val hasActive = active != null
                                val online = domain.link
                                SimButtonRow(
                                    left = SimAction("Simular caída", hasActive, true) {
                                        onDispatchSimulator(DomainAction.SimulateFall)
                                    },
                                    right = SimAction(
                                        if (domain.rejectNext) "Rechazo preparado" else "Rechazar próxima orden",
                                        !domain.rejectNext,
                                    ) {
                                        onDispatchSimulator(DomainAction.RejectNext)
                                    },
                                )
                                SimButtonRow(
                                    left = SimAction(
                                        if (online) "Cortar enlace" else "Reconectar",
                                        true,
                                        borderColor = MdOutline,
                                    ) {
                                        onDispatchSimulator(DomainAction.SetNetwork(!online))
                                    },
                                    right = SimAction("Batería 20%", online) {
                                        onDispatchSimulator(DomainAction.SetBattery(20))
                                    },
                                )
                                SimButtonRow(
                                    left = SimAction("Batería 10%", online) {
                                        onDispatchSimulator(DomainAction.SetBattery(10))
                                    },
                                    right = SimAction("Batería 0%", online) {
                                        onDispatchSimulator(DomainAction.SetBattery(0))
                                    },
                                )
                                SimButtonRow(
                                    left = SimAction("Batería 100%", online) {
                                        onDispatchSimulator(DomainAction.SetBattery(100))
                                    },
                                    right = SimAction("Bloquear paso", hasActive && online) {
                                        onDispatchSimulator(DomainAction.BlockPath)
                                    },
                                )
                                SimButtonRow(
                                    left = SimAction("Demora 2,1×", hasActive && online) {
                                        onDispatchSimulator(DomainAction.SetTimeRatio(2.1f))
                                    },
                                    right = SimAction("Estabilización", hasActive && online) {
                                        onDispatchSimulator(DomainAction.RequestStabilization)
                                    },
                                )
                                SimButtonRow(
                                    left = SimAction("Resolver causa", hasActive && online) {
                                        onDispatchSimulator(DomainAction.ResolveCause)
                                    },
                                    right = null,
                                )
                                uiState.activeRoom?.let { room ->
                                    Text(
                                        text = "Tramo: ${"%.1f".format(room.timeRatio)}× · ${room.stabilizationRequests} pedidos de estabilización",
                                        fontSize = 11.sp,
                                        color = SlateMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Recovery card when fallen or stopped (App.tsx:1407-1428)
            if (domain.robot == RobotState.Fallen || domain.robot == RobotState.Stopped) {
                item(key = "recovery_card") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ErrorSoftBg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onRecoveryPresenceChange(!uiState.recoveryPresenceChecked)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = uiState.recoveryPresenceChecked,
                                    onCheckedChange = onRecoveryPresenceChange,
                                    colors = CheckboxDefaults.colors(checkedColor = MdPrimary),
                                )
                                Text(
                                    text = stringResource(R.string.mission_presence_check),
                                    fontSize = 12.sp,
                                    color = MdOnSurface,
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            HabitatButton(
                                text = stringResource(R.string.mission_recover_cta),
                                onClick = onRecoverRobot,
                                enabled = uiState.recoveryPresenceChecked && domain.battery > 10 && active == null,
                                icon = Icons.Outlined.Refresh,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Evidence card opening MissionReport sheet (App.tsx:1429-1442)
            item(key = "evidence_card") {
                Surface(
                    onClick = { onOpenReport(latest.id) },
                    shape = RoundedCornerShape(16.dp),
                    color = IconBoxSoft,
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
                                color = SlateMuted,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.mission_evidence_cta),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MdOnSurface,
                            )
                        }
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MdOnSurface,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label.uppercase(),
            fontSize = 10.sp,
            lineHeight = 13.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.9.sp,
            color = SlateMuted,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = MdOnSurface,
        )
    }
}

private data class SimAction(
    val label: String,
    val enabled: Boolean,
    val danger: Boolean = false,
    val borderColor: Color = CardBorder,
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
    val border = if (action.danger) ErrorDanger else action.borderColor
    val fg = if (action.danger) ErrorDangerDark else MdOnSurface
    Surface(
        onClick = action.onClick,
        enabled = action.enabled,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = if (action.enabled) 1f else 0.55f),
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
