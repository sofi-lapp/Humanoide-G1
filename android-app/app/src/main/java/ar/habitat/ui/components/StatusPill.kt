package ar.habitat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ar.habitat.model.PillTone
import ar.habitat.ui.state.ui
import ar.habitat.ui.theme.*

@Composable
fun StatusPill(
    text: String,
    tone: PillTone,
    modifier: Modifier = Modifier,
    showDot: Boolean = true,
) {
    val (bg, fg) = when (tone) {
        PillTone.Success -> HabitatTheme.colors.successContainer to HabitatTheme.colors.onSuccessContainer
        PillTone.Warning -> HabitatTheme.colors.warningContainer to HabitatTheme.colors.onWarningContainer
        PillTone.Error -> HabitatTheme.colors.errorContainer to HabitatTheme.colors.onErrorContainer
        PillTone.Neutral -> HabitatTheme.colors.disabledContainer to HabitatTheme.colors.onSurfaceVariant
    }
    Surface(
        modifier = modifier.defaultMinSize(minHeight = 32.dp),
        shape = CircleShape,
        color = bg,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            if (showDot) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(fg),
                )
            }
            Text(
                text = text.ui(),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = fg,
            )
        }
    }
}
