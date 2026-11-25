package ar.habitat.ui.screens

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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.PillTone
import ar.habitat.model.Property
import ar.habitat.model.RobotState
import ar.habitat.model.TelemetryFreshness
import ar.habitat.ui.components.RobotMark
import ar.habitat.ui.components.StatusPill
import ar.habitat.ui.components.TopBar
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
                                modifier = Modifier.size(19.dp),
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
                                .clip(RoundedCornerShape(12.dp))
                                .background(HabitatTheme.colors.primarySoft)
                                .padding(10.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RobotMark(compact = true)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stringResource(R.string.connect_robot_name),
                                        fontSize = 12.sp,
                                        lineHeight = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = HabitatTheme.colors.onSurface,
                                    )
                                    Text(
                                        text = if (freshness == TelemetryFreshness.Recent) {
                                            "Conectado · $battery%"
                                        } else {
                                            "Enlace sin datos recientes"
                                        },
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        color = HabitatTheme.colors.textMuted,
                                    )
                                }
                            }
                        }
                        DropdownMenuItem(
                            text = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.LinkOff,
                                        contentDescription = null,
                                        tint = HabitatTheme.colors.errorIcon,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = stringResource(R.string.properties_repeat_scan),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = HabitatTheme.colors.errorIcon,
                                    )
                                }
                            },
                            onClick = {
                                menuOpen = false
                                onRepeatRobotScan()
                            },
                        )
                    }
                }
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "connection_hero") {
                ConnectionHeroCard(
                    battery = battery,
                    linkOnline = linkOnline,
                    freshness = freshness,
                    latencyLabel = latencyLabel,
                    robotState = robotState,
                )
            }

            if (warning.isNotBlank()) {
                item(key = "warning_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = HabitatTheme.colors.warningCard,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = HabitatTheme.colors.onWarningContainer,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = warning,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = HabitatTheme.colors.onWarningContainer,
                            )
                        }
                    }
                }
            }

            item(key = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.properties_saved_title),
                            fontSize = 16.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HabitatTheme.colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${properties.size} configuraciones disponibles",
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            color = HabitatTheme.colors.textMuted,
                        )
                    }
                    Surface(
                        onClick = onCreateProperty,
                        enabled = !locked,
                        shape = RoundedCornerShape(12.dp),
                        color = if (locked) HabitatTheme.colors.heroSurface.copy(alpha = 0.4f) else HabitatTheme.colors.heroSurface,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Add,
                                contentDescription = null,
                                tint = HabitatTheme.colors.onHero,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = stringResource(R.string.properties_new_button).uppercase(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 1.1.sp,
                                color = HabitatTheme.colors.onHero,
                            )
                        }
                    }
                }
            }

            if (properties.isEmpty()) {
                item(key = "empty_properties") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = HabitatTheme.colors.surfaceContainerLowest,
                        border = BorderStroke(1.dp, HabitatTheme.colors.fieldBorder),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.AddHome,
                                contentDescription = null,
                                tint = HabitatTheme.colors.iconSoft,
                                modifier = Modifier.size(30.dp),
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = stringResource(R.string.properties_empty_title),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = HabitatTheme.colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.properties_empty_body),
                                fontSize = 12.sp,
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
                        enabled = !locked,
                        onSelect = { onSelectProperty(property) },
                        onEdit = { onEditProperty(property) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConnectionHeroCard(
    battery: Int,
    linkOnline: Boolean,
    freshness: TelemetryFreshness,
    latencyLabel: String,
    robotState: RobotState,
) {
    val (pillText, pillTone) = when (freshness) {
        TelemetryFreshness.Recent -> "Robot conectado" to PillTone.Success
        TelemetryFreshness.Stale -> "Datos antiguos" to PillTone.Warning
        TelemetryFreshness.Disconnected -> "Sin enlace" to PillTone.Error
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(HabitatTheme.colors.heroSurface)
            .border(1.dp, HabitatTheme.colors.heroOutlineSoft, RoundedCornerShape(28.dp)),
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
                        text = stringResource(R.string.properties_hero_title),
                        fontSize = 23.sp,
                        lineHeight = 29.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = (-0.46).sp,
                        color = HabitatTheme.colors.onHero,
                    )
                }
                RobotMark(compact = true)
            }
            Spacer(modifier = Modifier.height(20.dp))
            HorizontalDivider(color = HabitatTheme.colors.onHero.copy(alpha = 0.10f))
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TelemetryChip(
                    icon = Icons.Outlined.BatteryChargingFull,
                    text = "$battery%",
                )
                TelemetryChip(
                    icon = if (linkOnline) Icons.Outlined.Wifi else Icons.Outlined.WifiOff,
                    text = latencyLabel,
                    modifier = Modifier.weight(1f, fill = false),
                )
                TelemetryChip(
                    icon = Icons.Outlined.Speed,
                    text = robotState.label,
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
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = HabitatTheme.colors.accent,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = text,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            color = HabitatTheme.colors.onHero.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PropertyCard(
    property: Property,
    enabled: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(HabitatTheme.colors.iconContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Apartment,
                        contentDescription = null,
                        tint = HabitatTheme.colors.onSurface,
                        modifier = Modifier.size(22.dp),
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
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HabitatTheme.colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Icon(
                            imageVector = Icons.Outlined.ChevronRight,
                            contentDescription = "Planificar inspección",
                            tint = HabitatTheme.colors.iconNeutral,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = property.address,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = HabitatTheme.colors.textSubtle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(HabitatTheme.colors.chipContainer)
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "${property.rooms.size} ambientes",
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = HabitatTheme.colors.primary,
                            )
                        }
                        Text(
                            text = stringResource(R.string.properties_route_configured),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = HabitatTheme.colors.textMuted,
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
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocationOn,
                        contentDescription = null,
                        tint = HabitatTheme.colors.primary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = "${property.route.size} puntos guardados",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = HabitatTheme.colors.primary,
                    )
                }
                TextButton(
                    onClick = onEdit,
                    enabled = enabled,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.properties_edit_button),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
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
            latencyLabel = "Latencia simulada: 21 ms",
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
            latencyLabel = "Latencia simulada: 20 ms",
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
