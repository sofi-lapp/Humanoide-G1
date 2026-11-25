package ar.habitat.ui.screens

import android.content.res.Configuration
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Wifi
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.data.remote.DiscoveredRobot
import ar.habitat.ui.components.HabitatButton
import ar.habitat.ui.components.RobotScannerHero
import ar.habitat.ui.theme.*

/**
 * Pantalla de conexión. Ya no simula un escaneo de 3 s que siempre "encontraba" el robot: el robot se conoce
 * recién cuando el backend responde. La dirección del servidor es una opción avanzada, colapsada por defecto:
 * quien opera no debería ver "http://10.0.2.2" como lo primero de la app. El nombre del operador es obligatorio:
 * el backend acepta órdenes de un solo operador identificado.
 */
@Composable
fun ConnectScreen(
    onConnect: (serverUrl: String?, operatorName: String, pairingCode: String) -> Unit,
    connecting: Boolean = false,
    error: String = "",
    initialServerUrl: String = "",
    initialOperatorName: String = "",
    initialPairingCode: String = "",
    initiallyShowServer: Boolean = false,
    discoveredRobots: List<DiscoveredRobot> = emptyList(),
    discovering: Boolean = false,
    modifier: Modifier = Modifier,
) {
    // La última URL usada llega de DataStore; si todavía no hay ninguna, la del emulador.
    var serverUrl by rememberSaveable(initialServerUrl) { mutableStateOf(initialServerUrl.ifBlank { "http://10.0.2.2:8000" }) }
    var showServer by rememberSaveable { mutableStateOf(initiallyShowServer) }
    var operatorName by rememberSaveable(initialOperatorName) { mutableStateOf(initialOperatorName) }
    var pairingCode by rememberSaveable(initialPairingCode) { mutableStateOf(initialPairingCode) }
    // Sin nombre, el error es del nombre (se marca ahí); cualquier otro va junto a la dirección del servidor.
    val operatorError = error.isNotBlank() && operatorName.isBlank()
    // Si la conexión falla, el motivo está junto a la dirección: se despliega sola para poder corregirla.
    LaunchedEffect(error) { if (error.isNotBlank() && !operatorError) showServer = true }
    val connectTo = { url: String? -> onConnect(url, operatorName, pairingCode) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.heroBackground),
    ) {
        val heroHeight = maxHeight * 0.48f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            RobotScannerHero(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heroHeight),
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = this@BoxWithConstraints.maxHeight - heroHeight)
                    .clip(RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))
                    .background(HabitatTheme.colors.connectSheet)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 24.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .size(width = 48.dp, height = 6.dp)
                        .clip(CircleShape)
                        .background(HabitatTheme.colors.dragHandle),
                )
                Spacer(modifier = Modifier.height(20.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(HabitatTheme.colors.iconContainerSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.SmartToy,
                            contentDescription = null,
                            tint = HabitatTheme.colors.iconAccent,
                            modifier = Modifier.size(23.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.connect_eyebrow).uppercase(),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 1.54.sp,
                            color = HabitatTheme.colors.textMuted,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(if (connecting) R.string.connect_entering else R.string.connect_title),
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.7).sp,
                            color = HabitatTheme.colors.ink,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.connect_robot_name),
                            fontSize = 12.sp,
                            lineHeight = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = HabitatTheme.colors.textMuted,
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.connect_body),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = HabitatTheme.colors.textMuted,
                )

                Spacer(modifier = Modifier.height(16.dp))
                OutlinedTextField(
                    value = operatorName,
                    onValueChange = { operatorName = it.take(40) },
                    label = { Text(stringResource(R.string.connect_operator_label)) },
                    singleLine = true,
                    enabled = !connecting,
                    isError = operatorError,
                    supportingText = {
                        Text(
                            text = if (operatorError) error else stringResource(R.string.connect_operator_hint),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                Spacer(modifier = Modifier.height(8.dp))
                DiscoveredRobots(
                    robots = discoveredRobots,
                    discovering = discovering,
                    enabled = !connecting,
                    onConnect = { connectTo(it.url) },
                )

                // Un error sin desplegar la configuración igual se ve: el motivo nunca queda escondido.
                if (error.isNotBlank() && !showServer && !operatorError) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(text = error, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.error)
                }

                Spacer(modifier = Modifier.height(20.dp))
                HabitatButton(
                    text = stringResource(if (connecting) R.string.connect_cta_loading else R.string.connect_cta),
                    // Si hay un robot en la red, ese; si no, la dirección configurada abajo.
                    onClick = { connectTo(discoveredRobots.firstOrNull()?.url ?: serverUrl) },
                    enabled = !connecting,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(
                    onClick = { connectTo(null) },
                    enabled = !connecting,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text(stringResource(R.string.connect_demo), fontSize = 13.sp, color = HabitatTheme.colors.textMuted)
                }

                Spacer(modifier = Modifier.height(12.dp))
                ServerSettings(
                    expanded = showServer,
                    onToggle = { showServer = !showServer },
                    serverUrl = serverUrl,
                    onServerUrlChange = { serverUrl = it },
                    pairingCode = pairingCode,
                    onPairingCodeChange = { pairingCode = it },
                    error = if (operatorError) "" else error,
                    enabled = !connecting,
                )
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
) {
    when {
        robots.isNotEmpty() -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = stringResource(R.string.connect_found_in_network).uppercase(),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 1.54.sp,
                color = HabitatTheme.colors.textMuted,
            )
            robots.forEach { robot ->
                Surface(
                    onClick = { onConnect(robot) },
                    enabled = enabled,
                    shape = RoundedCornerShape(16.dp),
                    color = HabitatTheme.colors.surfaceContainerLowest,
                    border = BorderStroke(2.dp, HabitatTheme.colors.primary),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(Icons.Outlined.Wifi, contentDescription = null, tint = HabitatTheme.colors.iconAccent)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(robot.name, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = HabitatTheme.colors.ink)
                            Text(
                                text = listOf(robot.robot, robot.url.removePrefix("http://")).filter { it.isNotBlank() }.joinToString(" · "),
                                fontSize = 12.sp,
                                color = HabitatTheme.colors.textMuted,
                            )
                        }
                        Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = HabitatTheme.colors.ink)
                    }
                }
            }
        }
        discovering -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = HabitatTheme.colors.iconAccent)
            Text(stringResource(R.string.connect_searching), fontSize = 13.sp, color = HabitatTheme.colors.textMuted)
        }
        else -> Text(stringResource(R.string.connect_none_found), fontSize = 13.sp, lineHeight = 18.sp, color = HabitatTheme.colors.textMuted)
    }
}

/** Configuración avanzada: la dirección del backend. Colapsada muestra la dirección actual en una línea. */
@Composable
private fun ServerSettings(
    expanded: Boolean,
    onToggle: () -> Unit,
    serverUrl: String,
    onServerUrlChange: (String) -> Unit,
    pairingCode: String,
    onPairingCodeChange: (String) -> Unit,
    error: String,
    enabled: Boolean,
) {
    val expandedLabel = stringResource(R.string.cd_expanded)
    val collapsedLabel = stringResource(R.string.cd_collapsed)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .semantics { stateDescription = if (expanded) expandedLabel else collapsedLabel }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .defaultMinSize(minHeight = 24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Icons.Outlined.Dns, contentDescription = null, tint = HabitatTheme.colors.textMuted, modifier = Modifier.size(20.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.connect_server_section),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = HabitatTheme.colors.ink,
                    )
                    if (!expanded) {
                        Text(text = serverUrl, fontSize = 12.sp, color = HabitatTheme.colors.textMuted, maxLines = 1)
                    }
                }
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = HabitatTheme.colors.textMuted,
                    modifier = Modifier.rotate(if (expanded) 180f else 0f),
                )
            }
            AnimatedVisibility(visible = expanded) {
              Column {
                OutlinedTextField(
                    value = serverUrl,
                    onValueChange = onServerUrlChange,
                    label = { Text(stringResource(R.string.connect_server_label)) },
                    singleLine = true,
                    enabled = enabled,
                    isError = error.isNotBlank(),
                    supportingText = {
                        Text(
                            text = error.ifBlank { stringResource(R.string.connect_server_hint) },
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
                // Solo si el backend tiene HABITAT_PAIRING_CODE: evita que cualquiera en la red tome el robot.
                OutlinedTextField(
                    value = pairingCode,
                    onValueChange = onPairingCodeChange,
                    label = { Text(stringResource(R.string.connect_pairing_label)) },
                    singleLine = true,
                    enabled = enabled,
                    supportingText = { Text(stringResource(R.string.connect_pairing_hint), fontSize = 12.sp, lineHeight = 16.sp) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
              }
            }
        }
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
            onConnect = { _, _, _ -> },
            discoveredRobots = listOf(DiscoveredRobot("Habitat · notebook", "http://192.168.0.15:8000", "mujoco:depto_2_ambientes")),
        )
    }
}

@Preview(name = "Conectar · error", showBackground = true)
@Composable
private fun ConnectErrorPreview() {
    HabitatTheme {
        ConnectScreen(onConnect = { _, _, _ -> }, error = "No se pudo conectar con http://10.0.2.2:8000. Connection refused")
    }
}

// Modo oscuro: verifica que la hoja inferior y el texto sigan la paleta oscura
@Preview(name = "Conectar · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectDarkPreview() {
    HabitatTheme {
        ConnectScreen(onConnect = { _, _, _ -> }, initiallyShowServer = true)
    }
}
