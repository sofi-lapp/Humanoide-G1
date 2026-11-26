package ar.habitat.ui.components

import ar.habitat.ui.state.ui
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.habitat.R
import ar.habitat.model.AlertItem
import ar.habitat.model.AlertKind
import ar.habitat.model.AlertSeverity
import ar.habitat.ui.theme.*
import kotlinx.coroutines.delay

@Composable
fun IncidentPopupDialog(
    alert: AlertItem,
    onClose: () -> Unit,
    onViewAlert: () -> Unit,
) {
    val isCritical = alert.severity == AlertSeverity.Critical
    val stripeColor = if (isCritical) HabitatTheme.colors.errorStripe else HabitatTheme.colors.warning
    val iconBoxBg = if (isCritical) HabitatTheme.colors.critical else HabitatTheme.colors.warning
    val iconTint = if (isCritical) HabitatTheme.colors.onCritical else HabitatTheme.colors.onWarning
    val labelColor = if (isCritical) HabitatTheme.colors.errorPopupLabel else HabitatTheme.colors.warning
    val haptics = LocalHapticFeedback.current

    // Alarma crítica: realimentación redundante (vibración + tono corto) además de lo visual
    LaunchedEffect(alert.id) {
        if (isCritical) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            val tone = runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) }.getOrNull()
            try {
                tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 300)
                delay(350)
            } finally {
                tone?.release()
            }
        }
    }

    Dialog(
        onDismissRequest = onClose,
        // Una crítica no se descarta tocando afuera ni con "atrás": sólo con los botones explícitos
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !isCritical,
            dismissOnClickOutside = !isCritical,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            // Superficie del tema (clara u oscura): el rojo/ámbar queda solo en franja, ícono y botón principal.
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                shape = MaterialTheme.shapes.large,
                color = HabitatTheme.colors.surface,
                border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
                shadowElevation = 14.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(stripeColor),
                    )
                    Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 20.dp)) {
                        // Ícono, severidad y cierre en una fila: el título de abajo arranca en el mismo borde izquierdo.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(MaterialTheme.shapes.small)
                                    .background(iconBoxBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isCritical) Icons.Outlined.GppMaybe else Icons.Outlined.WarningAmber,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(IconSize.row),
                                )
                            }
                            Text(
                                text = alert.severity.label.ui(),
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (isCritical) HabitatTheme.colors.error else HabitatTheme.colors.warningAccent,
                            )
                            // Área táctil de 48dp con el círculo visible de 32dp
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                                    .clickable(role = Role.Button, onClick = onClose),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clip(CircleShape)
                                        .background(HabitatTheme.colors.onSurface.copy(alpha = 0.08f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.cd_close),
                                        tint = HabitatTheme.colors.onSurface,
                                        modifier = Modifier.size(IconSize.inline),
                                    )
                                }
                            }
                        }
                        Column(modifier = Modifier.padding(end = 8.dp)) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = alert.text.ui(),
                                style = MaterialTheme.typography.headlineSmall,
                                color = HabitatTheme.colors.onSurface,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.alerts_popup_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = HabitatTheme.colors.textSubtle,
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                HabitatButton(
                                    text = stringResource(R.string.alerts_popup_close),
                                    onClick = onClose,
                                    tone = ButtonTone.Secondary,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                                HabitatButton(
                                    text = stringResource(R.string.alerts_popup_view),
                                    onClick = onViewAlert,
                                    tone = if (isCritical) ButtonTone.Danger else ButtonTone.Primary,
                                    modifier = Modifier.weight(1f).fillMaxHeight(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Alerta advertencia", showBackground = true)
@Composable
private fun IncidentWarningPreview() {
    HabitatTheme {
        IncidentPopupDialog(
            alert = AlertItem(
                id = "a-9",
                text = "Paso bloqueado: requiere intervención independiente del conteo",
                severity = AlertSeverity.Warning,
                acknowledged = false,
                active = true,
                occurredAtMs = System.currentTimeMillis(),
                kind = AlertKind.BLOCKED_PATH,
            ),
            onClose = {},
            onViewAlert = {},
        )
    }
}
