package com.bladderdiary.app.presentation.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.bladderdiary.app.core.AppGraph
import com.bladderdiary.app.core.AppStartupState
import com.bladderdiary.app.presentation.main.CalendarScreen
import com.bladderdiary.app.presentation.main.CalendarViewModel
import com.bladderdiary.app.presentation.main.MainScreen
import com.bladderdiary.app.presentation.main.MainViewModel
import com.bladderdiary.app.presentation.pin.PinScreen
import com.bladderdiary.app.presentation.pin.PinViewModel
import com.bladderdiary.app.presentation.privacy.BackupRefreshNoticeDialog
import com.bladderdiary.app.presentation.privacy.PrivacyNoticeDialog
import kotlinx.coroutines.launch

/** 데이터 준비가 끝난 뒤에만 화면과 ViewModel을 만든다. 준비 중에는 스플래시가 화면을 덮는다. */
@Composable
fun AppNavGraph() {
    val startupState by AppGraph.startupState.collectAsStateWithLifecycle()
    when (val state = startupState) {
        AppStartupState.Preparing -> Unit
        is AppStartupState.Failed -> StartupFailedScreen(message = state.message)
        AppStartupState.Ready -> ReadyAppNavGraph()
    }
}

@Composable
private fun StartupFailedScreen(message: String) {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = message, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun ReadyAppNavGraph() {
    val coroutineScope = rememberCoroutineScope()
    val calendarViewModel: CalendarViewModel = viewModel(
        factory = CalendarViewModel.factory(AppGraph.getMonthlyCountsUseCase)
    )
    val pinViewModel: PinViewModel = viewModel(
        factory = PinViewModel.factory(lockRepository = AppGraph.lockRepository)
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
            backupRepository = AppGraph.backupRepository,
            appDataResetRepository = AppGraph.appDataResetRepository
        )
    )
    val pinState by pinViewModel.uiState.collectAsStateWithLifecycle()
    val mainState by mainViewModel.uiState.collectAsStateWithLifecycle()
    val isFirstRunNoticeAcknowledged by AppGraph.appNoticeStore.isFirstRunNoticeAcknowledgedFlow
        .collectAsStateWithLifecycle(initialValue = null)
    val isBackupRefreshNoticePending by AppGraph.appNoticeStore.isBackupRefreshNoticePendingFlow
        .collectAsStateWithLifecycle(initialValue = false)

    var showCalendar by remember { mutableStateOf(false) }
    var showPinSetup by remember { mutableStateOf(false) }
    var showPrivacyNotice by remember { mutableStateOf(false) }
    var showForgotPinReset by remember { mutableStateOf(false) }

    LaunchedEffect(pinState.isPinSet) {
        if (pinState.isPinSet && showPinSetup) {
            showPinSetup = false
        }
        if (!pinState.isPinSet) {
            showForgotPinReset = false
        }
    }

    // 저장된 PIN 상태를 읽기 전에는 아무 화면도 그리지 않는다. 읽기 전 기본값(PIN 없음)으로 기록이 잠깐 보이지 않게 하려는 것이다.
    if (!pinState.isLockStateLoaded) return

    // 처음 실행 안내는 PIN 잠금보다 먼저 보여 준다(안내 → PIN → 메인). 안내에는 기록 내용이 없다.
    if (isFirstRunNoticeAcknowledged == false) {
        PrivacyNoticeDialog(
            onConfirm = {
                coroutineScope.launch { AppGraph.appNoticeStore.acknowledgeFirstRunNotice() }
            }
        )
        return
    }

    val isLocked = pinState.isPinSet && !pinState.isUnlocked
    if (isLocked) {
        PinScreen(
            viewModel = pinViewModel,
            onForgotPin = { showForgotPinReset = true }
        )
    } else if (showPinSetup) {
        PinScreen(
            viewModel = pinViewModel,
            onCancel = { showPinSetup = false }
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
            isPinSet = pinState.isPinSet,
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
            onOpenPrivacyNotice = { showPrivacyNotice = true }
        )
    }

    // PIN을 잊었을 때는 PIN만 지우지 않고 앱 데이터를 초기화한다. 그래야 PIN을 우회해 기록을 볼 수 없다.
    if (isLocked) {
        ForgotPinResetDialog(
            isVisible = showForgotPinReset,
            isResetting = mainState.isResettingAppData,
            onDismiss = { showForgotPinReset = false },
            onConfirm = {
                showForgotPinReset = false
                mainViewModel.resetAppData()
            }
        )
        return
    }

    when {
        isFirstRunNoticeAcknowledged != true -> Unit

        showPrivacyNotice -> PrivacyNoticeDialog(
            onConfirm = { showPrivacyNotice = false },
            onDismiss = { showPrivacyNotice = false },
            confirmLabel = "닫기"
        )

        isBackupRefreshNoticePending -> BackupRefreshNoticeDialog(
            onDismiss = {
                coroutineScope.launch { AppGraph.appNoticeStore.dismissBackupRefreshNotice() }
            }
        )
    }
}

@Composable
private fun ForgotPinResetDialog(
    isVisible: Boolean,
    isResetting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    if (!isVisible) return
    AlertDialog(
        onDismissRequest = { if (!isResetting) onDismiss() },
        title = { Text("PIN을 잊으셨나요?") },
        text = {
            Text(
                "PIN은 이 기기에만 있어서 따로 되찾거나 재설정할 수 없습니다. 앱 데이터를 초기화하면 PIN과 함께 이 기기의 기록이 모두 지워집니다. " +
                    "Google Drive 백업이나 백업 파일이 있으면 초기화한 뒤 백업 비밀번호로 복원할 수 있습니다."
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = !isResetting) {
                Text(if (isResetting) "처리 중" else "앱 데이터 초기화")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isResetting) {
                Text("취소")
            }
        }
    )
}
