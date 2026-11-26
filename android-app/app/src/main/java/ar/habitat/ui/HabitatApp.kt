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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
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
import androidx.compose.runtime.CompositionLocalProvider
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
import ar.habitat.ui.components.HabitatAlertDialog
import ar.habitat.ui.components.IncidentPopupDialog
import ar.habitat.ui.components.AutoFitText
import ar.habitat.ui.components.rememberAutoFitGroup
import androidx.compose.ui.platform.LocalConfiguration
import ar.habitat.ui.components.OfflineCacheBanner
import ar.habitat.ui.components.GlobalStopBar
import ar.habitat.ui.components.LocalTopBarNotices
import ar.habitat.ui.notifications.NotificationPermissionPrompt
import ar.habitat.ui.notifications.openNotificationSettings
import ar.habitat.ui.notifications.rememberNotificationsEnabled
import ar.habitat.ui.screens.*
import ar.habitat.ui.state.ConnectStep
import ar.habitat.ui.state.HabitatViewModel
import ar.habitat.ui.state.PropertySheetMode
import ar.habitat.ui.theme.*

@Composable
fun HabitatApp(viewModel: HabitatViewModel) {
    // Con lifecycle: la pantalla deja de colectar estados cuando la app no está visible.
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val window = (LocalContext.current as? android.app.Activity)?.window
    val darkTheme = androidx.compose.foundation.isSystemInDarkTheme()
    androidx.compose.runtime.SideEffect {
        window?.let {
            // Conectar siempre tiene un hero oscuro detrás de la barra, incluso en tema claro.
            androidx.core.view.WindowCompat.getInsetsController(it, it.decorView)
                .isAppearanceLightStatusBars = state.connected && !darkTheme
        }
    }

    if (!state.connected) {
        // Atrás en el paso del robot vuelve al del nombre; en el primero sale de la app como siempre.
        BackHandler(enabled = state.connectStep == ConnectStep.Robot && !state.connecting) {
            viewModel.backToOperatorStep()
        }
        ConnectScreen(
            step = state.connectStep,
            onContinue = viewModel::continueToRobotStep,
            onChangeOperator = viewModel::backToOperatorStep,
            onConnectSelected = { name, code -> viewModel.connectSelected(name, code) },
            onConnectAddress = { url, name, code -> viewModel.connect(url, name, code) },
            onConnectDemo = { name, code -> viewModel.connect(null, name, code) },
            connecting = state.connecting,
            error = state.connectError,
            initialServerUrl = state.savedServerUrl,
            initialOperatorName = state.operatorName,
            initialPairingCode = state.pairingCode,
            discoveredRobots = state.discoveredRobots,
            discovering = state.discovering,
            onSearchAgain = viewModel::searchAgain,
            selectedRobotUrl = state.selectedRobotUrl,
            onSelectRobot = viewModel::selectRobot,
        )
        return
    }

    val context = LocalContext.current
    val notificationsEnabled = rememberNotificationsEnabled()
    // Se pide después de la primera conexión, no al abrir la app: recién ahí se entiende para qué sirve.
    val hasDialog = state.popupAlert != null || state.pendingDialog != null || state.disconnectConfirmPending
    val hasSheet = state.propertySheetMode != PropertySheetMode.Closed ||
        state.selectedAlert != null || state.reportMission != null
    if (!hasDialog && !hasSheet) {
        NotificationPermissionPrompt(promptDone = state.notificationsPromptDone, onDone = viewModel::markNotificationsPromptDone)
    }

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
        CompositionLocalProvider(LocalTopBarNotices provides {
            if (state.needsReconnect || state.actionError != null) {
                Column(modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.sm)) {
                    if (state.needsReconnect) {
                        OfflineCacheBanner(
                            cached = state.dataSource == DataSource.Cache,
                            reconnecting = state.connecting,
                            onReconnect = viewModel::reconnect,
                            onGoToConnect = if (state.canDisconnect) viewModel::requestDisconnect else null,
                        )
                    }
                    state.actionError?.let { ActionErrorBanner(message = it, onDismiss = viewModel::dismissActionError) }
                }
            }
        }) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurActive) Modifier.blur(2.dp) else Modifier),
            containerColor = HabitatTheme.colors.surface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                Column {
                    if (state.showStopBar) {
                        GlobalStopBar(
                            stopReason = HabitatDomain.disabledReason(
                                state.domain, Command.C06, state.nowMs, CommandArgs(confirmed = true),
                            ),
                            onRequestCommand = { viewModel.requestCommand(it) },
                            modifier = Modifier.padding(horizontal = Spacing.screen, vertical = Spacing.xs),
                        )
                    }
                    HabitatNavigationBar(
                        currentScreen = state.screen,
                        alertCount = state.activeCausesCount,
                        onNavigate = viewModel::navigate,
                    )
                }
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
                    latencyLabel = state.compactLinkLabel,
                    robotState = state.domain.robot,
                    warning = state.domain.warning,
                    locked = state.locked,
                    onSelectProperty = { viewModel.selectPropertyForPlan(it.id) },
                    onCreateProperty = viewModel::openCreatePropertySheet,
                    onEditProperty = viewModel::openEditPropertySheet,
                    onRepeatRobotScan = viewModel::requestDisconnect,
                    canDisconnect = state.canDisconnect,
                    linkLost = state.needsReconnect,
                    onGoToInspection = { viewModel.navigate(Screen.Mission) },
                    storageLabel = stringResource(when {
                        state.dataSource == DataSource.Cache -> R.string.storage_cached
                        state.isRemote -> R.string.storage_remote
                        else -> R.string.storage_demo
                    }),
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
                    onClearPathPresenceChange = viewModel::setClearPathPresence,
                    onClearPath = viewModel::confirmPathCleared,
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

        }

        if (state.disconnectConfirmPending) {
            HabitatAlertDialog(
                title = stringResource(R.string.disconnect_title),
                text = stringResource(if (state.needsReconnect) R.string.disconnect_guidance_offline else R.string.disconnect_guidance),
                confirmText = stringResource(R.string.disconnect_confirm),
                onConfirm = viewModel::confirmDisconnect,
                dismissText = stringResource(R.string.disconnect_cancel),
                onDismiss = viewModel::dismissDisconnect,
                destructive = true,
                confirmEnabled = state.canDisconnect,
            )
        }

        if (!hasDialog && state.propertySheetMode != PropertySheetMode.Closed) {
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

        state.selectedAlert?.takeIf { !hasDialog && state.propertySheetMode == PropertySheetMode.Closed }?.let { alert ->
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

        state.reportMission?.takeIf { !hasDialog && state.propertySheetMode == PropertySheetMode.Closed && state.selectedAlert == null }?.let { mission ->
            ReportSheet(
                mission = mission,
                report = HabitatDomain.computeReport(mission),
                log = HabitatDomain.missionLog(state.domain, mission),
                onClose = viewModel::closeMissionReport,
            )
        }

        state.popupAlert?.takeIf { !state.disconnectConfirmPending && state.pendingDialog == null }?.let { alert ->
            IncidentPopupDialog(
                alert = alert,
                onClose = viewModel::dismissPopupAlert,
                onViewAlert = viewModel::viewPopupAlert,
            )
        }

        state.pendingDialog?.takeIf { !state.disconnectConfirmPending }?.let { dialog ->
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
    // Un único factor de achique para las cuatro etiquetas: con fuente grande todas miden igual
    val labelGroup = rememberAutoFitGroup(LocalConfiguration.current.fontScale)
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
                    AutoFitText(
                        text = stringResource(dest.labelRes),
                        // Una línea que se achica solo si hace falta: la palabra nunca se parte (escala de fuente 1.5)
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        group = labelGroup,
                    )
                },
                colors = itemColors,
            )
        }
    }
}
