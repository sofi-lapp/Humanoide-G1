package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ar.habitat.ui.theme.*

enum class MetricTone {
    Normal,
    Warning,
    Error,
}

@Composable
fun MetricCard(
    icon: ImageVector,
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    tone: MetricTone = MetricTone.Normal,
) {
    val borderColor = when (tone) {
        MetricTone.Warning -> HabitatTheme.colors.warningBorderSoft
        MetricTone.Error -> HabitatTheme.colors.errorBorderSoft
        MetricTone.Normal -> HabitatTheme.colors.cardBorder
    }
    val valueColor = when (tone) {
        MetricTone.Warning -> HabitatTheme.colors.warningAccent
        MetricTone.Error -> HabitatTheme.colors.errorIcon
        MetricTone.Normal -> HabitatTheme.colors.ink
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 1.dp,
    ) {
        // El rótulo puede ocupar varias líneas («Objetos en el ambiente»): el valor queda abajo, alineado entre tarjetas.
        Column(modifier = Modifier.fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = HabitatTheme.colors.textMuted,
                    modifier = Modifier.padding(top = 1.dp).size(13.dp),
                )
                Text(
                    text = label.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = HabitatTheme.colors.textMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
