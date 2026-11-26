package ar.habitat.ui.components

import ar.habitat.ui.state.ui
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.*
import ar.habitat.ui.theme.*

@Composable
fun ConfirmationDialog(
    command: Command,
    description: String,
    property: Property?,
    scenario: Scenario,
    battery: Int,
    freshness: TelemetryFreshness,
    presenceChecked: Boolean,
    confirmEnabled: Boolean,
    onPresenceChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    HabitatDialogShell(onDismiss = onDismiss) {
                    Text(
                        text = if (command == Command.C07) stringResource(R.string.dialog_ack_critical_title)
                        else stringResource(R.string.dialog_confirm_title, command.label),
                        style = MaterialTheme.typography.headlineSmall,
                        color = HabitatTheme.colors.onSurface,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyLarge,
                        color = HabitatTheme.colors.textSubtle,
                    )
                    if (command == Command.C01 && property != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = HabitatTheme.colors.surfaceContainerLowest,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                            ) {
                                SummaryRow(stringResource(R.string.dialog_summary_property), property.name)
                                SummaryRow(
                                    stringResource(R.string.dialog_summary_route),
                                    stringResource(R.string.dialog_summary_route_value, property.route.joinToString(" → ")),
                                )
                                SummaryRow(stringResource(R.string.dialog_summary_scenario), scenario.label.ui())
                                SummaryRow(stringResource(R.string.metric_battery), stringResource(R.string.percent_value, battery))
                                SummaryRow(
                                    stringResource(R.string.metric_link),
                                    stringResource(
                                        if (freshness == TelemetryFreshness.Recent) R.string.metric_link_recent else R.string.dialog_link_unverified,
                                    ),
                                )
                            }
                        }
                    }
                    if (command == Command.C07) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = HabitatTheme.colors.warningCard,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPresenceChange(!presenceChecked) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = presenceChecked,
                                    onCheckedChange = onPresenceChange,
                                    colors = CheckboxDefaults.colors(checkedColor = HabitatTheme.colors.primary),
                                )
                                Text(
                                    text = stringResource(R.string.dialog_c07_presence),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HabitatTheme.colors.onSurface,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                    HabitatButton(
                        text = command.label,
                        onClick = onConfirm,
                        modifier = Modifier.fillMaxWidth(),
                        tone = if (command == Command.C06 || command == Command.C04) ButtonTone.Danger else ButtonTone.Primary,
                        enabled = confirmEnabled,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    HabitatButton(
                        text = stringResource(R.string.dialog_cancel_cta),
                        onClick = onDismiss,
                        modifier = Modifier.fillMaxWidth(),
                        tone = ButtonTone.Secondary,
                    )
    }
}

/**
 * Carcasa única de todos los diálogos de la app: superficie, forma y sombra de la paleta Habitat (nunca los colores
 * por defecto de Material). El contenido ya viene con el padding interno.
 */
@Composable
fun HabitatDialogShell(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 384.dp),
                shape = MaterialTheme.shapes.extraLarge,
                color = HabitatTheme.colors.surface,
                shadowElevation = 12.dp,
            ) {
                Column(
                    modifier = Modifier
                        .verticalScroll(rememberScrollState())
                        .padding(24.dp),
                    content = content,
                )
            }
        }
    }
}

/** Diálogo simple de confirmación: acción principal con el pill relleno (roja si es destructiva) y «cancelar» outlined. */
@Composable
fun HabitatAlertDialog(
    title: String,
    text: String,
    confirmText: String,
    onConfirm: () -> Unit,
    dismissText: String,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
    confirmEnabled: Boolean = true,
) {
    HabitatDialogShell(onDismiss = onDismiss) {
        Text(text = title, style = MaterialTheme.typography.headlineSmall, color = HabitatTheme.colors.onSurface)
        Spacer(modifier = Modifier.height(12.dp))
        Text(text = text, style = MaterialTheme.typography.bodyLarge, color = HabitatTheme.colors.textSubtle)
        Spacer(modifier = Modifier.height(20.dp))
        HabitatButton(
            text = confirmText,
            onClick = onConfirm,
            enabled = confirmEnabled,
            tone = if (destructive) ButtonTone.Danger else ButtonTone.Primary,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(8.dp))
        HabitatButton(text = dismissText, onClick = onDismiss, tone = ButtonTone.Secondary, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = HabitatTheme.colors.textMuted,
            softWrap = false,
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
            color = HabitatTheme.colors.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Preview(name = "Confirmar C01", showBackground = true)
@Composable
private fun ConfirmC01Preview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        ConfirmationDialog(
            command = Command.C01,
            description = MockData.dialogText[Command.C01].orEmpty(),
            property = demo.properties.first(),
            scenario = Scenario.Normal,
            battery = 92,
            freshness = TelemetryFreshness.Recent,
            presenceChecked = false,
            confirmEnabled = true,
            onPresenceChange = {},
            onDismiss = {},
            onConfirm = {},
        )
    }
}

@Preview(name = "Confirmar C07 Crítica", showBackground = true)
@Composable
private fun ConfirmC07Preview() {
    HabitatTheme {
        ConfirmationDialog(
            command = Command.C07,
            description = MockData.dialogText[Command.C07].orEmpty(),
            property = null,
            scenario = Scenario.Normal,
            battery = 92,
            freshness = TelemetryFreshness.Recent,
            presenceChecked = false,
            confirmEnabled = false,
            onPresenceChange = {},
            onDismiss = {},
            onConfirm = {},
        )
    }
}
