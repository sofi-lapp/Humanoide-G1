package ar.habitat.ui.screens

import ar.habitat.ui.state.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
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
import androidx.compose.ui.res.pluralStringResource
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
import ar.habitat.ui.components.SheetDragHandle
import ar.habitat.ui.components.SheetHeader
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
        shape = MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0.dp), bottomEnd = CornerSize(0.dp)),
        containerColor = HabitatTheme.colors.surface,
        dragHandle = { SheetDragHandle() },
    ) {
        ReportSheetBody(
            propertyName = mission.property.name,
            statusLabel = mission.status.label.ui(),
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
    statusLabel: String = "",
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.88f)
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.xxl),
    ) {
        SheetHeader(
            title = propertyName,
            caption = operator?.let { stringResource(R.string.operated_by, it) },
            eyebrow = stringResource(R.string.report_eyebrow),
            onClose = onClose,
        )

        Spacer(modifier = Modifier.height(Spacing.xl))

        Text(
            text = "$statusLabel · Cobertura: ${report.progress} %. Los conteos corresponden a lo evaluado.",
            style = MaterialTheme.typography.bodySmall,
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(Spacing.md))

        // Verdict header card
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = if (report.favorable) HabitatTheme.colors.heroSurface else HabitatTheme.colors.warningStrong,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(Spacing.xl)) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(HabitatTheme.colors.onHero.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (report.favorable) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                        contentDescription = report.verdict,
                        tint = HabitatTheme.colors.onHero,
                        modifier = Modifier.size(IconSize.bar),
                    )
                }
                Spacer(modifier = Modifier.height(Spacing.xl))
                Text(
                    text = stringResource(R.string.report_result_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = HabitatTheme.colors.onHero.copy(alpha = 0.65f),
                )
                Spacer(modifier = Modifier.height(Spacing.xs))
                Text(
                    text = if (report.verdict.startsWith("dentro del umbral")) stringResource(R.string.report_within_threshold) else report.verdict.ui(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = HabitatTheme.colors.onHero,
                )
                Spacer(modifier = Modifier.height(Spacing.sm))
                Text(
                    text = pluralStringResource(R.plurals.report_summary, report.totalObstacles, report.progress, report.totalObstacles),
                    style = MaterialTheme.typography.bodyLarge,
                    color = HabitatTheme.colors.onHero.copy(alpha = 0.72f),
                )
            }
        }

        Spacer(modifier = Modifier.height(Spacing.lg))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            report.rooms.forEach { room ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = HabitatTheme.colors.surfaceContainerLowest,
                    border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(Spacing.md),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = room.name,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                                color = HabitatTheme.colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(Spacing.xs))
                            Text(
                                text = if (room.verdict.startsWith("dentro del umbral")) stringResource(R.string.report_within_threshold) else room.verdict.ui(),
                                style = MaterialTheme.typography.bodySmall,
                                color = HabitatTheme.colors.textMuted,
                            )
                        }
                        Text(
                            text = stringResource(R.string.report_room_summary, (room.coverage * 100f).roundToInt(), room.uniqueIds.size),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            color = HabitatTheme.colors.primary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.End,
                            modifier = Modifier.padding(start = Spacing.md).widthIn(max = 120.dp),
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(Spacing.xl))
        Text(
            text = stringResource(R.string.report_log_title),
            style = MaterialTheme.typography.titleSmall,
            color = HabitatTheme.colors.onSurface,
        )
        Spacer(modifier = Modifier.height(Spacing.xs))
        Text(
            text = stringResource(R.string.report_log_sub) + "\n" + stringResource(R.string.report_simulation_context),
            style = MaterialTheme.typography.bodySmall,
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(Spacing.md))

        if (log.isEmpty()) {
            Text(
                text = stringResource(R.string.report_log_empty),
                style = MaterialTheme.typography.bodySmall,
                color = HabitatTheme.colors.textMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                log.forEach { entry ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = HabitatTheme.colors.surfaceContainerLowest,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(Spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            Text(
                                text = HabitatFormatters.formatTime(entry.atMs),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = HabitatTheme.colors.primary,
                                softWrap = false,
                            )
                            Text(
                                text = entry.text.ui(),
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
