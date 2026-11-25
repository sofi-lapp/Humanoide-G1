package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.model.Command
import ar.habitat.model.MissionStatus
import ar.habitat.ui.theme.HabitatTheme

@Composable
fun OperatorControls(
    missionStatus: MissionStatus,
    pauseOrResumeReason: String,
    returnReason: String,
    cancelReason: String,
    stopReason: String,
    onRequestCommand: (Command) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryCmd = if (missionStatus == MissionStatus.Running) Command.C02 else Command.C03
    val primaryIcon = if (primaryCmd == Command.C02) Icons.Outlined.Pause else Icons.Outlined.PlayArrow

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.mission_operator_commands).uppercase(),
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.32.sp,
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                HabitatButton(
                    text = primaryCmd.label,
                    onClick = { onRequestCommand(primaryCmd) },
                    modifier = Modifier.fillMaxWidth(),
                    tone = ButtonTone.Secondary,
                    enabled = pauseOrResumeReason.isBlank(),
                    icon = primaryIcon,
                )
                if (pauseOrResumeReason.isNotBlank()) {
                    DisabledHint(pauseOrResumeReason)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                HabitatButton(
                    text = Command.C05.label,
                    onClick = { onRequestCommand(Command.C05) },
                    modifier = Modifier.fillMaxWidth(),
                    tone = ButtonTone.Secondary,
                    enabled = returnReason.isBlank(),
                    icon = Icons.Outlined.LocationOn,
                )
                if (returnReason.isNotBlank()) {
                    DisabledHint(returnReason)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        HabitatButton(
            text = Command.C04.label,
            onClick = { onRequestCommand(Command.C04) },
            modifier = Modifier.fillMaxWidth(),
            tone = ButtonTone.Secondary,
            enabled = cancelReason.isBlank(),
            icon = Icons.Outlined.Close,
        )
        if (cancelReason.isNotBlank()) {
            DisabledHint(cancelReason)
        }
        Spacer(modifier = Modifier.height(12.dp))
        HabitatButton(
            text = Command.C06.label,
            onClick = { onRequestCommand(Command.C06) },
            modifier = Modifier.fillMaxWidth(),
            tone = ButtonTone.Danger,
            enabled = stopReason.isBlank(),
            icon = Icons.Outlined.GppMaybe,
        )
        DisabledHint(
            text = stopReason.ifBlank {
                "Comando de software simulado: no reemplaza una parada de emergencia física."
            },
        )
    }
}

@Composable
private fun DisabledHint(text: String) {
    Text(
        text = text,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        color = HabitatTheme.colors.textMuted,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 4.dp),
    )
}

// Barra fija con la acción principal y la detención (Fitts): siempre al alcance aunque se desplace la lista.
// Los motivos de deshabilitado se ven en OperatorControls; la confirmación la pide el ViewModel.
@Composable
fun OperatorQuickBar(
    missionStatus: MissionStatus,
    pauseOrResumeReason: String,
    stopReason: String,
    onRequestCommand: (Command) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryCmd = if (missionStatus == MissionStatus.Running) Command.C02 else Command.C03
    val primaryIcon = if (primaryCmd == Command.C02) Icons.Outlined.Pause else Icons.Outlined.PlayArrow

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = HabitatTheme.colors.surface,
        border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            HabitatButton(
                text = primaryCmd.label,
                onClick = { onRequestCommand(primaryCmd) },
                modifier = Modifier.weight(1f),
                tone = ButtonTone.Secondary,
                enabled = pauseOrResumeReason.isBlank(),
                icon = primaryIcon,
            )
            HabitatButton(
                text = Command.C06.label,
                onClick = { onRequestCommand(Command.C06) },
                modifier = Modifier.weight(1f),
                tone = ButtonTone.Danger,
                enabled = stopReason.isBlank(),
                icon = Icons.Outlined.GppMaybe,
            )
        }
    }
}
