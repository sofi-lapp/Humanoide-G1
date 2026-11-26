package ar.habitat.ui.screens

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.model.AlertItem
import ar.habitat.model.AlertSeverity
import ar.habitat.model.PillTone
import ar.habitat.ui.components.ButtonTone
import ar.habitat.ui.components.HabitatButton
import ar.habitat.ui.components.StatusPill
import ar.habitat.ui.components.TopBar
import ar.habitat.ui.state.HabitatFormatters
import ar.habitat.ui.state.orderAlertsForDisplay
import ar.habitat.ui.theme.*

@Composable
fun AlertsScreen(
    alerts: List<AlertItem>,
    activeCausesCount: Int,
    onSelectAlert: (AlertItem) -> Unit,
    modifier: Modifier = Modifier,
    notificationsBlocked: Boolean = false,
    onOpenNotificationSettings: () -> Unit = {},
) {
    // Críticas activas primero (material HMI: alarmas por prioridad)
    val ordered = orderAlertsForDisplay(alerts)

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.surface),
    ) {
        TopBar(
            title = stringResource(R.string.alerts_title),
            eyebrow = stringResource(R.string.alerts_eyebrow),
            action = {
                StatusPill(
                    text = if (activeCausesCount > 0) {
                        stringResource(R.string.alerts_active_count, activeCausesCount)
                    } else {
                        stringResource(R.string.alerts_no_causes)
                    },
                    tone = if (activeCausesCount > 0) PillTone.Error else PillTone.Success,
                )
            },
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (activeCausesCount > 0) {
                item(key = "attention_banner") {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = HabitatTheme.colors.errorSoft,
                        border = BorderStroke(1.dp, HabitatTheme.colors.errorSoftBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(HabitatTheme.colors.errorBadge),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.GppMaybe,
                                    contentDescription = stringResource(R.string.alerts_attention_title),
                                    tint = HabitatTheme.colors.onErrorBadge,
                                    modifier = Modifier.size(21.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.alerts_attention_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HabitatTheme.colors.onErrorSoft,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.alerts_attention_body),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HabitatTheme.colors.onErrorSoftVariant,
                                )
                            }
                        }
                    }
                }
            }

            if (notificationsBlocked) {
                item(key = "notifications_hint") { NotificationsBlockedCard(onOpenSettings = onOpenNotificationSettings) }
            }

            item(key = "alerts_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (activeCausesCount > 0) 12.dp else 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column {
                        Text(
                            text = stringResource(R.string.alerts_history_title),
                            style = MaterialTheme.typography.titleSmall,
                            color = HabitatTheme.colors.onSurface,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = stringResource(R.string.alerts_history_sub),
                            style = MaterialTheme.typography.bodySmall,
                            color = HabitatTheme.colors.textMuted,
                        )
                    }
                    Text(
                        text = stringResource(R.string.alerts_events_count, alerts.size),
                        style = MaterialTheme.typography.labelSmall,
                        color = HabitatTheme.colors.iconMuted,
                    )
                }
            }

            if (ordered.isEmpty()) {
                item(key = "alerts_empty") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 56.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = HabitatTheme.colors.accent,
                            modifier = Modifier.size(34.dp),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.alerts_empty),
                            style = MaterialTheme.typography.titleSmall,
                            color = HabitatTheme.colors.onSurface,
                        )
                    }
                }
            } else {
                items(items = ordered, key = { it.id }) { alert ->
                    AlertCard(alert = alert, onClick = { onSelectAlert(alert) })
                }
            }
        }
    }
}

/** Sin permiso de notificaciones, una crítica con la app en segundo plano pasa desapercibida: se avisa y se ofrece el ajuste. */
@Composable
private fun NotificationsBlockedCard(onOpenSettings: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsOff,
                contentDescription = null,
                tint = HabitatTheme.colors.iconMuted,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.notif_denied_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = HabitatTheme.colors.onSurface,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.notif_denied_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textMuted,
                )
            }
            HabitatButton(
                text = stringResource(R.string.notif_denied_action),
                onClick = onOpenSettings,
                tone = ButtonTone.Secondary,
            )
        }
    }
}

@Composable
private fun AlertCard(alert: AlertItem, onClick: () -> Unit) {
    val isCritical = alert.severity == AlertSeverity.Critical
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = HabitatTheme.colors.surfaceContainerLowest,
        border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
        shadowElevation = 1.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (isCritical) HabitatTheme.colors.errorIconContainer else HabitatTheme.colors.warningCard),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isCritical) Icons.Outlined.GppMaybe else Icons.Outlined.WarningAmber,
                    contentDescription = alert.severity.label,
                    tint = if (isCritical) HabitatTheme.colors.errorIcon else HabitatTheme.colors.warningAccent,
                    modifier = Modifier.size(19.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Top,
                ) {
                    Text(
                        text = alert.text,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = HabitatTheme.colors.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Outlined.ChevronRight,
                        contentDescription = stringResource(R.string.cd_alert_detail),
                        tint = HabitatTheme.colors.outline,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = HabitatFormatters.formatDateTime(alert.occurredAtMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textMuted,
                )
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = HabitatTheme.colors.divider)
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(if (alert.active) R.string.alerts_cause_active else R.string.alerts_resolved).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        letterSpacing = 0.88.sp,
                        color = HabitatTheme.colors.textMuted,
                    )
                    Text(
                        text = stringResource(if (alert.acknowledged) R.string.alerts_acknowledged else R.string.alerts_pending),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                        color = HabitatTheme.colors.primary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlertDetailSheet(
    alert: AlertItem,
    disabledReason: String,
    onClose: () -> Unit,
    onAcknowledge: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = HabitatTheme.colors.surface,
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 14.dp, bottom = 10.dp)
                    .size(width = 44.dp, height = 6.dp)
                    .clip(CircleShape)
                    .background(HabitatTheme.colors.dragHandle),
            )
        },
    ) {
        AlertDetailBody(
            alert = alert,
            disabledReason = disabledReason,
            onClose = onClose,
            onAcknowledge = onAcknowledge,
        )
    }
}

@Composable
private fun AlertDetailBody(
    alert: AlertItem,
    disabledReason: String,
    onClose: () -> Unit,
    onAcknowledge: () -> Unit,
) {
    val isCritical = alert.severity == AlertSeverity.Critical
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.alerts_detail_eyebrow).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = HabitatTheme.colors.textSubtle,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = alert.text,
                    style = MaterialTheme.typography.headlineMedium,
                    color = HabitatTheme.colors.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = HabitatFormatters.formatDateTime(alert.occurredAtMs),
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textHelp,
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            // Área táctil de 48dp con el círculo visible de 36dp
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
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (isCritical) HabitatTheme.colors.errorIconContainer else HabitatTheme.colors.warningCard,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusPill(
                    text = alert.severity.label,
                    tone = if (isCritical) PillTone.Error else PillTone.Warning,
                )
                Text(
                    text = stringResource(if (alert.active) R.string.alerts_cause_active else R.string.alerts_cause_resolved),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.ExtraBold),
                    color = if (isCritical) HabitatTheme.colors.onErrorContainer else HabitatTheme.colors.onWarningContainer,
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = HabitatTheme.colors.surfaceContainerLowest,
            border = BorderStroke(1.dp, HabitatTheme.colors.outlineVariant),
            shadowElevation = 1.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = stringResource(R.string.alerts_event_status),
                    style = MaterialTheme.typography.titleSmall,
                    color = HabitatTheme.colors.onSurface,
                )
                Spacer(modifier = Modifier.height(8.dp))
                val ackText = if (alert.acknowledged) {
                    val whenStr = alert.acknowledgedAtMs?.let { HabitatFormatters.formatDateTime(it) }.orEmpty()
                    stringResource(R.string.alerts_ack_done, whenStr)
                } else {
                    stringResource(R.string.alerts_ack_pending)
                }
                Text(
                    text = ackText,
                    style = MaterialTheme.typography.bodySmall,
                    color = HabitatTheme.colors.textSubtle,
                )
            }
        }

        Spacer(modifier = Modifier.height(20.dp))
        HabitatButton(
            text = stringResource(R.string.alerts_ack_cta),
            onClick = onAcknowledge,
            enabled = disabledReason.isBlank(),
            icon = Icons.Outlined.Check,
            modifier = Modifier.fillMaxWidth(),
        )
        if (disabledReason.isNotBlank()) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = disabledReason,
                style = MaterialTheme.typography.bodySmall,
                color = HabitatTheme.colors.textMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Preview(name = "Alertas", showBackground = true)
@Composable
private fun AlertsPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        AlertsScreen(
            alerts = demo.alerts,
            activeCausesCount = demo.alerts.count { it.active },
            onSelectAlert = {},
        )
    }
}

@Preview(name = "Detalle alerta", showBackground = true)
@Composable
private fun AlertDetailPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            AlertDetailBody(
                alert = demo.alerts.first(),
                disabledReason = "",
                onClose = {},
                onAcknowledge = {},
            )
        }
    }
}

@Preview(name = "Alertas · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AlertsDarkPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            AlertsScreen(
                alerts = demo.alerts,
                activeCausesCount = demo.alerts.count { it.active },
                onSelectAlert = {},
            )
        }
    }
}

@Preview(name = "Detalle alerta · oscuro", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun AlertDetailDarkPreview() {
    val demo = MockData.createDemoState()
    HabitatTheme {
        Surface(color = HabitatTheme.colors.surface) {
            AlertDetailBody(
                alert = demo.alerts.first(),
                disabledReason = "",
                onClose = {},
                onAcknowledge = {},
            )
        }
    }
}
