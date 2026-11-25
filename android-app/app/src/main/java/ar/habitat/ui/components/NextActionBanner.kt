package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.model.NextAction
import ar.habitat.model.NextActionTone
import ar.habitat.ui.theme.*

@Composable
fun NextActionBanner(
    action: NextAction,
    modifier: Modifier = Modifier,
) {
    val (bg, border, textColor, icon) = when (action.tone) {
        NextActionTone.Ok -> Quad(OkBannerBg, OkBannerBorder, OkBannerText, Icons.Outlined.CheckCircle)
        NextActionTone.Info -> Quad(Color.White, Color(0xFFC9D3D9), Color(0xFF24323A), Icons.Outlined.Schedule)
        NextActionTone.Warning -> Quad(WarningBannerBg, WarningBannerBorder, WarningTextDark, Icons.Outlined.WarningAmber)
        NextActionTone.Error -> Quad(ErrorPillBg, ErrorBannerBorder, ErrorBannerText, Icons.Outlined.GppMaybe)
    }

    // TalkBack anuncia los cambios: advertencias y errores interrumpen, el resto espera turno
    val liveMode = when (action.tone) {
        NextActionTone.Warning, NextActionTone.Error -> LiveRegionMode.Assertive
        NextActionTone.Ok, NextActionTone.Info -> LiveRegionMode.Polite
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = liveMode },
        shape = RoundedCornerShape(16.dp),
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                // Decorativo: el título ya se lee como texto
                contentDescription = null,
                tint = textColor,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.mission_next_action).uppercase(),
                    fontSize = 11.sp,
                    lineHeight = 14.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.1.sp,
                    color = textColor.copy(alpha = 0.8f),
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = action.title,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = textColor,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = action.body,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = textColor,
                )
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
