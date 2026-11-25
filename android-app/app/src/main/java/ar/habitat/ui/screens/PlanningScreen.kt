package ar.habitat.ui.screens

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
                        text = "${property?.route?.size ?: 0} puntos",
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
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = stringResource(R.string.plan_empty),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.ExtraBold,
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
                    contentPadding = PaddingValues(
                        start = 20.dp,
                        end = 20.dp,
                        top = 20.dp,
                        bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // 2-col mode toggle: Ruta normal vs Con incidente (App.tsx:964-991)
                    item(key = "scenario_toggle") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = HabitatTheme.colors.toggleTrack,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                                    modifier = Modifier.weight(1f),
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
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    // Scenario selector box (App.tsx:992-1011)
                    item(key = "scenario_selector") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = HabitatTheme.colors.infoContainer,
                            border = BorderStroke(1.dp, HabitatTheme.colors.infoBorder),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.plan_scenario_label).uppercase(),
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 1.1.sp,
                                    color = HabitatTheme.colors.primary,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                ChoiceField(
                                    value = scenario.label,
                                    options = Scenario.entries.map { it.label },
                                    onSelect = { index -> onSelectScenario(Scenario.entries[index]) },
                                    enabled = !locked,
                                    containerColor = HabitatTheme.colors.surfaceContainerLowest,
                                    borderColor = HabitatTheme.colors.fieldBorder,
                                    textColor = HabitatTheme.colors.ink,
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = scenario.help,
                                    fontSize = 11.sp,
                                    lineHeight = 16.sp,
                                    color = HabitatTheme.colors.textHelp,
                                )
                            }
                        }
                    }

                    // Isometric FloorMap (App.tsx:1012)
                    item(key = "floor_map") {
                        FloorMap(
                            rooms = property.route,
                            riskMode = scenario != Scenario.Normal,
                        )
                    }

                    // Puntos de parada (App.tsx:1013-1038)
                    item(key = "route_points") {
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = HabitatTheme.colors.surfaceContainerLowest,
                            border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
                            shadowElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.plan_stops_title),
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = HabitatTheme.colors.onSurface,
                                    )
                                    Text(
                                        text = stringResource(R.string.plan_stops_editable),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HabitatTheme.colors.textHint,
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                property.route.forEachIndexed { index, room ->
                                    if (index > 0) {
                                        HorizontalDivider(color = HabitatTheme.colors.divider)
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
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
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.ExtraBold,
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
                                            minHeightDp = 40,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Icon(
                                            imageVector = Icons.Outlined.Route,
                                            contentDescription = null,
                                            tint = HabitatTheme.colors.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Comprobaciones previas (5 items, App.tsx:1039-1062)
                    item(key = "prechecks") {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = HabitatTheme.colors.warningCard,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.plan_prechecks_title),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = HabitatTheme.colors.onWarningBanner,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.plan_prechecks_body),
                                    fontSize = 12.sp,
                                    lineHeight = 18.sp,
                                    color = HabitatTheme.colors.onWarningBanner,
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                prechecks.forEachIndexed { index, text ->
                                    val checked = checkItems.getOrElse(index) { false }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .defaultMinSize(minHeight = 44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .toggleable(
                                                value = checked,
                                                enabled = !locked,
                                                role = Role.Checkbox,
                                                onValueChange = { onToggleCheck(index) },
                                            )
                                            .padding(horizontal = 4.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.Top,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = null,
                                            enabled = !locked,
                                            colors = CheckboxDefaults.colors(checkedColor = HabitatTheme.colors.primary),
                                            modifier = Modifier.padding(top = 2.dp),
                                        )
                                        Text(
                                            text = text,
                                            fontSize = 12.sp,
                                            lineHeight = 18.sp,
                                            color = HabitatTheme.colors.onWarningBanner,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                // Barra de acción fija sobre la NavigationBar (App.tsx:1067-1084)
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
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (startDisabledReason.isNotBlank()) {
                                Text(
                                    text = startDisabledReason,
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = HabitatTheme.colors.onWarningContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                            HabitatButton(
                                text = stringResource(R.string.plan_start_cta),
                                onClick = onStartInspection,
                                enabled = startDisabledReason.isBlank(),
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
        shape = RoundedCornerShape(16.dp),
        color = if (selected) selectedBg else Color.Transparent,
        shadowElevation = if (selected && selectedBg == HabitatTheme.colors.surfaceContainerLowest) 1.dp else 0.dp,
        modifier = modifier,
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = title,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = fg,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                fontSize = 11.sp,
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
            startDisabledReason = "Complete las comprobaciones previas explícitas.",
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
