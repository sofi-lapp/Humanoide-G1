package ar.habitat.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.ui.theme.*

// Encabezado de avance: punto actual del recorrido, porcentaje evaluado y barra de progreso
@Composable
fun InspectionProgressHeader(
    currentPointLabel: String,
    progress: Int,
    modifier: Modifier = Modifier,
) {
    val fraction = (progress / 100f).coerceIn(0f, 1f)
    val progressDescription = stringResource(R.string.cd_progress, progress)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.mission_current_point).uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.32.sp,
                    color = HabitatTheme.colors.textMuted,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = currentPointLabel,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HabitatTheme.colors.onSurface,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$progress%",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HabitatTheme.colors.onSurface,
                )
                Text(
                    text = stringResource(R.string.mission_evaluated),
                    fontSize = 11.sp,
                    color = HabitatTheme.colors.textMuted,
                )
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        // Relleno HabitatTheme.colors.accentStrong sobre HabitatTheme.colors.progressTrack: ≥3:1 (WCAG 1.4.11); TalkBack lo lee como barra de progreso
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(CircleShape)
                .background(HabitatTheme.colors.progressTrack)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                    contentDescription = progressDescription
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.accentStrong),
            )
        }
    }
}
