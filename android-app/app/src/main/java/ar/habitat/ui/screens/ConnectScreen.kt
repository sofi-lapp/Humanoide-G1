package ar.habitat.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.data.remote.DiscoveredRobot
import ar.habitat.ui.components.HabitatButton
import ar.habitat.ui.components.RobotScannerHero
import ar.habitat.ui.state.ConnectStep
import ar.habitat.ui.theme.*

/**
 * Pantalla de conexión. Ya no simula un escaneo de 3 s que siempre "encontraba" el robot: el robot se conoce
 * recién cuando el backend responde. Dos pasos en la misma hoja: 1) quién opera
 * (el nombre es obligatorio: el backend acepta órdenes de un solo operador identificado) y 2) qué robot. La
 * dirección del servidor es un último recurso que se despliega a pedido: nadie debería ver "http://10.0.2.2" primero.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectScreen(
    step: ConnectStep = ConnectStep.Operator,
    onContinue: (operatorName: String) -> Unit = {},
    onChangeOperator: () -> Unit = {},
    onConnectSelected: (operatorName: String, pairingCode: String) -> Unit,
    onConnectAddress: (serverUrl: String, operatorName: String, pairingCode: String) -> Unit = { _, _, _ -> },
    onConnectDemo: (operatorName: String, pairingCode: String) -> Unit = { _, _ -> },
    connecting: Boolean = false,
    error: String = "",
    initialServerUrl: String = "",
    initialOperatorName: String = "",
    initialPairingCode: String = "",
    initiallyShowServer: Boolean = false,
    discoveredRobots: List<DiscoveredRobot> = emptyList(),
    discovering: Boolean = false,
    onSearchAgain: () -> Unit = {},
    selectedRobotUrl: String? = null,
    onSelectRobot: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    // La última URL usada llega de DataStore; si todavía no hay ninguna, la del emulador.
    var serverUrl by rememberSaveable { mutableStateOf(initialServerUrl.ifBlank { "http://10.0.2.2:8000" }) }
    var manualEndpointEdited by rememberSaveable { mutableStateOf(false) }
    // DataStore puede llegar después: nunca pisa una dirección que el operador ya editó.
    LaunchedEffect(initialServerUrl) {
        if (!manualEndpointEdited) serverUrl = initialServerUrl.ifBlank { "http://10.0.2.2:8000" }
    }
    val manualEndpointBlank = manualEndpointEdited && serverUrl.isBlank()
    var showServer by rememberSaveable { mutableStateOf(initiallyShowServer) }
    var operatorName by rememberSaveable(initialOperatorName) { mutableStateOf(initialOperatorName) }
    var pairingCode by rememberSaveable(initialPairingCode) { mutableStateOf(initialPairingCode) }
    // Sin nombre, el error es del nombre (se marca ahí); cualquier otro va junto a la dirección del servidor.
    val operatorError = error.isNotBlank() && operatorName.isBlank()

    // La hoja mide lo que mide su contenido; el hero ocupa el resto y se achica si hace falta (teclado, fuente grande).
    val listMaxHeight = (LocalConfiguration.current.screenHeightDp * 0.4f).dp
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.heroBackground)
            .statusBarsPadding()
            .imePadding(),
    ) {
        RobotScannerHero(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .background(HabitatTheme.colors.connectSheet)
                // Con el teclado abierto el inset de navegación ya lo cubre imePadding: no se suma dos veces.
                .navigationBarsPadding()
                .padding(horizontal = Spacing.xl, vertical = Spacing.xl),
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .size(width = 48.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.dragHandle),
            )
            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(if (step == ConnectStep.Operator) R.string.connect_step_1 else R.string.connect_step_2),
                style = MaterialTheme.typography.labelMedium,
                color = HabitatTheme.colors.textMuted,
            )
            Spacer(modifier = Modifier.height(Spacing.xs))
            Text(
                text = stringResource(
                    if (step == ConnectStep.Operator) R.string.connect_who_title else R.string.connect_pick_title,
                ),
                style = MaterialTheme.typography.headlineSmall,
                color = HabitatTheme.colors.ink,
            )
            Spacer(modifier = Modifier.height(12.dp))

            if (step == ConnectStep.Operator) {
                OutlinedTextField(
                    value = operatorName,
                    onValueChange = { operatorName = it.take(40) },
                    textStyle = FieldTextStyle,
                    label = { Text(stringResource(R.string.connect_operator_label)) },
                    singleLine = true,
                    isError = operatorError,
                    supportingText = {
                        Text(
                            text = if (operatorError) error else stringResource(R.string.connect_operator_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(modifier = Modifier.height(8.dp))
                HabitatButton(
                    text = stringResource(R.string.connect_continue),
                    onClick = { onContinue(operatorName) },
                    enabled = operatorName.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val selectedRobot = discoveredRobots.firstOrNull { it.url == selectedRobotUrl }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.connect_operating_as, operatorName.trim()),
                        style = MaterialTheme.typography.bodyMedium,
                        color = HabitatTheme.colors.textMuted,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onChangeOperator, enabled = !connecting) {
                        Text(stringResource(R.string.connect_change), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
                Spacer(modifier = Modifier.height(Spacing.sm))
                // Lo que puede crecer (robots, dirección manual) scrollea; las acciones de abajo quedan fijas.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    Box(modifier = Modifier.heightIn(max = listMaxHeight).verticalScroll(rememberScrollState())) {
                        DiscoveredRobots(
                            robots = discoveredRobots,
                            discovering = discovering,
                            enabled = !connecting,
                            connecting = connecting,
                            selectedUrl = selectedRobotUrl,
                            onSelect = onSelectRobot,
                            onSearchAgain = onSearchAgain,
                            canSearchAgain = !showServer,
                        )
                    }

                    // Un error sin la dirección manual desplegada igual se ve: el motivo nunca queda escondido.
                    if (error.isNotBlank() && !showServer) {
                        Spacer(modifier = Modifier.height(Spacing.md))
                        Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }

                    AnimatedVisibility(visible = showServer) {
                        Column {
                            Spacer(modifier = Modifier.height(Spacing.sm))
                            ManualAddress(
                                serverUrl = serverUrl,
                                onServerUrlChange = {
                                    manualEndpointEdited = true
                                    serverUrl = it
                                },
                                pairingCode = pairingCode,
                                onPairingCodeChange = { pairingCode = it },
                                error = if (manualEndpointBlank) stringResource(R.string.connect_server_required) else error,
                                enabled = !connecting,
                            )
                        }
                    }
                }
                // Un único primario: con la dirección manual desplegada conecta a esa dirección; si no, al robot elegido.
                if (discoveredRobots.isNotEmpty() || showServer) {
                    Spacer(modifier = Modifier.height(Spacing.md))
                    val manual = showServer
                    HabitatButton(
                        text = when {
                            connecting -> stringResource(R.string.connect_cta_loading)
                            manual -> stringResource(R.string.connect_cta_address)
                            else -> stringResource(R.string.connect_connect_to, stringResource(R.string.connect_robot_name))
                        },
                        onClick = { if (manual) onConnectAddress(serverUrl, operatorName, pairingCode) else onConnectSelected(operatorName, pairingCode) },
                        enabled = !connecting && if (manual) serverUrl.isNotBlank() else selectedRobot != null,
                        loading = connecting,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                // Alternativas: links livianos con ícono, sin contenedor, lado a lado (pasan a dos filas si no entran).
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    LinkAction(
                        text = stringResource(R.string.connect_manual_toggle),
                        icon = Icons.Outlined.Edit,
                        onClick = { showServer = !showServer },
                        enabled = !connecting,
                        modifier = Modifier.weight(1f),
                    )
                    LinkAction(
                        text = stringResource(R.string.connect_demo),
                        icon = Icons.Outlined.PlayArrow,
                        onClick = { onConnectDemo(operatorName, pairingCode) },
                        enabled = !connecting,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** Robots que se anunciaron en la red (mDNS), como lista de selección única. Mientras busca lo dice; si no encuentra, ofrece repetir. */
@Composable
private fun DiscoveredRobots(
    robots: List<DiscoveredRobot>,
    discovering: Boolean,
    enabled: Boolean,
    selectedUrl: String?,
    onSelect: (String) -> Unit,
    connecting: Boolean = false,
    onSearchAgain: () -> Unit = {},
    canSearchAgain: Boolean = true,
) {
    when {
        robots.isNotEmpty() -> Column(
            modifier = Modifier.selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            robots.forEach { robot ->
                RobotRow(
                    robot = robot,
                    selected = robot.url == selectedUrl,
                    enabled = enabled,
                    onSelect = { onSelect(robot.url) },
                )
            }
        }
        connecting -> Unit
        else -> RobotSearchState(searching = discovering, onSearchAgain = onSearchAgain, canSearchAgain = canSearchAgain)
    }
}

/** Fila seleccionable (semántica de radio): sin borde por defecto; elegida, borde primario de 2 dp y check. */
@Composable
private fun RobotRow(robot: DiscoveredRobot, selected: Boolean, enabled: Boolean, onSelect: () -> Unit) {
    val available = stringResource(R.string.connect_robot_available)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = if (selected) BorderStroke(2.dp, HabitatTheme.colors.primary) else null,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            modifier = Modifier.padding(Spacing.md),
        ) {
            // Mismo degradé que el hero superior: la miniatura se integra en vez de verse como un recuadro negro pegado.
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(Brush.verticalGradient(listOf(HabitatTheme.colors.heroSurface, HabitatTheme.colors.heroBackgroundBottom))),
            ) {
                Image(
                    painter = painterResource(R.drawable.unitree_full),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().padding(Spacing.xs),
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                // Nombre amigable: ni el adaptador/escenario ni IP:puerto son para quien opera.
                Text(stringResource(R.string.connect_robot_name), style = MaterialTheme.typography.titleLarge, color = HabitatTheme.colors.ink)
                Text(
                    text = robot.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(HabitatTheme.colors.accentStrong))
                    Text(text = available, style = MaterialTheme.typography.labelSmall, color = HabitatTheme.colors.textMuted)
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Outlined.CheckCircle,
                    contentDescription = null,
                    tint = HabitatTheme.colors.primary,
                    modifier = Modifier.size(IconSize.bar),
                )
            }
        }
    }
}

/** Acción alternativa liviana: texto en color primario con ícono, sin contenedor ni borde. */
@Composable
private fun LinkAction(text: String, icon: ImageVector, onClick: () -> Unit, enabled: Boolean, modifier: Modifier = Modifier) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = HabitatTheme.colors.primary),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
        modifier = modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(IconSize.inline))
        Spacer(modifier = Modifier.width(Spacing.xs))
        Text(text = text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }
}

/**
 * Estado sin robots: un radar con pulsos alrededor de la miniatura del G1. Mientras busca los anillos se expanden;
 * si la búsqueda terminó sin resultados quedan quietos y se ofrece repetirla.
 */
@Composable
private fun RobotSearchState(searching: Boolean, onSearchAgain: () -> Unit, canSearchAgain: Boolean = true) {
    val ring = HabitatTheme.colors.accent
    val transition = rememberInfiniteTransition(label = "radar")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 2400, easing = LinearEasing)),
        label = "radarPhase",
    )
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(modifier = Modifier.size(120.dp), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.matchParentSize()) {
                val maxRadius = size.minDimension / 2f
                val minRadius = maxRadius * 0.42f
                if (searching) {
                    // Tres ondas desfasadas: nacen junto a la miniatura y se desvanecen al expandirse.
                    repeat(3) { i ->
                        val t = (phase + i / 3f) % 1f
                        drawCircle(
                            color = ring.copy(alpha = 0.9f * (1f - t)),
                            radius = minRadius + (maxRadius - minRadius) * t,
                            style = Stroke(width = 2.dp.toPx()),
                        )
                    }
                } else {
                    drawCircle(color = ring.copy(alpha = 0.28f), radius = maxRadius * 0.72f, style = Stroke(width = 1.5.dp.toPx()))
                    drawCircle(color = ring.copy(alpha = 0.14f), radius = maxRadius, style = Stroke(width = 1.dp.toPx()))
                }
            }
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.heroBackground),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.unitree_full),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    alpha = if (searching) 0.9f else 0.45f,
                    modifier = Modifier.fillMaxSize().padding(Spacing.sm),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(if (searching) R.string.connect_searching else R.string.connect_none_found),
            style = MaterialTheme.typography.titleMedium,
            color = HabitatTheme.colors.ink,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(Spacing.xs))
        Text(
            text = stringResource(if (searching) R.string.connect_searching_hint else R.string.connect_none_hint),
            style = MaterialTheme.typography.bodySmall,
            color = HabitatTheme.colors.textMuted,
            textAlign = TextAlign.Center,
        )
        if (!searching && canSearchAgain) {
            Spacer(modifier = Modifier.height(12.dp))
            HabitatButton(
                text = stringResource(R.string.connect_search_again),
                onClick = onSearchAgain,
                icon = Icons.Outlined.Refresh,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Dirección manual del backend (y código de emparejamiento), para cuando el robot no se anuncia en la red. */
@Composable
private fun ManualAddress(
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    pairingCode: String,
    onPairingCodeChange: (String) -> Unit,
    error: String,
    enabled: Boolean,
) {
    Column {
        OutlinedTextField(
            value = serverUrl,
            onValueChange = onServerUrlChange,
            textStyle = FieldTextStyle,
            label = { Text(stringResource(R.string.connect_server_label)) },
            singleLine = true,
            enabled = enabled,
            isError = error.isNotBlank(),
            supportingText = {
                Text(
                    text = error.ifBlank { stringResource(R.string.connect_server_hint) },
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            modifier = Modifier.fillMaxWidth(),
        )
        // Solo si el backend tiene HABITAT_PAIRING_CODE: evita que cualquiera en la red tome el robot.
        OutlinedTextField(
            value = pairingCode,
            onValueChange = onPairingCodeChange,
            textStyle = FieldTextStyle,
            label = { Text(stringResource(R.string.connect_pairing_label)) },
            singleLine = true,
            enabled = enabled,
            supportingText = { Text(stringResource(R.string.connect_pairing_hint), style = MaterialTheme.typography.bodySmall) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Preview(name = "Conectar", showBackground = true)
@Composable
private fun ConnectPreview() {
    HabitatTheme {
        ConnectScreen(onConnectSelected = { _, _ -> })
    }
}

@Preview(name = "Conectar · robot en la red", showBackground = true)
@Composable
private fun ConnectFoundPreview() {
    HabitatTheme {
        ConnectScreen(
            step = ConnectStep.Robot,
            initialOperatorName = "Tester",
            onConnectSelected = { _, _ -> },
            discoveredRobots = listOf(DiscoveredRobot("Habitat · notebook", "http://192.168.0.15:8000", "mujoco:depto_2_ambientes")),
            selectedRobotUrl = "http://192.168.0.15:8000",
        )
    }
}

@Preview(name = "Conectar · error", showBackground = true)
@Composable
private fun ConnectErrorPreview() {
    HabitatTheme {
        ConnectScreen(step = ConnectStep.Robot, initialOperatorName = "Tester", onConnectSelected = { _, _ -> }, error = "No se pudo conectar con http://10.0.2.2:8000. Connection refused")
    }
}

// Modo oscuro: verifica que la hoja inferior y el texto sigan la paleta oscura
@Preview(name = "Conectar · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectDarkPreview() {
    HabitatTheme {
        ConnectScreen(step = ConnectStep.Robot, onConnectSelected = { _, _ -> }, initialOperatorName = "Tester", initiallyShowServer = true)
    }
}
