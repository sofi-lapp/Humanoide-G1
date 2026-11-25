package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.ui.theme.*

enum class ButtonTone {
    Primary,
    Danger,
    Secondary,
}

@Composable
fun HabitatButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: ButtonTone = ButtonTone.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    val baseModifier = modifier.defaultMinSize(minHeight = 48.dp)

    if (tone == ButtonTone.Secondary) {
        OutlinedButton(
            onClick = onClick,
            modifier = baseModifier,
            enabled = enabled,
            shape = CircleShape,
            border = BorderStroke(1.dp, if (enabled) HabitatTheme.colors.outline else HabitatTheme.colors.disabledContainer),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = if (enabled) Color.Transparent else HabitatTheme.colors.disabledContainer,
                contentColor = HabitatTheme.colors.primary,
                disabledContainerColor = HabitatTheme.colors.disabledContainer,
                disabledContentColor = HabitatTheme.colors.onDisabled,
            ),
            contentPadding = contentPadding,
        ) {
            ButtonLabel(text = text, icon = icon)
        }
    } else {
        val container = if (tone == ButtonTone.Danger) HabitatTheme.colors.error else HabitatTheme.colors.primary
        val content = if (tone == ButtonTone.Danger) HabitatTheme.colors.onError else HabitatTheme.colors.onPrimary
        Button(
            onClick = onClick,
            modifier = baseModifier,
            enabled = enabled,
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = container,
                contentColor = content,
                disabledContainerColor = HabitatTheme.colors.disabledContainer,
                disabledContentColor = HabitatTheme.colors.onDisabled,
            ),
            elevation = ButtonDefaults.buttonElevation(
                defaultElevation = if (enabled) 1.dp else 0.dp,
                pressedElevation = 0.dp,
                disabledElevation = 0.dp,
            ),
            contentPadding = contentPadding,
        ) {
            ButtonLabel(text = text, icon = icon)
        }
    }
}

@Composable
private fun RowScope.ButtonLabel(text: String, icon: ImageVector?) {
    if (icon != null) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(17.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
    }
    Text(
        text = text,
        fontSize = 13.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.1.sp,
        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
}
