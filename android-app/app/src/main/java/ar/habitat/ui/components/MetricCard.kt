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
    // En una sola fila (ícono + rótulo a la izquierda, valor a la derecha): para fuentes grandes, donde apilada no entra.
    inline: Boolean = false,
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
        shape = MaterialTheme.shapes.medium,
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, borderColor),
        shadowElevation = 1.dp,
    ) {
        // Ícono y rótulo en una fila (el ícono alineado a la primera línea); el rótulo ocupa hasta 2 líneas y parte por
        // palabras. El alto mínimo de la fila reserva siempre 2 líneas: todas las tarjetas miden lo mismo y los valores
        // quedan alineados entre sí.
        if (inline) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(imageVector = icon, contentDescription = null, tint = HabitatTheme.colors.textMuted, modifier = Modifier.size(IconSize.action))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = HabitatTheme.colors.textMuted,
                    modifier = Modifier.weight(1f),
                )
                Text(text = value, style = MaterialTheme.typography.headlineSmall, color = valueColor, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            return@Surface
        }
        val labelStyle = MaterialTheme.typography.labelSmall
        val twoLines = with(androidx.compose.ui.platform.LocalDensity.current) { (labelStyle.lineHeight.toDp()) * 2 }
        Column(modifier = Modifier.fillMaxHeight().padding(horizontal = Spacing.md, vertical = Spacing.md)) {
            Row(
                modifier = Modifier.heightIn(min = twoLines),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = HabitatTheme.colors.textMuted,
                    modifier = Modifier.size(IconSize.inline),
                )
                Text(
                    text = label,
                    style = labelStyle,
                    color = HabitatTheme.colors.textMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(modifier = Modifier.height(Spacing.xs))
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = valueColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
