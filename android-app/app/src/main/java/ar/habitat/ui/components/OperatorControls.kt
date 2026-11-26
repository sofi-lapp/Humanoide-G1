package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.model.Command
import ar.habitat.model.MissionStatus
import ar.habitat.ui.theme.*

@Composable
fun OperatorControls(
    missionStatus: MissionStatus,
    pauseOrResumeReason: String,
    returnReason: String,
    cancelReason: String,
    onRequestCommand: (Command) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primaryCmd = if (missionStatus == MissionStatus.Running) Command.C02 else Command.C03
    val primaryIcon = if (primaryCmd == Command.C02) Icons.Outlined.Pause else Icons.Outlined.PlayArrow

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = stringResource(R.string.mission_operator_commands),
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = HabitatTheme.colors.textMuted,
        )
        Spacer(modifier = Modifier.height(Spacing.sm))
        // Con fuente grande los dos botones pasan a ocupar una fila cada uno; si no, van lado a lado con el mismo alto.
        val stacked = isLargeFont()
        val primaryButton: @Composable (Modifier) -> Unit = { m ->
            HabitatButton(
                text = primaryCmd.label,
                onClick = { onRequestCommand(primaryCmd) },
                modifier = m,
                tone = ButtonTone.Secondary,
                enabled = pauseOrResumeReason.isBlank(),
                icon = primaryIcon,
            )
        }
        val returnButton: @Composable (Modifier) -> Unit = { m ->
            HabitatButton(
                text = Command.C05.label,
                onClick = { onRequestCommand(Command.C05) },
                modifier = m,
                tone = ButtonTone.Secondary,
                enabled = returnReason.isBlank(),
                icon = Icons.Outlined.LocationOn,
            )
        }
        if (stacked) {
            primaryButton(Modifier.fillMaxWidth())
            Spacer(modifier = Modifier.height(Spacing.sm))
            returnButton(Modifier.fillMaxWidth())
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                primaryButton(Modifier.weight(1f).fillMaxHeight())
                returnButton(Modifier.weight(1f).fillMaxHeight())
            }
        }
        Spacer(modifier = Modifier.height(Spacing.sm))
        HabitatButton(
            text = Command.C04.label,
            onClick = { onRequestCommand(Command.C04) },
            modifier = Modifier.fillMaxWidth(),
            tone = ButtonTone.Secondary,
            enabled = cancelReason.isBlank(),
            icon = Icons.Outlined.Close,
        )
        // Un motivo por grupo: si varios botones están deshabilitados por la misma causa, se explica una sola vez.
        listOf(pauseOrResumeReason, returnReason, cancelReason)
            .filter { it.isNotBlank() }
            .distinct()
            .forEach { DisabledHint(it) }
    }
}

@Composable
private fun DisabledHint(text: String, maxLines: Int = Int.MAX_VALUE) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = HabitatTheme.colors.textMuted,
        maxLines = maxLines,
        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = Spacing.sm, end = Spacing.sm, top = Spacing.xs),
    )
}

// El Scaffold mide esta superficie y reserva su alto real, también con fuentes grandes.
// La confirmación y la habilitación siguen siendo las de C06.
@Composable
fun GlobalStopBar(
    stopReason: String,
    onRequestCommand: (Command) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.surface,
        border = BorderStroke(1.dp, HabitatTheme.colors.cardBorder),
        shadowElevation = 6.dp,
    ) {
        Column(modifier = Modifier.padding(Spacing.sm)) {
            HabitatButton(
                text = Command.C06.label,
                onClick = { onRequestCommand(Command.C06) },
                modifier = Modifier.fillMaxWidth(),
                tone = ButtonTone.Danger,
                enabled = stopReason.isBlank(),
                icon = Icons.Outlined.GppMaybe,
            )
            DisabledHint(stopReason.ifBlank { stringResource(R.string.mission_stop_disclaimer) }, maxLines = 2)
        }
    }
}
