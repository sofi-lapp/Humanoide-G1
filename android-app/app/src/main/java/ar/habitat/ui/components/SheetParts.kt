package ar.habitat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ar.habitat.R
import ar.habitat.ui.theme.*

/** Agarrador de las hojas inferiores: igual en todas. */
@Composable
fun SheetDragHandle() {
    Box(
        modifier = Modifier
            .padding(vertical = Spacing.md)
            .size(width = 44.dp, height = 6.dp)
            .clip(CircleShape)
            .background(HabitatTheme.colors.dragHandle),
    )
}

/**
 * Cabecera común de las hojas: eyebrow (solo si informa) > título > caption, con el botón de cerrar a la derecha.
 * El círculo visible mide 36 dp pero la zona tocable es de 48 dp.
 */
@Composable
fun SheetHeader(
    title: String,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    caption: String? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.Top,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow,
                    style = MaterialTheme.typography.labelMedium,
                    color = HabitatTheme.colors.textSubtle,
                )
                Spacer(Modifier.height(Spacing.xs))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = HabitatTheme.colors.onSurface,
            )
            if (!caption.isNullOrBlank()) {
                Spacer(Modifier.height(Spacing.xs))
                Text(
                    text = caption,
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textMuted,
                )
            }
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClose),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.iconContainerMuted),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = stringResource(R.string.cd_close),
                    tint = HabitatTheme.colors.iconSecondary,
                    modifier = Modifier.size(IconSize.action),
                )
            }
        }
    }
}
