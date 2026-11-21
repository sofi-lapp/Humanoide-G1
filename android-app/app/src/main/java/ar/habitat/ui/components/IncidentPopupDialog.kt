package ar.habitat.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GppMaybe
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ar.habitat.R
import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import ar.habitat.ui.theme.*

@Composable
fun IncidentPopupDialog(
    alert: AlertItem,
    onClose: () -> Unit,
    onViewAlert: () -> Unit,
) {
    val isCritical = alert.severity == AlertSeverity.Critical
    val stripeColor = if (isCritical) ErrorStripe else WarningBannerBorder
    val iconBoxBg = if (isCritical) ErrorIncident else WarningBannerBorder
    val iconTint = if (isCritical) Color.White else Color(0xFF3A2800)
    val labelColor = if (isCritical) ErrorPopupLabel else WarningBannerBorder

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 20.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
                shape = RoundedCornerShape(26.dp),
                color = PopupBg,
                border = BorderStroke(1.dp, Color(0xFF5E676C)),
                shadowElevation = 14.dp,
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // 4dp colored top bar matching App.tsx:1678
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .background(stripeColor),
                    )
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(iconBoxBg),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = if (isCritical) Icons.Outlined.GppMaybe else Icons.Outlined.WarningAmber,
                                    contentDescription = alert.severity.label,
                                    tint = iconTint,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.alerts_popup_eyebrow).uppercase(),
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        letterSpacing = 1.76.sp,
                                        color = labelColor,
                                    )
                                    Surface(
                                        onClick = onClose,
                                        shape = CircleShape,
                                        color = Color.White.copy(alpha = 0.10f),
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = stringResource(R.string.cd_close),
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = alert.text,
                                    fontSize = 20.sp,
                                    lineHeight = 25.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color.White,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = alert.severity.label,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.55f),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = stringResource(R.string.alerts_popup_body),
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = Color.White.copy(alpha = 0.75f),
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedButton(
                                onClick = onClose,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 44.dp),
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = Color.White.copy(alpha = 0.75f),
                                ),
                            ) {
                                Text(
                                    text = stringResource(R.string.alerts_popup_close),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                            Button(
                                onClick = onViewAlert,
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = 44.dp),
                                shape = RoundedCornerShape(16.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = iconBoxBg,
                                    contentColor = iconTint,
                                ),
                            ) {
                                Text(
                                    text = stringResource(R.string.alerts_popup_view),
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(name = "Alerta advertencia", showBackground = true)
@Composable
private fun IncidentWarningPreview() {
    HabitatTheme {
        IncidentPopupDialog(
            alert = AlertItem(
                id = "a-9",
                text = "Paso bloqueado: requiere intervención independiente del conteo",
                severity = AlertSeverity.Warning,
                acknowledged = false,
                active = true,
                occurredAtMs = System.currentTimeMillis(),
            ),
            onClose = {},
            onViewAlert = {},
        )
    }
}
