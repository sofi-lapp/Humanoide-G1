package ar.habitat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.habitat.R
import ar.habitat.data.MockData
import ar.habitat.data.repository.DataSource
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.Screen
import ar.habitat.ui.components.ActionErrorBanner
import ar.habitat.ui.components.ConfirmationDialog
import ar.habitat.ui.components.IncidentPopupDialog
import ar.habitat.ui.components.OfflineCacheBanner
import ar.habitat.ui.notifications.NotificationPermissionPrompt
import ar.habitat.ui.notifications.openNotificationSettings
import ar.habitat.ui.notifications.rememberNotificationsEnabled
import ar.habitat.ui.screens.*
import ar.habitat.ui.state.HabitatViewModel
import ar.habitat.ui.state.PropertySheetMode
import ar.habitat.ui.theme.HabitatTheme

@Composable
fun HabitatApp(viewModel: HabitatViewModel) {
    // Con lifecycle: la pantalla deja de colectar estados cuando la app no está visible.
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    if (!state.connected) {
        ConnectScreen(
            onConnect = viewModel::connect,
            connecting = state.connecting,
            error = state.connectError,
            initialServerUrl = state.savedServerUrl,
            initialOperatorName = state.operatorName,
            initialPairingCode = state.pairingCode,
            discoveredRobots = state.discoveredRobots,
            discovering = state.discovering,
        )
        return
    }

    val context = LocalContext.current
    val notificationsEnabled = rememberNotificationsEnabled()
    // Se pide después de la primera conexión, no al abrir la app: recién ahí se entiende para qué sirve.
    NotificationPermissionPrompt(promptDone = state.notificationsPromptDone, onDone = viewModel::markNotificationsPromptDone)

    BackHandler(enabled = state.screen != Screen.Properties) {
        viewModel.navigate(Screen.Properties)
    }

    val blurActive = state.propertySheetMode != PropertySheetMode.Closed ||
        state.selectedAlert != null ||
        state.reportMission != null

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HabitatTheme.colors.surface),
    ) {
        // Scaffold reserva el espacio de la barra inferior: las pantallas reciben innerPadding.
        // Sin topBar, cada pantalla sigue manejando la barra de estado (TopBar); por eso no se
        // pasan insets al contenido y la NavigationBar consume el inset de navegación.
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurActive) Modifier.blur(2.dp) else Modifier),
            containerColor = HabitatTheme.colors.surface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                HabitatNavigationBar(
                    currentScreen = state.screen,
                    alertCount = state.unacknowledgedCount,
                    onNavigate = viewModel::navigate,
                )
            },
        ) { innerPadding ->
            val screenModifier = Modifier.padding(innerPadding)
            when (state.screen) {
                Screen.Properties -> PropertiesScreen(
                    properties = state.domain.properties,
                    operatorName = state.operatorName,
                    battery = state.domain.battery,
                    linkOnline = state.domain.link,
                    freshness = state.freshness,
                    latencyLabel = state.latencyLabel,
                    robotState = state.domain.robot,
                    warning = state.domain.warning,
                    locked = state.locked,
                    onSelectProperty = { viewModel.selectPropertyForPlan(it.id) },
                    onCreateProperty = viewModel::openCreatePropertySheet,
                    onEditProperty = viewModel::openEditPropertySheet,
                    onRepeatRobotScan = viewModel::onDisconnectToScan,
                    modifier = screenModifier,
                )

                Screen.Plan -> {
                    val selected = state.selectedProperty
                    val startReason = HabitatDomain.disabledReason(
                        state = state.domain,
                        command = Command.C01,
                        nowMs = state.nowMs,
                        args = CommandArgs(property = selected),
                    )
                    PlanningScreen(
                        property = selected,
                        scenario = state.domain.scenario,
                        prechecks = MockData.prechecks,
                        checkItems = state.checkItems,
                        locked = state.locked,
                        startDisabledReason = startReason,
                        onBack = { viewModel.navigate(Screen.Properties) },
                        onSelectScenario = viewModel::selectScenario,
                        onSwapRoutePoint = viewModel::swapRoutePoint,
                        onToggleCheck = viewModel::togglePrecheck,
                        onStartInspection = {
                            if (selected != null) {
                                viewModel.requestCommand(Command.C01, CommandArgs(property = selected))
                            }
                        },
                        modifier = screenModifier,
                    )
                }

                Screen.Mission -> InspectionScreen(
                    uiState = state,
                    onGoToProperties = { viewModel.navigate(Screen.Properties) },
                    onSelectViewedMission = viewModel::selectViewedMission,
                    onRequestCommand = { cmd -> viewModel.requestCommand(cmd) },
                    onToggleSimulator = viewModel::toggleSimulator,
                    onDispatchSimulator = viewModel::dispatchDomain,
                    onRecoveryPresenceChange = viewModel::setRecoveryPresence,
                    onRecoverRobot = viewModel::recoverRobot,
                    onOpenReport = viewModel::openMissionReport,
                    modifier = screenModifier,
                )

                Screen.Alerts -> AlertsScreen(
                    alerts = state.domain.alerts,
                    activeCausesCount = state.activeCausesCount,
                    onSelectAlert = { viewModel.openAlertDetail(it.id) },
                    // Solo después de haber preguntado: antes, la explicación del permiso ya cubre el caso.
                    notificationsBlocked = !notificationsEnabled && state.notificationsPromptDone == true,
                    onOpenNotificationSettings = { openNotificationSettings(context) },
                    modifier = screenModifier,
                )

                Screen.History -> HistoryScreen(
                    missions = state.domain.missions,
                    completionRate = state.completionRate,
                    onOpenMission = { viewModel.openMissionReport(it.id) },
                    modifier = screenModifier,
                )
            }
        }

        if (state.propertySheetMode != PropertySheetMode.Closed) {
            PropertySheet(
                property = state.editingProperty,
                locked = state.locked,
                roomOptions = state.roomOptions,
                onClose = viewModel::closePropertySheet,
                onSubmit = { name, address, roomsText, roomCount ->
                    viewModel.savePropertyFromSheet(
                        existing = state.editingProperty,
                        name = name,
                        address = address,
                        roomsText = roomsText,
                        roomCount = roomCount,
                    )
                },
            )
        }

        state.selectedAlert?.let { alert ->
            val reason = HabitatDomain.disabledReason(
                state = state.domain,
                command = Command.C07,
                nowMs = state.nowMs,
                args = CommandArgs(alertId = alert.id, presence = true),
            )
            AlertDetailSheet(
                alert = alert,
                disabledReason = reason,
                onClose = viewModel::closeAlertDetail,
                onAcknowledge = {
                    viewModel.requestCommand(Command.C07, CommandArgs(alertId = alert.id))
                },
            )
        }

        state.reportMission?.let { mission ->
            ReportSheet(
                mission = mission,
                report = HabitatDomain.computeReport(mission),
                log = HabitatDomain.missionLog(state.domain, mission),
                onClose = viewModel::closeMissionReport,
            )
        }

        state.popupAlert?.let { alert ->
            IncidentPopupDialog(
                alert = alert,
                onClose = viewModel::dismissPopupAlert,
                onViewAlert = viewModel::viewPopupAlert,
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            if (state.dataSource == DataSource.Cache) OfflineCacheBanner()
            state.actionError?.let { ActionErrorBanner(message = it, onDismiss = viewModel::dismissActionError) }
        }

        state.pendingDialog?.let { dialog ->
            val confirmDisabled = (dialog.command == Command.C07 && !state.dialogPresenceChecked) ||
                HabitatDomain.disabledReason(
                    state = state.domain,
                    command = dialog.command,
                    nowMs = state.nowMs,
                    args = dialog.args.copy(confirmed = true, presence = state.dialogPresenceChecked),
                ).isNotBlank()

            ConfirmationDialog(
                command = dialog.command,
                description = MockData.dialogText[dialog.command].orEmpty(),
                property = dialog.args.property ?: state.selectedProperty,
                scenario = state.domain.scenario,
                battery = state.domain.battery,
                freshness = state.freshness,
                presenceChecked = state.dialogPresenceChecked,
                confirmEnabled = !confirmDisabled,
                onPresenceChange = viewModel::setDialogPresence,
                onDismiss = viewModel::dismissDialog,
                onConfirm = viewModel::confirmDialog,
            )
        }
    }
}

private data class NavDestination(
    val screen: Screen,
    val labelRes: Int,
    val icon: ImageVector,
)

private val navDestinations = listOf(
    NavDestination(Screen.Properties, R.string.nav_properties, Icons.Outlined.Home),
    NavDestination(Screen.Mission, R.string.nav_inspection, Icons.Outlined.Map),
    NavDestination(Screen.Alerts, R.string.nav_alerts, Icons.Outlined.Notifications),
    NavDestination(Screen.History, R.string.nav_history, Icons.Outlined.History),
)

// NavigationBar de M3: aporta semántica de pestaña, estado seleccionado, áreas táctiles de 48dp
// y el inset de la barra de navegación del sistema.
@Composable
private fun HabitatNavigationBar(
    currentScreen: Screen,
    alertCount: Int,
    onNavigate: (Screen) -> Unit,
) {
    val itemColors = NavigationBarItemDefaults.colors(
        selectedIconColor = HabitatTheme.colors.onSuccessContainer,
        selectedTextColor = HabitatTheme.colors.onSuccessContainer,
        indicatorColor = HabitatTheme.colors.primaryContainer,
        unselectedIconColor = HabitatTheme.colors.onSurfaceVariant,
        unselectedTextColor = HabitatTheme.colors.onSurfaceVariant,
    )
    NavigationBar(containerColor = HabitatTheme.colors.navigationBar) {
        navDestinations.forEach { dest ->
            // Planificación pertenece al flujo de Inspección
            val selected = dest.screen == currentScreen ||
                (dest.screen == Screen.Mission && currentScreen == Screen.Plan)
            NavigationBarItem(
                selected = selected,
                onClick = { onNavigate(dest.screen) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (dest.screen == Screen.Alerts && alertCount > 0) {
                                Badge(containerColor = HabitatTheme.colors.errorBadge, contentColor = HabitatTheme.colors.onErrorBadge) {
                                    Text(alertCount.toString())
                                }
                            }
                        },
                    ) {
                        // Decorativo: la etiqueta visible ya nombra el destino
                        Icon(imageVector = dest.icon, contentDescription = null)
                    }
                },
                label = {
                    Text(
                        text = stringResource(dest.labelRes),
                        // 11sp y sin tracking (como antes) para que "Propiedades" entre en 4 pestañas
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        letterSpacing = 0.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = itemColors,
            )
        }
    }
}
