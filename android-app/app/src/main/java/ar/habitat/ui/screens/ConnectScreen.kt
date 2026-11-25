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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Sensors
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.ui.components.HabitatButton
import ar.habitat.ui.components.RobotScannerHero
import ar.habitat.ui.theme.*
import kotlinx.coroutines.delay

enum class ConnectPhase {
    Scanning,
    Found,
    Entering,
}

@Composable
fun ConnectScreen(
    onConnect: (serverUrl: String?) -> Unit,
    initialPhase: ConnectPhase = ConnectPhase.Scanning,
    connecting: Boolean = false,
    error: String = "",
    initialServerUrl: String = "",
    modifier: Modifier = Modifier,
) {
    var phase by rememberSaveable { mutableStateOf(initialPhase) }
    // La última URL usada llega de DataStore; si todavía no hay ninguna, la del emulador.
    var serverUrl by rememberSaveable(initialServerUrl) { mutableStateOf(initialServerUrl.ifBlank { "http://10.0.2.2:8000" }) }
    var demoMode by rememberSaveable { mutableStateOf(false) }

    // Si el intento de conexión falló, vuelve a la selección para corregir la dirección.
    LaunchedEffect(connecting) {
        if (!connecting && error.isNotBlank() && phase == ConnectPhase.Entering) phase = ConnectPhase.Found
    }

    LaunchedEffect(phase) {
        when (phase) {
            ConnectPhase.Scanning -> {
                delay(3000L)
                phase = ConnectPhase.Found
            }
            ConnectPhase.Entering -> {
                delay(600L)
                onConnect(if (demoMode) null else serverUrl)
            }
            ConnectPhase.Found -> Unit
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "scanPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "pulseAlpha",
    )

    val progress by animateFloatAsState(
        targetValue = when (phase) {
            ConnectPhase.Scanning -> 0.58f
            ConnectPhase.Found -> 0.86f
            ConnectPhase.Entering -> 1f
        },
        animationSpec = tween(700),
        label = "scanProgress",
    )

    val isScanning = phase == ConnectPhase.Scanning
    val isEntering = phase == ConnectPhase.Entering

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.heroBackground),
    ) {
        val heroHeight = maxHeight * 0.62f

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            RobotScannerHero(
                found = !isScanning,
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
                            .background(if (isScanning) HabitatTheme.colors.toggleTrack else HabitatTheme.colors.iconContainerSoft),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (isScanning) Icons.Outlined.Sensors else Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (isScanning) HabitatTheme.colors.ink else HabitatTheme.colors.iconAccent,
                            modifier = Modifier
                                .size(23.dp)
                                .alpha(if (isScanning) pulseAlpha else 1f),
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
                            text = when (phase) {
                                ConnectPhase.Scanning -> stringResource(R.string.connect_scanning)
                                ConnectPhase.Found -> stringResource(R.string.connect_found)
                                ConnectPhase.Entering -> stringResource(R.string.connect_entering)
                            },
                            fontSize = 20.sp,
                            lineHeight = 25.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.7).sp,
                            color = HabitatTheme.colors.ink,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (isScanning) Icons.Outlined.Sensors else Icons.Outlined.Wifi,
                                contentDescription = null,
                                tint = HabitatTheme.colors.textMuted,
                                modifier = Modifier
                                    .size(13.dp)
                                    .alpha(if (isScanning) pulseAlpha else 1f),
                            )
                            Text(
                                text = if (isScanning) {
                                    stringResource(R.string.connect_scanning_sub)
                                } else {
                                    stringResource(R.string.connect_robot_name)
                                },
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = HabitatTheme.colors.textMuted,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(HabitatTheme.colors.cardBorder),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress)
                            .alpha(if (isScanning) pulseAlpha else 1f)
                            .clip(CircleShape)
                            .background(
                                Brush.horizontalGradient(listOf(HabitatTheme.colors.accentDeep, HabitatTheme.colors.accent)),
                            ),
                    )
                }

                if (isScanning) {
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.connect_scanning_hint),
                        fontSize = 11.sp,
                        lineHeight = 16.sp,
                        color = HabitatTheme.colors.textMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Spacer(modifier = Modifier.height(20.dp))
                    Text(
                        text = stringResource(R.string.connect_available).uppercase(),
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontWeight = FontWeight.ExtraBold,
                        letterSpacing = 1.54.sp,
                        color = HabitatTheme.colors.textMuted,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = serverUrl,
                        onValueChange = { serverUrl = it },
                        label = { Text(stringResource(R.string.connect_server_label)) },
                        singleLine = true,
                        enabled = !isEntering,
                        isError = error.isNotBlank(),
                        supportingText = {
                            Text(
                                text = error.ifBlank { stringResource(R.string.connect_server_hint) },
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        onClick = {
                            if (!isEntering) {
                                demoMode = false
                                phase = ConnectPhase.Entering
                            }
                        },
                        enabled = !isEntering,
                        shape = RoundedCornerShape(16.dp),
                        color = HabitatTheme.colors.surfaceContainerLowest,
                        border = BorderStroke(2.dp, HabitatTheme.colors.primary),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(HabitatTheme.colors.heroSurface)
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Image(
                                    painter = painterResource(R.drawable.unitree_full),
                                    contentDescription = stringResource(R.string.cd_unitree),
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.connect_robot_name),
                                    fontSize = 14.sp,
                                    lineHeight = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = HabitatTheme.colors.ink,
                                )
                                Text(
                                    text = stringResource(R.string.connect_card_sub),
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = HabitatTheme.colors.textMuted,
                                )
                            }
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = HabitatTheme.colors.ink,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(16.dp))
                    HabitatButton(
                        text = if (isEntering) {
                            stringResource(R.string.connect_cta_loading)
                        } else {
                            stringResource(R.string.connect_cta)
                        },
                        onClick = {
                            demoMode = false
                            phase = ConnectPhase.Entering
                        },
                        enabled = !isEntering,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        onClick = {
                            demoMode = true
                            phase = ConnectPhase.Entering
                        },
                        enabled = !isEntering,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                    ) {
                        Text(stringResource(R.string.connect_demo), fontSize = 12.sp, color = HabitatTheme.colors.textMuted)
                    }
                }
            }
        }
    }
}

@Preview(name = "Buscando robot", showBackground = true)
@Composable
private fun ConnectScanningPreview() {
    HabitatTheme {
        ConnectScreen(onConnect = { _ -> }, initialPhase = ConnectPhase.Scanning)
    }
}

@Preview(name = "Robot encontrado", showBackground = true)
@Composable
private fun ConnectFoundPreview() {
    HabitatTheme {
        ConnectScreen(onConnect = { _ -> }, initialPhase = ConnectPhase.Found)
    }
}

// Modo oscuro: verifica que la hoja inferior y el texto sigan la paleta oscura
@Preview(name = "Robot encontrado · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun ConnectFoundDarkPreview() {
    HabitatTheme {
        ConnectScreen(onConnect = { _ -> }, initialPhase = ConnectPhase.Found)
    }
}
