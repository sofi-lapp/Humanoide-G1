package ar.habitat.ui.screens

import ar.habitat.ui.state.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.PillTone
import ar.habitat.model.Property
import ar.habitat.model.Scenario
import ar.habitat.ui.components.*
import ar.habitat.ui.theme.*

@Composable
fun PlanningScreen(
    property: Property?,
    scenario: Scenario,
    prechecks: List<String>,
    checkItems: List<Boolean>,
    locked: Boolean,
    startDisabledReason: String,
    onBack: () -> Unit,
    onSelectScenario: (Scenario) -> Unit,
    onSwapRoutePoint: (Int, String) -> Unit,
    onToggleCheck: (Int) -> Unit,
    onStartInspection: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.surface),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                title = property?.name ?: stringResource(R.string.plan_fallback_title),
                eyebrow = stringResource(R.string.plan_eyebrow),
                onBack = onBack,
                action = {
                    StatusPill(
                        text = pluralStringResource(R.plurals.plan_points_count, property?.route?.size ?: 0, property?.route?.size ?: 0),
                        tone = PillTone.Neutral,
                    )
                },
            )

            if (property == null) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(
                            imageVector = Icons.Outlined.Map,
                            contentDescription = null,
                            tint = HabitatTheme.colors.iconMuted,
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(modifier = Modifier.height(Spacing.md))
                        Text(
                            text = stringResource(R.string.plan_empty),
                            style = MaterialTheme.typography.titleMedium,
                            color = HabitatTheme.colors.onSurface,
                        )
                    }
                }
            } else {
                // weight(1f): la lista ocupa el alto libre y la barra de acción queda fija debajo
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = ScreenContentPadding,
                    verticalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    // 2-col mode toggle: Ruta normal vs Con incidente
                    item(key = "scenario_toggle") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = HabitatTheme.colors.toggleTrack,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            // IntrinsicSize.Min: las dos opciones miden igual aunque un subtítulo ocupe más líneas.
                            Row(
                                modifier = Modifier.padding(Spacing.sm).height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                val isNormal = scenario == Scenario.Normal
                                ModeToggleCard(
                                    title = stringResource(R.string.plan_normal_title),
                                    subtitle = stringResource(R.string.plan_normal_sub),
                                    icon = Icons.Outlined.GppMaybe,
                                    selected = isNormal,
                                    selectedBg = HabitatTheme.colors.surfaceContainerLowest,
                                    selectedFg = HabitatTheme.colors.onSurface,
                                    enabled = !locked,
                                    onClick = { onSelectScenario(Scenario.Normal) },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                                ModeToggleCard(
                                    title = stringResource(R.string.plan_incident_title),
                                    subtitle = stringResource(R.string.plan_incident_sub),
                                    icon = Icons.Outlined.WarningAmber,
                                    selected = !isNormal,
                                    selectedBg = HabitatTheme.colors.critical,
                                    selectedFg = HabitatTheme.colors.onCritical,
                                    enabled = !locked,
                                    onClick = { onSelectScenario(Scenario.ExcessObstacles) },
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                    }

                    // Scenario selector box
                    item(key = "scenario_selector") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = HabitatTheme.colors.infoContainer,
                            border = BorderStroke(1.dp, HabitatTheme.colors.infoBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(Spacing.lg)) {
                                Text(
                                    text = stringResource(R.string.plan_scenario_label),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HabitatTheme.colors.primary,
                                )
                                Spacer(modifier = Modifier.height(Spacing.sm))
                                ChoiceField(
                                    value = scenario.label.ui(),
                                    options = Scenario.entries.map { it.label.ui() },
                                    onSelect = { index -> onSelectScenario(Scenario.entries[index]) },
                                    enabled = !locked,
                                    containerColor = HabitatTheme.colors.surfaceContainerLowest,
                                    borderColor = HabitatTheme.colors.fieldBorder,
                                    textColor = HabitatTheme.colors.ink,
                                )
                                Spacer(modifier = Modifier.height(Spacing.sm))
                                Text(
                                    text = scenario.help,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HabitatTheme.colors.textHelp,
                                )
                            }
                        }
                    }

                    // Isometric FloorMap
                    item(key = "floor_map") {
                        FloorMap(
                            rooms = property.route,
                            riskMode = scenario != Scenario.Normal,
                        )
                    }

                    // Puntos de parada
                    item(key = "route_points") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = HabitatTheme.colors.surfaceContainerLowest,
                            border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(Spacing.lg)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.plan_stops_title),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = HabitatTheme.colors.onSurface,
                                        modifier = Modifier.weight(1f).padding(end = Spacing.sm),
                                    )
                                    Text(
                                        text = stringResource(R.string.plan_stops_editable),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = HabitatTheme.colors.textHint,
                                    )
                                }
                                Spacer(modifier = Modifier.height(Spacing.md))
                                property.route.forEachIndexed { index, room ->
                                    if (index > 0) {
                                        HorizontalDivider(color = HabitatTheme.colors.divider)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = Spacing.md),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(HabitatTheme.colors.accent),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = "${index + 1}",
                                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                                                color = HabitatTheme.colors.onAccent,
                                            )
                                        }
                                        ChoiceField(
                                            value = room,
                                            options = property.rooms,
                                            onSelect = { selectedIdx ->
                                                onSwapRoutePoint(index, property.rooms[selectedIdx])
                                            },
                                            enabled = !locked,
                                            containerColor = HabitatTheme.colors.fieldSurfaceAlt,
                                            borderColor = HabitatTheme.colors.fieldBorderAlt,
                                            textColor = HabitatTheme.colors.onFieldAlt,
                                            minHeightDp = 48,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.Route,
                                            contentDescription = null,
                                            tint = HabitatTheme.colors.textMuted,
                                            modifier = Modifier.size(IconSize.inline),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Comprobaciones previas (5 items)
                    item(key = "prechecks") {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = HabitatTheme.colors.warningCard,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(Spacing.lg)) {
                                Text(
                                    text = stringResource(R.string.plan_prechecks_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HabitatTheme.colors.onWarningBanner,
                                )
                                Spacer(modifier = Modifier.height(Spacing.xs))
                                Text(
                                    text = stringResource(R.string.plan_prechecks_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HabitatTheme.colors.onWarningBanner,
                                )
                                Spacer(modifier = Modifier.height(Spacing.md))
                                prechecks.forEachIndexed { index, text ->
                                    val checked = checkItems.getOrElse(index) { false }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 48.dp)
                                            .clip(MaterialTheme.shapes.small)
                                            .toggleable(
                                                value = checked,
                                                enabled = !locked,
                                                role = Role.Checkbox,
                                                onValueChange = { onToggleCheck(index) },
                                            )
                                            .padding(horizontal = Spacing.xs, vertical = Spacing.sm),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = null,
                                            enabled = !locked,
                                            colors = CheckboxDefaults.colors(checkedColor = HabitatTheme.colors.primary),
                                            modifier = Modifier.padding(top = Spacing.xs),
                                        )
                                        Text(
                                            text = text,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = HabitatTheme.colors.onWarningBanner,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // Barra de acción fija sobre la NavigationBar
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = HabitatTheme.colors.surface.copy(alpha = 0.95f),
                    shadowElevation = 6.dp,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = HabitatTheme.colors.outlineVariant)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Spacing.screen, vertical = Spacing.md),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (startDisabledReason.isNotBlank()) {
                                Text(
                                    text = startDisabledReason,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = HabitatTheme.colors.onWarningContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(bottom = Spacing.xs),
                                )
                            }
                            HabitatButton(
                                text = stringResource(R.string.plan_start_cta),
                                onClick = onStartInspection,
                                enabled = startDisabledReason.isBlank() && checkItems.size == prechecks.size && checkItems.all { it },
                                icon = Icons.Outlined.PlayArrow,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeToggleCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    selectedBg: Color,
    selectedFg: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fg = if (selected) selectedFg else HabitatTheme.colors.onSegmentUnselected
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
        color = if (selected) selectedBg else Color.Transparent,
        shadowElevation = if (selected && selectedBg == HabitatTheme.colors.surfaceContainerLowest) 1.dp else 0.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(Spacing.md)) {
            // Ícono alineado a la primera línea del título: si el título se parte en dos, el ícono no flota en el medio.
            val titleStyle = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold)
            val firstLine = with(androidx.compose.ui.platform.LocalDensity.current) { titleStyle.lineHeight.toDp() }
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.padding(top = ((firstLine - IconSize.inline) / 2).coerceAtLeast(0.dp)).size(IconSize.inline),
                )
                Text(
                    text = title,
                    style = titleStyle,
                    color = fg,
                )
            }
            Spacer(modifier = Modifier.height(Spacing.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = fg.copy(alpha = 0.7f),
            )
        }
    }
}

@Preview(name = "Planificación pendiente", showBackground = true)
@Composable
private fun PlanningPendingPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        PlanningScreen(
            property = demo.properties.first(),
            scenario = Scenario.Normal,
            prechecks = MockData.prechecks,
            checkItems = List(MockData.prechecks.size) { false },
            locked = false,
            startDisabledReason = "Completá las comprobaciones previas explícitas.",
            onBack = {},
            onSelectScenario = {},
            onSwapRoutePoint = { _, _ -> },
            onToggleCheck = {},
            onStartInspection = {},
        )
    }
}

@Preview(name = "Planificación lista con incidente", showBackground = true)
@Composable
private fun PlanningReadyIncidentPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        PlanningScreen(
            property = demo.properties.first(),
            scenario = Scenario.Blocked,
            prechecks = MockData.prechecks,
            checkItems = List(MockData.prechecks.size) { true },
            locked = false,
            startDisabledReason = "",
            onBack = {},
            onSelectScenario = {},
            onSwapRoutePoint = { _, _ -> },
            onToggleCheck = {},
            onStartInspection = {},
        )
    }
}
