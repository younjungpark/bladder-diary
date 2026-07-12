package com.bladderdiary.app.presentation.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bladderdiary.app.core.AppGraph
import com.bladderdiary.app.presentation.auth.AuthScreen
import com.bladderdiary.app.presentation.auth.AuthViewModel
import com.bladderdiary.app.presentation.e2ee.E2eeEntryMode
import com.bladderdiary.app.presentation.e2ee.E2eePassphraseScreen
import com.bladderdiary.app.presentation.e2ee.E2eePassphraseViewModel
import com.bladderdiary.app.presentation.main.CalendarScreen
import com.bladderdiary.app.presentation.main.CalendarViewModel
import com.bladderdiary.app.presentation.main.CloudSyncRequiredChoiceDialog
import com.bladderdiary.app.presentation.main.MainScreen
import com.bladderdiary.app.presentation.main.MainViewModel
import com.bladderdiary.app.presentation.pin.PinScreen
import com.bladderdiary.app.presentation.pin.PinViewModel
import com.bladderdiary.app.presentation.privacy.SensitiveCloudNoticeDialog
import kotlinx.coroutines.launch

@Composable
fun AppNavGraph() {
    val coroutineScope = rememberCoroutineScope()
    val authViewModel: AuthViewModel = viewModel(
        factory = AuthViewModel.factory(
            AppGraph.authRepository,
            AppGraph.voidingRepository
        )
    )
    val calendarViewModel: CalendarViewModel = viewModel(
        factory = CalendarViewModel.factory(
            AppGraph.getMonthlyCountsUseCase
        )
    )
    val pinViewModel: PinViewModel = viewModel(
        factory = PinViewModel.factory(
            authRepository = AppGraph.authRepository,
            lockRepository = AppGraph.lockRepository
        )
    )
    val e2eeViewModel: E2eePassphraseViewModel = viewModel(
        factory = E2eePassphraseViewModel.factory(
            e2eeRepository = AppGraph.e2eeRepository,
            voidingRepository = AppGraph.voidingRepository
        )
    )
    val mainViewModel: MainViewModel = viewModel(
        factory = MainViewModel.factory(
            addVoidingEventUseCase = AppGraph.addVoidingEventUseCase,
            getDailyEventsUseCase = AppGraph.getDailyEventsUseCase,
            getDailyCountUseCase = AppGraph.getDailyCountUseCase,
            deleteVoidingEventUseCase = AppGraph.deleteVoidingEventUseCase,
            updateVoidingEventUseCase = AppGraph.updateVoidingEventUseCase,
            voidingPdfExporter = AppGraph.voidingPdfExporter,
            voidingRepository = AppGraph.voidingRepository,
            backupRepository = AppGraph.backupRepository
        )
    )
    val authState by authViewModel.uiState.collectAsStateWithLifecycle()
    val pinState by pinViewModel.uiState.collectAsStateWithLifecycle()
    val e2eeState by e2eeViewModel.uiState.collectAsStateWithLifecycle()
    val mainState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val isCloudDataNoticeAcknowledged by AppGraph.cloudDataNoticeStore.isAcknowledgedFlow
        .collectAsStateWithLifecycle(initialValue = null)

    var showCalendar by remember { mutableStateOf(false) }
    var showPinSetup by remember { mutableStateOf(false) }
    var showE2eeSettings by remember { mutableStateOf(false) }
    var e2eeSettingsOpenedForSetup by remember { mutableStateOf(false) }
    var mainE2eeNotice by remember { mutableStateOf<String?>(null) }
    var showCloudDataNoticeDetails by remember { mutableStateOf(false) }
    var pendingCloudSyncEnableAfterE2ee by remember { mutableStateOf(false) }

    val acknowledgeCloudDataNotice: () -> Unit = {
        coroutineScope.launch {
            AppGraph.cloudDataNoticeStore.acknowledgeCurrentNotice()
        }
    }
    val requestSetCloudSyncEnabled: (Boolean) -> Unit = { isEnabled ->
        if (!isEnabled) {
            pendingCloudSyncEnableAfterE2ee = false
            mainViewModel.setCloudSyncEnabled(false)
        } else if (e2eeState.isEnabled && e2eeState.isUnlocked) {
            mainViewModel.setCloudSyncEnabled(true)
        } else {
            pendingCloudSyncEnableAfterE2ee = true
            showE2eeSettings = true
            e2eeSettingsOpenedForSetup = !e2eeState.isEnabled
        }
    }

    // 로그인 화면으로 돌아가거나 재로그인 직후에는 PIN 설정 화면 자동 진입 상태를 초기화합니다.
    LaunchedEffect(authState.isLoggedIn) {
        if (!authState.isLoggedIn) {
            showCalendar = false
            showPinSetup = false
            showE2eeSettings = false
            e2eeSettingsOpenedForSetup = false
            mainE2eeNotice = null
            showCloudDataNoticeDetails = false
            pendingCloudSyncEnableAfterE2ee = false
        }
    }

    // PIN 설정이 완료되면 showPinSetup을 false로 돌려줌
    LaunchedEffect(pinState.isPinSet) {
        if (pinState.isPinSet && showPinSetup) {
            showPinSetup = false
        }
    }

    LaunchedEffect(e2eeState.isEnabled, showE2eeSettings, e2eeSettingsOpenedForSetup) {
        if (e2eeState.isEnabled && showE2eeSettings && e2eeSettingsOpenedForSetup) {
            showE2eeSettings = false
            e2eeSettingsOpenedForSetup = false
        }
    }

    LaunchedEffect(e2eeState.isEnabled) {
        if (!e2eeState.isEnabled) {
            mainE2eeNotice = null
        }
    }

    LaunchedEffect(
        pendingCloudSyncEnableAfterE2ee,
        e2eeState.isEnabled,
        e2eeState.isUnlocked
    ) {
        if (pendingCloudSyncEnableAfterE2ee && e2eeState.isEnabled && e2eeState.isUnlocked) {
            pendingCloudSyncEnableAfterE2ee = false
            showE2eeSettings = false
            e2eeSettingsOpenedForSetup = false
            mainViewModel.setCloudSyncEnabled(true)
        }
    }

    val requiresE2eeRemoteStateCheck = authState.isLoggedIn &&
        mainState.isCloudSyncEnabled &&
        !e2eeState.isRemoteStateKnown
    val requiresCloudRecordEncryption = authState.isLoggedIn &&
        mainState.isCloudSyncEnabled &&
        e2eeState.isRemoteStateKnown &&
        !e2eeState.isCheckingRemoteState &&
        (!e2eeState.isEnabled || !e2eeState.isUnlocked)

    if (!authState.isLoggedIn) {
        AuthScreen(
            viewModel = authViewModel,
            isCloudDataNoticeAcknowledged = isCloudDataNoticeAcknowledged == true,
            onAcknowledgeCloudDataNotice = acknowledgeCloudDataNotice,
            onShowCloudDataNotice = { showCloudDataNoticeDetails = true }
        )
    } else if (pinState.isPinSet && !pinState.isUnlocked) {
        // 이미 PIN이 설정되어 있고 잠긴 상태 (앱 시작/백그라운드 복귀 등)
        PinScreen(viewModel = pinViewModel)
    } else if (requiresE2eeRemoteStateCheck) {
        E2eePassphraseScreen(
            viewModel = e2eeViewModel,
            entryMode = E2eeEntryMode.AUTO,
            onCancel = { mainViewModel.setCloudSyncEnabled(false) },
            onSignOut = {
                pinViewModel.clearRuntimeUnlock()
                e2eeViewModel.clearRuntimeUnlock()
                authViewModel.signOut()
            }
        )
    } else if (requiresCloudRecordEncryption) {
        E2eePassphraseScreen(
            viewModel = e2eeViewModel,
            entryMode = E2eeEntryMode.AUTO,
            onCancel = {
                pendingCloudSyncEnableAfterE2ee = false
                mainViewModel.setCloudSyncEnabled(false)
            },
            onSignOut = {
                pendingCloudSyncEnableAfterE2ee = false
                pinViewModel.clearRuntimeUnlock()
                e2eeViewModel.clearRuntimeUnlock()
                authViewModel.signOut()
            }
        )
    } else if (!e2eeState.isCheckingRemoteState && e2eeState.isEnabled && !e2eeState.isUnlocked) {
        E2eePassphraseScreen(
            viewModel = e2eeViewModel,
            entryMode = E2eeEntryMode.AUTO,
            onSignOut = {
                pinViewModel.clearRuntimeUnlock()
                e2eeViewModel.clearRuntimeUnlock()
                authViewModel.signOut()
            }
        )
    } else if (showPinSetup) {
        // 사용자가 PIN 설정을 원할 때 진입
        PinScreen(
            viewModel = pinViewModel,
            onCancel = { showPinSetup = false }
        )
    } else if (showE2eeSettings) {
        E2eePassphraseScreen(
            viewModel = e2eeViewModel,
            entryMode = E2eeEntryMode.MANAGE,
            onCancel = {
                pendingCloudSyncEnableAfterE2ee = false
                showE2eeSettings = false
                e2eeSettingsOpenedForSetup = false
            },
            onPassphraseChanged = { message ->
                mainE2eeNotice = message
                showE2eeSettings = false
                e2eeSettingsOpenedForSetup = false
                pendingCloudSyncEnableAfterE2ee = false
            }
        )
    } else if (showCalendar) {
        CalendarScreen(
            viewModel = calendarViewModel,
            onDateSelected = { date ->
                mainViewModel.setDate(date)
                showCalendar = false
            },
            onBack = { showCalendar = false }
        )
    } else {
        MainScreen(
            viewModel = mainViewModel,
            currentAccountLabel = authState.currentAccount?.summary,
            isPinSet = pinState.isPinSet,
            isE2eeEnabled = e2eeState.isEnabled,
            isE2eeChecking = e2eeState.isCheckingRemoteState,
            e2eeNoticeMessage = mainE2eeNotice,
            isDeletingAccount = authState.isDeletingAccount,
            accountDeletionErrorMessage = authState.accountDeletionErrorMessage,
            driveAuthorizationClientProvider = { AppGraph.driveAuthorizationClient },
            diagnosticLogProvider = { AppGraph.diagnosticLogStore.readForExport() },
            onShowCalendar = { showCalendar = true },
            onTogglePin = {
                if (pinState.isPinSet) {
                    pinViewModel.removePin()
                } else {
                    showPinSetup = true
                }
            },
            onOpenE2eeSettings = {
                showE2eeSettings = true
                e2eeSettingsOpenedForSetup = !e2eeState.isEnabled
            },
            onSetCloudSyncEnabled = requestSetCloudSyncEnabled,
            onConsumeE2eeNotice = { mainE2eeNotice = null },
            onConsumeAccountDeletionError = authViewModel::consumeAccountDeletionError,
            onDeleteAccount = authViewModel::deleteAccountData,
            onSignOut = {
                pinViewModel.clearRuntimeUnlock()
                e2eeViewModel.clearRuntimeUnlock()
                authViewModel.signOut()
            }
        )
    }

    val canShowRequiredCloudDataNotice = authState.isLoggedIn &&
        isCloudDataNoticeAcknowledged == false &&
        !requiresE2eeRemoteStateCheck &&
        !(pinState.isPinSet && !pinState.isUnlocked) &&
        !(!e2eeState.isCheckingRemoteState && e2eeState.isEnabled && !e2eeState.isUnlocked)
    val canShowRequiredCloudSyncChoice = authState.isLoggedIn &&
        isCloudDataNoticeAcknowledged == true &&
        !mainState.hasCloudSyncChoice &&
        !requiresE2eeRemoteStateCheck &&
        !(pinState.isPinSet && !pinState.isUnlocked) &&
        !(!e2eeState.isCheckingRemoteState && e2eeState.isEnabled && !e2eeState.isUnlocked)

    if (canShowRequiredCloudDataNotice) {
        SensitiveCloudNoticeDialog(
            onConfirm = acknowledgeCloudDataNotice,
            confirmLabel = "확인했습니다"
        )
    } else if (canShowRequiredCloudSyncChoice) {
        CloudSyncRequiredChoiceDialog(
            isChanging = mainState.isCloudSyncChanging,
            onUseLocalOnly = { mainViewModel.setCloudSyncEnabled(false) },
            onEnableCloudSync = { requestSetCloudSyncEnabled(true) }
        )
    } else if (showCloudDataNoticeDetails) {
        SensitiveCloudNoticeDialog(
            onConfirm = {
                showCloudDataNoticeDetails = false
                acknowledgeCloudDataNotice()
            },
            onDismiss = { showCloudDataNoticeDetails = false },
            confirmLabel = "확인했습니다"
        )
    }
}
