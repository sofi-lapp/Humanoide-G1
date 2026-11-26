package ar.habitat.ui.screens

import ar.habitat.ui.state.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.PillTone
import ar.habitat.model.Property
import ar.habitat.model.RobotState
import ar.habitat.model.TelemetryFreshness
import ar.habitat.ui.components.RobotMark
import ar.habitat.ui.components.StatusPill
import ar.habitat.ui.components.TopBar
import ar.habitat.ui.components.SectionHeader
import ar.habitat.ui.theme.*

@Composable
fun PropertiesScreen(
    properties: List<Property>,
    operatorName: String,
    battery: Int,
    linkOnline: Boolean,
    freshness: TelemetryFreshness,
    latencyLabel: String,
    robotState: RobotState,
    warning: String,
    locked: Boolean,
    onSelectProperty: (Property) -> Unit,
    onCreateProperty: () -> Unit,
    onEditProperty: (Property) -> Unit,
    onRepeatRobotScan: () -> Unit,
    modifier: Modifier = Modifier,
    initialMenuOpen: Boolean = false,
    canDisconnect: Boolean = true,
    linkLost: Boolean = false,
    onGoToInspection: () -> Unit = {},
    storageLabel: String = "",
) {
    var menuOpen by remember { mutableStateOf(initialMenuOpen) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.surface),
    ) {
        TopBar(
            title = stringResource(R.string.nav_properties),
            eyebrow = stringResource(R.string.operator_panel_eyebrow, operatorName),
            action = {
                Box {
                    Surface(
                        onClick = { menuOpen = !menuOpen },
                        shape = CircleShape,
                        color = HabitatTheme.colors.heroSurface,
                        modifier = Modifier.size(40.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Outlined.MoreHoriz,
                                contentDescription = stringResource(R.string.cd_robot_menu),
                                tint = HabitatTheme.colors.onHero,
                                modifier = Modifier.size(IconSize.action),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false },
                        modifier = Modifier
                            .width(236.dp)
                            .background(HabitatTheme.colors.surfaceContainerLowest),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .fillMaxWidth()
                                .clip(MaterialTheme.shapes.small)
                                .background(HabitatTheme.colors.primarySoft)
                                .padding(Spacing.md),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                RobotMark(compact = true)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.connect_robot_name),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                                        color = HabitatTheme.colors.onSurface,
                                    )
                                    Text(
                                        text = if (freshness == TelemetryFreshness.Recent) {
                                            stringResource(R.string.properties_connected_battery, battery)
                                        } else {
                                            stringResource(R.string.properties_link_stale)
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = HabitatTheme.colors.textMuted,
                                    )
                                }
                            }
                        }
                        DropdownMenuItem(
                            enabled = canDisconnect,
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LinkOff,
                                        contentDescription = null,
                                        tint = HabitatTheme.colors.errorIcon,
                                        modifier = Modifier.size(IconSize.inline),
                                    )
                                    Text(
                                        text = stringResource(R.string.properties_repeat_scan),
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                        color = HabitatTheme.colors.errorIcon,
                                    )
                                }
                            },
                            onClick = {
                                menuOpen = false
                                if (canDisconnect) onRepeatRobotScan()
                            },
                        )
                        if (!canDisconnect || (linkLost && locked)) {
                            Text(
                                text = stringResource(
                                    if (canDisconnect) R.string.properties_disconnect_offline else R.string.properties_disconnect_blocked,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = HabitatTheme.colors.textMuted,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = ScreenContentPadding,
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            item(key = "connection_hero") {
                ConnectionHeroCard(
                    battery = battery,
                    linkOnline = linkOnline,
                    freshness = freshness,
                    latencyLabel = latencyLabel,
                    robotState = robotState,
                    locked = locked,
                    onGoToInspection = onGoToInspection,
                )
            }

            if (warning.isNotBlank()) {
                item(key = "warning_banner") {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = HabitatTheme.colors.warningCard,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = HabitatTheme.colors.onWarningContainer,
                                modifier = Modifier.size(IconSize.action),
                            )
                            Text(
                                text = warning,
                                style = MaterialTheme.typography.bodySmall,
                                color = HabitatTheme.colors.onWarningContainer,
                            )
                        }
                    }
                }
            }

            item(key = "section_header") {
                SectionHeader(
                    title = stringResource(R.string.properties_saved_title),
                    subtitle = storageLabel.ifBlank { pluralStringResource(R.plurals.properties_count, properties.size, properties.size) },
                    trailing = {
                        Surface(
                            onClick = onCreateProperty,
                            enabled = !locked && freshness == TelemetryFreshness.Recent,
                            shape = MaterialTheme.shapes.small,
                            color = if (locked) HabitatTheme.colors.heroSurface.copy(alpha = 0.4f) else HabitatTheme.colors.heroSurface,
                        ) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .padding(horizontal = Spacing.lg),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    tint = HabitatTheme.colors.onHero,
                                    modifier = Modifier.size(IconSize.inline),
                                )
                                Text(
                                    text = stringResource(R.string.properties_new_button),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = HabitatTheme.colors.onHero,
                                )
                            }
                        }
                    },
                )
            }

            if (locked || freshness != TelemetryFreshness.Recent) {
                item(key = "property_availability") {
                    Text(
                        text = stringResource(if (locked) R.string.properties_locked_guidance else R.string.properties_offline_guidance),
                        style = MaterialTheme.typography.bodySmall,
                        color = HabitatTheme.colors.textMuted,
                    )
                    // La tarjeta de arriba ya ofrece "Ver estado" salvo que esté sin enlace: no se repite el mismo botón.
                    if (locked && ar.habitat.ui.state.propertyHero(robotState, freshness, locked) == ar.habitat.ui.state.PropertyHero.Offline) {
                        TextButton(onClick = onGoToInspection, contentPadding = PaddingValues(horizontal = 0.dp)) {
                            Text(stringResource(R.string.properties_view_robot))
                        }
                    }
                }
            }

            if (properties.isEmpty()) {
                item(key = "empty_properties") {
                    Surface(
                        shape = MaterialTheme.shapes.large,
                        color = HabitatTheme.colors.surfaceContainerLowest,
                        border = BorderStroke(1.dp, HabitatTheme.colors.fieldBorder),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = Spacing.xxxl),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddHome,
                                contentDescription = null,
                                tint = HabitatTheme.colors.iconSoft,
                                modifier = Modifier.size(IconSize.hero),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.properties_empty_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = HabitatTheme.colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.properties_empty_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = HabitatTheme.colors.textSubtle,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                items(items = properties, key = { it.id }) { property ->
                    PropertyCard(
                        property = property,
                        enabled = !locked && freshness == TelemetryFreshness.Recent,
                        onSelect = { onSelectProperty(property) },
                        onEdit = { onEditProperty(property) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectionHeroCard(
    battery: Int,
    linkOnline: Boolean,
    freshness: TelemetryFreshness,
    latencyLabel: String,
    robotState: RobotState,
    locked: Boolean,
    onGoToInspection: () -> Unit,
) {
    val hero = ar.habitat.ui.state.propertyHero(robotState, freshness, locked)
    val (pillText, pillTone) = when (freshness) {
        TelemetryFreshness.Recent -> stringResource(R.string.properties_pill_connected) to PillTone.Success
        TelemetryFreshness.Stale -> stringResource(R.string.properties_pill_stale) to PillTone.Warning
        TelemetryFreshness.Disconnected -> stringResource(R.string.properties_pill_disconnected) to PillTone.Error
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(HabitatTheme.colors.heroSurface)
            .border(1.dp, HabitatTheme.colors.heroOutlineSoft, MaterialTheme.shapes.extraLarge),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 32.dp, y = (-48).dp)
                .size(160.dp)
                .border(1.dp, HabitatTheme.colors.onHero.copy(alpha = 0.10f), CircleShape),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                    StatusPill(text = pillText, tone = pillTone)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(when (hero) {
                            ar.habitat.ui.state.PropertyHero.Ready -> R.string.properties_hero_title
                            ar.habitat.ui.state.PropertyHero.Active -> R.string.properties_hero_active
                            ar.habitat.ui.state.PropertyHero.Offline -> R.string.properties_hero_offline
                            ar.habitat.ui.state.PropertyHero.Fallen -> R.string.properties_hero_fallen
                            ar.habitat.ui.state.PropertyHero.Unavailable -> R.string.properties_hero_unavailable
                        }),
                        style = MaterialTheme.typography.headlineMedium,
                        color = HabitatTheme.colors.onHero,
                    )
                }
                RobotMark(compact = true)
            }
            if (hero == ar.habitat.ui.state.PropertyHero.Offline) {
                Text(stringResource(R.string.properties_offline_guidance),
                    style = MaterialTheme.typography.bodySmall, color = HabitatTheme.colors.onHero)
            } else if (hero != ar.habitat.ui.state.PropertyHero.Ready) {
                TextButton(onClick = onGoToInspection, contentPadding = PaddingValues(horizontal = 0.dp)) {
                    Text(stringResource(R.string.properties_view_robot), color = HabitatTheme.colors.onHero)
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = HabitatTheme.colors.onHero.copy(alpha = 0.10f))
            Spacer(modifier = Modifier.height(16.dp))
            // Tres datos compactos (ícono + valor corto) repartidos en una sola línea; con fuente muy grande
            // pasan a dos líneas sin partir ningún ítem.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TelemetryChip(
                    icon = Icons.Outlined.BatteryChargingFull,
                    text = stringResource(R.string.percent_value, battery),
                )
                TelemetryChip(
                    icon = if (linkOnline) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                    text = latencyLabel,
                )
                TelemetryChip(
                    icon = Icons.Outlined.Speed,
                    text = robotState.label.ui(),
                )
            }
        }
    }
}

@Composable
private fun TelemetryChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = HabitatTheme.colors.accent,
            modifier = Modifier.size(IconSize.inline),
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = HabitatTheme.colors.onHero.copy(alpha = 0.72f),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PropertyCard(
    property: Property,
    enabled: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
        shadowElevation = 1.dp,
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = enabled, onClick = onSelect)
                    .padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(HabitatTheme.colors.iconContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Apartment,
                        contentDescription = null,
                        tint = HabitatTheme.colors.onSurface,
                        modifier = Modifier.size(IconSize.row),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = property.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = HabitatTheme.colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = stringResource(R.string.cd_plan_inspection),
                            tint = HabitatTheme.colors.iconNeutral,
                            modifier = Modifier.size(IconSize.action),
                        )
                    }
                    Spacer(modifier = Modifier.height(Spacing.xs))
                    Text(
                        text = property.address,
                        style = MaterialTheme.typography.bodySmall,
                        color = HabitatTheme.colors.textSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    // FlowRow: con fuente grande «Ruta configurada» baja entera a otra línea en vez de partirse palabra por palabra.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterVertically)
                                .clip(MaterialTheme.shapes.small)
                                .background(HabitatTheme.colors.chipContainer)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = pluralStringResource(R.plurals.properties_rooms_count, property.rooms.size, property.rooms.size),
                                style = MaterialTheme.typography.labelSmall,
                                color = HabitatTheme.colors.primary,
                            )
                        }
                        Text(
                            text = stringResource(R.string.properties_route_configured),
                            style = MaterialTheme.typography.bodySmall,
                            color = HabitatTheme.colors.textMuted,
                            modifier = Modifier.align(Alignment.CenterVertically),
                        )
                    }
                }
            }
            HorizontalDivider(color = HabitatTheme.colors.dividerSoft)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = HabitatTheme.colors.primary,
                        modifier = Modifier.size(IconSize.inline),
                    )
                    Text(
                        text = pluralStringResource(R.plurals.properties_points_saved, property.route.size, property.route.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = HabitatTheme.colors.primary,
                    )
                }
                TextButton(
                    onClick = onEdit,
                    enabled = enabled,
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp),
                    contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
                ) {
                    Text(
                        text = stringResource(R.string.properties_edit_button),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = HabitatTheme.colors.primary,
                    )
                }
            }
        }
    }
}

@Preview(name = "Propiedades", showBackground = true)
@Composable
private fun PropertiesPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        PropertiesScreen(
            properties = demo.properties,
            operatorName = "Martina",
            battery = demo.battery,
            linkOnline = true,
            freshness = TelemetryFreshness.Recent,
            latencyLabel = "En vivo",
            robotState = RobotState.Ready,
            warning = "",
            locked = false,
            onSelectProperty = {},
            onCreateProperty = {},
            onEditProperty = {},
            onRepeatRobotScan = {},
        )
    }
}

@Preview(name = "Propiedades vacío", showBackground = true)
@Composable
private fun PropertiesEmptyPreview() {
    HabitatTheme {
        PropertiesScreen(
            properties = emptyList(),
            operatorName = "Martina",
            battery = 92,
            linkOnline = true,
            freshness = TelemetryFreshness.Recent,
            latencyLabel = "En vivo",
            robotState = RobotState.Ready,
            warning = "",
            locked = false,
            onSelectProperty = {},
            onCreateProperty = {},
            onEditProperty = {},
            onRepeatRobotScan = {},
        )
    }
}
