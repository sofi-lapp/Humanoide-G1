package ar.habitat.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.LogLine
import ar.habitat.model.Mission
import ar.habitat.model.MissionReportResult
import ar.habitat.ui.state.HabitatFormatters
import ar.habitat.ui.theme.*
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportSheet(
    mission: Mission,
    report: MissionReportResult,
    log: List<LogLine>,
    onClose: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = HabitatTheme.colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 14.dp, bottom = 10.dp)
                    .size(width = 44.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.dragHandle),
            )
        },
    ) {
        ReportSheetBody(
            propertyName = mission.property.name,
            operator = mission.operator,
            report = report,
            log = log,
            onClose = onClose,
        )
    }
}

@Composable
private fun ReportSheetBody(
    propertyName: String,
    operator: String?,
    report: MissionReportResult,
    log: List<LogLine>,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.report_eyebrow).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = HabitatTheme.colors.textSubtle,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = propertyName,
                    style = MaterialTheme.typography.headlineSmall,
                    color = HabitatTheme.colors.onSurface,
                )
                operator?.let { name ->
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = stringResource(R.string.operated_by, name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HabitatTheme.colors.textMuted,
                    )
                }
            }
            Surface(
                onClick = onClose,
                shape = CircleShape,
                color = HabitatTheme.colors.iconContainerMuted,
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = stringResource(R.string.cd_close),
                        tint = HabitatTheme.colors.onSurface,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        // Verdict header card
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = if (report.favorable) HabitatTheme.colors.heroSurface else HabitatTheme.colors.warningStrong,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(HabitatTheme.colors.onHero.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (report.favorable) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                        contentDescription = report.verdict,
                        tint = HabitatTheme.colors.onHero,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = stringResource(R.string.report_result_label).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = HabitatTheme.colors.onHero.copy(alpha = 0.65f),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = report.verdict,
                    style = MaterialTheme.typography.headlineMedium,
                    color = HabitatTheme.colors.onHero,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.report_summary, report.progress, report.totalObstacles),
                    style = MaterialTheme.typography.bodyLarge,
                    color = HabitatTheme.colors.onHero.copy(alpha = 0.72f),
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            report.rooms.forEach { room ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = HabitatTheme.colors.surfaceContainerLowest,
                    border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = room.name,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = HabitatTheme.colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = room.verdict,
                                style = MaterialTheme.typography.bodySmall,
                                color = HabitatTheme.colors.textMuted,
                            )
                        }
                        Text(
                            text = stringResource(R.string.report_room_summary, (room.coverage * 100f).roundToInt(), room.uniqueIds.size),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = HabitatTheme.colors.primary,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.report_log_title),
            style = MaterialTheme.typography.titleSmall,
            color = HabitatTheme.colors.onSurface,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.report_log_sub),
            style = MaterialTheme.typography.bodySmall,
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (log.isEmpty()) {
            Text(
                text = stringResource(R.string.report_log_empty),
                style = MaterialTheme.typography.bodySmall,
                color = HabitatTheme.colors.textMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                log.forEach { entry ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = HabitatTheme.colors.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = HabitatFormatters.formatTime(entry.atMs),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = HabitatTheme.colors.primary,
                            )
                            Text(
                                text = entry.text,
                                style = MaterialTheme.typography.bodySmall,
                                color = HabitatTheme.colors.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Informe favorable", showBackground = true)
@Composable
private fun ReportFavorablePreview() {
    val demo = MockData.createDemoState()
    val mission = demo.missions.first()
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            ReportSheetBody(
                propertyName = mission.property.name,
                operator = "Martina",
                report = HabitatDomain.computeReport(mission),
                log = HabitatDomain.missionLog(demo, mission),
                onClose = {},
            )
        }
    }
}

@Preview(name = "Informe desfavorable", showBackground = true)
@Composable
private fun ReportUnfavorablePreview() {
    val demo = MockData.createDemoState()
    val mission = demo.missions[1]
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            ReportSheetBody(
                propertyName = mission.property.name,
                operator = "Martina",
                report = HabitatDomain.computeReport(mission),
                log = HabitatDomain.missionLog(demo, mission),
                onClose = {},
            )
        }
    }
}
