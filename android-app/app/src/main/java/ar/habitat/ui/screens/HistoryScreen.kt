package ar.habitat.ui.screens

import ar.habitat.ui.state.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.Mission
import ar.habitat.model.MissionStatus
import ar.habitat.ui.components.TopBar
import ar.habitat.ui.state.HabitatFormatters
import ar.habitat.ui.components.AutoFitText
import ar.habitat.ui.components.SectionHeader
import ar.habitat.ui.theme.*

@Composable
fun HistoryScreen(
    missions: List<Mission>,
    completionRate: Int,
    onOpenMission: (Mission) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reversed = missions.asReversed()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.surface),
    ) {
        TopBar(
            title = stringResource(R.string.history_title),
            eyebrow = stringResource(R.string.history_eyebrow),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ScreenContentPadding,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "history_metrics") {
                // IntrinsicSize.Min: las dos tarjetas miden lo mismo aunque un subtítulo ocupe más líneas.
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    HistoryStatCard(
                        label = stringResource(R.string.history_inspections),
                        value = missions.size.toString(),
                        subtitle = stringResource(R.string.history_saved_local),
                        containerColor = HabitatTheme.colors.heroSurface,
                        labelColor = HabitatTheme.colors.onHero.copy(alpha = 0.55f),
                        valueColor = HabitatTheme.colors.onHero,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    HistoryStatCard(
                        label = stringResource(R.string.history_completed),
                        value = stringResource(R.string.percent_value, completionRate),
                        subtitle = stringResource(R.string.history_completion_rate),
                        containerColor = HabitatTheme.colors.accentStrong,
                        labelColor = HabitatTheme.colors.onAccentStrong,
                        valueColor = HabitatTheme.colors.onAccentStrong,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }

            item(key = "recent_header") {
                SectionHeader(
                    title = stringResource(R.string.history_recent_title),
                    subtitle = stringResource(R.string.history_recent_sub),
                )
            }

            if (reversed.isEmpty()) {
                item(key = "history_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Spacing.xxxl),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Schedule,
                            contentDescription = null,
                            tint = HabitatTheme.colors.accent,
                            modifier = Modifier.size(IconSize.hero),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.history_empty),
                            style = MaterialTheme.typography.titleSmall,
                            color = HabitatTheme.colors.onSurface,
                        )
                    }
                }
            } else {
                items(items = reversed, key = { it.id }) { mission ->
                    HistoryMissionCard(
                        mission = mission,
                        progress = HabitatDomain.computeReport(mission).progress,
                        onClick = { onOpenMission(mission) },
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryStatCard(
    label: String,
    value: String,
    subtitle: String,
    containerColor: Color,
    labelColor: Color,
    valueColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = containerColor,
    ) {
        Column(modifier = Modifier.fillMaxHeight().padding(16.dp)) {
            Text(
                text = label,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = labelColor,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = valueColor,
            )
            Spacer(modifier = Modifier.height(4.dp))
            // Rótulo corto de la tarjeta (no es texto de lectura): queda en 11 sp para no partirse en dos líneas
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                color = labelColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HistoryMissionCard(
    mission: Mission,
    progress: Int,
    onClick: () -> Unit,
) {
    val completed = HabitatDomain.computeReport(mission).favorable
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(if (completed) HabitatTheme.colors.iconContainerSoft else HabitatTheme.colors.warningCard),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (completed) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                        contentDescription = HabitatDomain.computeReport(mission).verdict,
                        tint = if (completed) HabitatTheme.colors.iconAccent else HabitatTheme.colors.warningAccent,
                        modifier = Modifier.size(IconSize.row),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mission.property.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = HabitatTheme.colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = HabitatFormatters.formatDateTime(mission.startedAtMs),
                        style = MaterialTheme.typography.bodySmall,
                        color = HabitatTheme.colors.textMuted,
                    )
                    // Trazabilidad: quién inició la inspección (el historial anterior no lo tiene).
                    mission.operator?.let { name ->
                        Text(
                            text = stringResource(R.string.operated_by, name),
                            style = MaterialTheme.typography.bodySmall,
                            color = HabitatTheme.colors.textMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.history_mission_status, mission.status.label.ui(), progress),
                        style = MaterialTheme.typography.labelSmall,
                        color = HabitatTheme.colors.textMuted,
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = stringResource(R.string.cd_open_report),
                tint = HabitatTheme.colors.chevron,
                modifier = Modifier
                    .padding(top = 4.dp)
                    .size(IconSize.action),
            )
        }
    }
}

@Preview(name = "Historial", showBackground = true)
@Composable
private fun HistoryPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        HistoryScreen(
            missions = demo.missions,
            completionRate = 67,
            onOpenMission = {},
        )
    }
}
