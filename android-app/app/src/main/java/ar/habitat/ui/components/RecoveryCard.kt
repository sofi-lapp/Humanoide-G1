package ar.habitat.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.ui.theme.*

@Composable
fun RecoveryCard(
    presenceChecked: Boolean,
    recoverEnabled: Boolean,
    onPresenceChange: (Boolean) -> Unit,
    onRecover: () -> Unit,
    modifier: Modifier = Modifier,
) = PresenceActionCard(
    title = stringResource(R.string.mission_recovery_title),
    guidance = stringResource(R.string.mission_recovery_guidance),
    presenceLabel = stringResource(R.string.mission_presence_check),
    actionLabel = stringResource(R.string.mission_recover_cta),
    presenceChecked = presenceChecked,
    actionEnabled = recoverEnabled,
    onPresenceChange = onPresenceChange,
    onAction = onRecover,
    modifier = modifier,
)

@Composable
fun ClearPathCard(
    presenceChecked: Boolean,
    actionEnabled: Boolean,
    onPresenceChange: (Boolean) -> Unit,
    onClearPath: () -> Unit,
    modifier: Modifier = Modifier,
) = PresenceActionCard(
    title = stringResource(R.string.mission_clear_path_title),
    guidance = stringResource(R.string.mission_clear_path_guidance),
    presenceLabel = stringResource(R.string.mission_clear_path_presence),
    actionLabel = stringResource(R.string.mission_clear_path_cta),
    presenceChecked = presenceChecked,
    actionEnabled = actionEnabled,
    onPresenceChange = onPresenceChange,
    onAction = onClearPath,
    modifier = modifier,
)

@Composable
private fun PresenceActionCard(
    title: String,
    guidance: String,
    presenceLabel: String,
    actionLabel: String,
    presenceChecked: Boolean,
    actionEnabled: Boolean,
    onPresenceChange: (Boolean) -> Unit,
    onAction: () -> Unit,
    modifier: Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.errorSoft,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = HabitatTheme.colors.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(text = guidance, style = MaterialTheme.typography.bodyMedium, color = HabitatTheme.colors.onSurface)
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onPresenceChange(!presenceChecked) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = presenceChecked,
                    onCheckedChange = onPresenceChange,
                    colors = CheckboxDefaults.colors(checkedColor = HabitatTheme.colors.primary),
                )
                Text(text = presenceLabel, style = MaterialTheme.typography.bodySmall, color = HabitatTheme.colors.onSurface, modifier = Modifier.weight(1f))
            }
            Spacer(modifier = Modifier.height(Spacing.md))
            HabitatButton(
                text = actionLabel,
                onClick = onAction,
                enabled = actionEnabled,
                icon = Icons.Outlined.Refresh,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
