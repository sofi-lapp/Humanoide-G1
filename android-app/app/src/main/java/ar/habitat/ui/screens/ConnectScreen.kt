package ar.habitat.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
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
    onConnect: (serverUrl: String?, operatorName: String, pairingCode: String) -> Unit,
    connecting: Boolean = false,
    error: String = "",
    initialServerUrl: String = "",
    initialOperatorName: String = "",
    initialPairingCode: String = "",
    initiallyShowServer: Boolean = false,
    discoveredRobots: List<DiscoveredRobot> = emptyList(),
    discovering: Boolean = false,
    onSearchAgain: () -> Unit = {},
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
    val connectTo = { url: String? -> onConnect(url, operatorName, pairingCode) }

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
                // Lo que puede crecer (robots, dirección manual) scrollea; las acciones de abajo quedan fijas.
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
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
                    Box(modifier = Modifier.heightIn(max = listMaxHeight).verticalScroll(rememberScrollState())) {
                        DiscoveredRobots(
                            robots = discoveredRobots,
                            discovering = discovering,
                            enabled = !connecting,
                            connecting = connecting,
                            onConnect = { connectTo(it.url) },
                            onSearchAgain = onSearchAgain,
                        )
                    }

                    // Un error sin la dirección manual desplegada igual se ve: el motivo nunca queda escondido.
                    if (error.isNotBlank() && !showServer) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(text = error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                    }

                    AnimatedVisibility(visible = showServer) {
                        Column {
                            Spacer(modifier = Modifier.height(8.dp))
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
                            Spacer(modifier = Modifier.height(8.dp))
                            HabitatButton(
                                text = stringResource(if (connecting) R.string.connect_cta_loading else R.string.connect_cta),
                                onClick = { if (serverUrl.isNotBlank()) connectTo(serverUrl) },
                                enabled = !connecting && serverUrl.isNotBlank(),
                                loading = connecting,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                // Acciones secundarias: píldoras compactas con ícono, lado a lado (se acomodan en dos filas si no entran).
                FlowRow(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    SecondaryPill(
                        text = stringResource(R.string.connect_manual_toggle),
                        icon = Icons.Outlined.Edit,
                        onClick = { showServer = !showServer },
                        enabled = !connecting,
                    )
                    SecondaryPill(
                        text = stringResource(R.string.connect_demo),
                        icon = Icons.Outlined.PlayArrow,
                        onClick = { connectTo(null) },
                        enabled = !connecting,
                    )
                }
            }
        }
    }
}

/** Robots que se anunciaron en la red (mDNS). Mientras busca lo dice; si no encuentra, sugiere la dirección manual. */
@Composable
private fun DiscoveredRobots(
    robots: List<DiscoveredRobot>,
    discovering: Boolean,
    enabled: Boolean,
    onConnect: (DiscoveredRobot) -> Unit,
    connecting: Boolean = false,
    onSearchAgain: () -> Unit = {},
) {
    when {
        robots.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            robots.forEach { robot ->
                Surface(
                    onClick = { onConnect(robot) },
                    enabled = enabled,
                    shape = MaterialTheme.shapes.medium,
                    color = HabitatTheme.colors.surfaceContainerLowest,
                    border = BorderStroke(2.dp, HabitatTheme.colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(72.dp)
                                    .clip(MaterialTheme.shapes.medium)
                                    .background(HabitatTheme.colors.heroBackground),
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.unitree_full),
                                    contentDescription = null,
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize().padding(4.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                // Nombre amigable: ni el adaptador/escenario ni IP:puerto son para quien opera.
                                Text(stringResource(R.string.connect_robot_name), style = MaterialTheme.typography.headlineSmall, color = HabitatTheme.colors.ink)
                                Text(
                                    text = robot.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HabitatTheme.colors.textMuted,
                                )
                            }
                        }
                        HabitatButton(
                            text = stringResource(if (connecting) R.string.connect_cta_loading else R.string.connect_connect),
                            onClick = { onConnect(robot) },
                            enabled = enabled,
                            loading = connecting,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        connecting -> Unit
        else -> RobotSearchState(searching = discovering, onSearchAgain = onSearchAgain)
    }
}

/** Acción secundaria compacta: contorno y color primario con ícono, para que se lea como botón sin competir con el principal. */
@Composable
private fun SecondaryPill(text: String, icon: ImageVector, onClick: () -> Unit, enabled: Boolean) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        border = BorderStroke(1.dp, if (enabled) HabitatTheme.colors.primary.copy(alpha = 0.45f) else HabitatTheme.colors.disabledContainer),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = HabitatTheme.colors.primary),
        contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.sm),
        modifier = Modifier.defaultMinSize(minHeight = 48.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(IconSize.inline))
        Spacer(modifier = Modifier.width(Spacing.sm))
        Text(text = text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

/**
 * Estado sin robots: un radar con pulsos alrededor de la miniatura del G1. Mientras busca los anillos se expanden;
 * si la búsqueda terminó sin resultados quedan quietos y se ofrece repetirla.
 */
@Composable
private fun RobotSearchState(searching: Boolean, onSearchAgain: () -> Unit) {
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
        if (!searching) {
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
        ConnectScreen(onConnect = { _, _, _ -> })
    }
}

@Preview(name = "Conectar · robot en la red", showBackground = true)
@Composable
private fun ConnectFoundPreview() {
    HabitatTheme {
        ConnectScreen(
            step = ConnectStep.Robot,
            initialOperatorName = "Tester",
            onConnect = { _, _, _ -> },
            discoveredRobots = listOf(DiscoveredRobot("Habitat · notebook", "http://192.168.0.15:8000", "mujoco:depto_2_ambientes")),
        )
    }
}

@Preview(name = "Conectar · error", showBackground = true)
@Composable
private fun ConnectErrorPreview() {
    HabitatTheme {
        ConnectScreen(step = ConnectStep.Robot, initialOperatorName = "Tester", onConnect = { _, _, _ -> }, error = "No se pudo conectar con http://10.0.2.2:8000. Connection refused")
    }
}

// Modo oscuro: verifica que la hoja inferior y el texto sigan la paleta oscura
@Preview(name = "Conectar · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectDarkPreview() {
    HabitatTheme {
        ConnectScreen(step = ConnectStep.Robot, onConnect = { _, _, _ -> }, initialOperatorName = "Tester", initiallyShowServer = true)
    }
}
