package com.bladderdiary.app.presentation.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.bladderdiary.app.domain.model.CloudSyncPreference
import com.bladderdiary.app.domain.model.SyncReport
import com.bladderdiary.app.domain.model.VoidingEvent
import com.bladderdiary.app.domain.model.VoidingRepository
import com.bladderdiary.app.domain.usecase.GetMonthlyCountsUseCase
import com.bladderdiary.app.ui.theme.BladderDiaryTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class MainScreenImprovementsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun mainContentShowsSelectedDateSummaryAndGoTodayButton() {
        val today = LocalDate(2026, 11, 26)
        val yesterday = LocalDate(2026, 11, 25)
        var goTodayClicked = false

        composeRule.setContent {
            BladderDiaryTheme {
                val palette = rememberHomePalette()
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.backgroundTop)
                ) {
                    MainContent(
                        state = MainUiState(
                            selectedDate = yesterday,
                            dailyCount = 1,
                            dailyVolumeMl = null
                        ),
                        today = today,
                        palette = palette,
                        isAddActionEnabled = true,
                        onPreviousDay = {},
                        onNextDay = {},
                        onGoToday = { goTodayClicked = true },
                        onPickDate = {},
                        onAddEvent = {},
                        onEditEvent = {},
                        onDeleteEvent = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText("선택한 날짜의 요약").assertIsDisplayed()
        composeRule.onNodeWithText("오늘로 이동").assertIsDisplayed()
        composeRule.onAllNodesWithText("0 mL").assertCountEquals(0)
        composeRule.onAllNodesWithText("-").assertCountEquals(2)

        composeRule.onNodeWithText("오늘로 이동").performClick()
        assertTrue(goTodayClicked)
    }

    @Test
    fun eventEditorKeepsSaveButtonVisibleAndSupportsVolumePresetAndDelete() {
        var volumeText by mutableStateOf("")
        var deleteClicked = false
        var saveClicked = false

        composeRule.setContent {
            BladderDiaryTheme {
                EventEditorDialog(
                    isVisible = true,
                    title = "기록 수정",
                    confirmLabel = "저장",
                    timeText = "오전 09:30",
                    urgency = 2,
                    hasIncontinence = false,
                    isNocturia = false,
                    volumeText = volumeText,
                    memoText = "",
                    isE2eeChecking = false,
                    onUrgencyChange = {},
                    onPickTime = {},
                    onIncontinenceChange = {},
                    onNocturiaChange = {},
                    onVolumeChange = { volumeText = it },
                    onMemoChange = {},
                    onDelete = { deleteClicked = true },
                    onDismiss = {},
                    onConfirm = { saveClicked = true }
                )
            }
        }

        // 스크롤 없이 하단 저장/취소 버튼과 상단 삭제 버튼이 즉시 보여야 한다.
        composeRule.onNodeWithText("저장").assertIsDisplayed()
        composeRule.onNodeWithText("취소").assertIsDisplayed()
        composeRule.onNodeWithText("삭제").assertIsDisplayed()

        val preset250Chip = hasText("250") and hasClickAction() and hasSetTextAction().not()
        composeRule.onNode(preset250Chip).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals("250", volumeText)

        composeRule.onNode(preset250Chip).performClick()
        composeRule.waitForIdle()
        assertEquals("", volumeText)

        composeRule.onNodeWithText("삭제").performClick()
        assertTrue(deleteClicked)

        composeRule.onNodeWithText("저장").performClick()
        assertTrue(saveClicked)
    }

    @Test
    fun pdfExportDialogAppliesQuickDateRangePreset() {
        val today = LocalDate(2026, 11, 26)
        var startDate by mutableStateOf(today)
        var endDate by mutableStateOf(today)

        composeRule.setContent {
            BladderDiaryTheme {
                PdfExportDialog(
                    isVisible = true,
                    today = today,
                    startDate = startDate,
                    endDate = endDate,
                    includeMemo = false,
                    isExporting = false,
                    onSelectRange = { start, end ->
                        startDate = start
                        endDate = end
                    },
                    onToggleIncludeMemo = {},
                    onPickStartDate = {},
                    onPickEndDate = {},
                    onDismiss = {},
                    onConfirm = {}
                )
            }
        }

        composeRule.onNodeWithText("최근 3일").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        assertEquals(LocalDate(2026, 11, 24), startDate)
        assertEquals(today, endDate)
        composeRule.onNodeWithText("시작일: 2026년 11월 24일").assertIsDisplayed()
        composeRule.onNodeWithText("종료일: 2026년 11월 26일").assertIsDisplayed()
    }

    @Test
    fun calendarScreenShowsCurrentMonthButtonWhenBrowsingPreviousMonth() {
        val viewModel = CalendarViewModel(
            GetMonthlyCountsUseCase(FakeCalendarVoidingRepository())
        )

        composeRule.setContent {
            BladderDiaryTheme {
                CalendarScreen(
                    viewModel = viewModel,
                    onDateSelected = {},
                    onBack = {}
                )
            }
        }

        composeRule.onAllNodesWithText("이번 달").assertCountEquals(0)
        composeRule.onNodeWithText("이전 달").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("이번 달").assertIsDisplayed()

        composeRule.onNodeWithText("이번 달").performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("이번 달").assertCountEquals(0)
    }
}

private class FakeCalendarVoidingRepository : VoidingRepository {
    override suspend fun addNow(
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun addAt(
        date: LocalDate,
        hour: Int,
        minute: Int,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun updateEvent(
        localId: String,
        hour: Int,
        minute: Int,
        urgency: Int,
        hasIncontinence: Boolean,
        isNocturia: Boolean,
        memo: String?,
        volumeMl: Int?
    ): Result<Unit> = Result.success(Unit)

    override suspend fun getByDateRange(
        startDate: LocalDate,
        endDate: LocalDate
    ): Result<List<VoidingEvent>> = Result.success(emptyList())

    override fun observeByDate(date: LocalDate): Flow<List<VoidingEvent>> = flowOf(emptyList())

    override fun observeDailyCount(date: LocalDate): Flow<Int> = flowOf(0)

    override fun observeMonthlyCounts(yearMonth: String): Flow<Map<LocalDate, Int>> = flowOf(
        mapOf(
            LocalDate.parse("$yearMonth-01") to 5,
            LocalDate.parse("$yearMonth-02") to 7
        )
    )

    override fun observePendingSyncCount(): Flow<Int> = flowOf(0)

    override fun observePendingSyncError(): Flow<String?> = flowOf(null)

    override fun observeSyncInProgress(): Flow<Boolean> = flowOf(false)

    override fun observeCloudSyncPreference(): Flow<CloudSyncPreference> =
        flowOf(CloudSyncPreference(isEnabled = false, hasUserChoice = true))

    override fun observeDefaultUrgency(): Flow<Int> = flowOf(3)

    override suspend fun delete(localId: String): Result<Unit> = Result.success(Unit)

    override suspend fun fetchAndSyncAll(): Result<Unit> = Result.success(Unit)

    override suspend fun syncPending(): Result<SyncReport> = Result.success(SyncReport(0, 0))

    override suspend fun requeueAllForUpload(): Result<Unit> = Result.success(Unit)

    override suspend fun setCloudSyncEnabled(isEnabled: Boolean): Result<Unit> =
        Result.success(Unit)
}
