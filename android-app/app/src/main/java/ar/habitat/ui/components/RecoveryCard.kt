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
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.ui.theme.*

// Tarjeta de recuperación cuando el robot está caído o detenido
@Composable
fun RecoveryCard(
    presenceChecked: Boolean,
    recoverEnabled: Boolean,
    onPresenceChange: (Boolean) -> Unit,
    onRecover: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.errorSoft,
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onPresenceChange(!presenceChecked) },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = presenceChecked,
                    onCheckedChange = onPresenceChange,
                    colors = CheckboxDefaults.colors(checkedColor = HabitatTheme.colors.primary),
                )
                Text(
                    text = stringResource(R.string.mission_presence_check),
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.onSurface,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            HabitatButton(
                text = stringResource(R.string.mission_recover_cta),
                onClick = onRecover,
                enabled = recoverEnabled,
                icon = Icons.Outlined.Refresh,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
