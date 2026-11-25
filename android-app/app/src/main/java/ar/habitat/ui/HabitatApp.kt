package ar.habitat.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ar.habitat.data.repository.DataSource
import ar.habitat.ui.components.ActionErrorBanner
import ar.habitat.ui.components.OfflineCacheBanner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.unit.dp
import ar.habitat.data.MockData
import ar.habitat.domain.HabitatDomain
import ar.habitat.model.Command
import ar.habitat.model.CommandArgs
import ar.habitat.model.Screen
import ar.habitat.ui.components.BottomNav
import ar.habitat.ui.components.ConfirmationDialog
import ar.habitat.ui.components.IncidentPopupDialog
import ar.habitat.ui.screens.*
import ar.habitat.ui.state.HabitatViewModel
import ar.habitat.ui.state.PropertySheetMode
import ar.habitat.ui.theme.MdSurface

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
        )
        return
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
            .background(MdSurface),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (blurActive) Modifier.blur(2.dp) else Modifier),
        ) {
            when (state.screen) {
                Screen.Properties -> PropertiesScreen(
                    properties = state.domain.properties,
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
                )

                Screen.Alerts -> AlertsScreen(
                    alerts = state.domain.alerts,
                    activeCausesCount = state.activeCausesCount,
                    onSelectAlert = { viewModel.openAlertDetail(it.id) },
                )

                Screen.History -> HistoryScreen(
                    missions = state.domain.missions,
                    completionRate = state.completionRate,
                    onOpenMission = { viewModel.openMissionReport(it.id) },
                )
            }

            BottomNav(
                currentScreen = state.screen,
                alertCount = state.unacknowledgedCount,
                onNavigate = viewModel::navigate,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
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
