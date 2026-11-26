package com.bladderdiary.app.presentation.main

import androidx.compose.ui.graphics.Color
import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MainScreenSharedTest {
    @Test
    fun `절박감 설명은 의미 라벨과 기존 단계 숫자를 함께 표시한다`() {
        assertEquals("절박감 보통 · 3단계", 3.toUrgencyDescription())
        assertEquals("절박감 매우 강함 · 5단계", 5.toUrgencyDescription())
    }

    @Test
    fun `요약 제목은 오늘과 다른 날짜를 구분해 표시한다`() {
        val today = LocalDate(2026, 11, 26)
        assertEquals("오늘의 요약", summarySectionTitle(today, today))
        assertEquals("선택한 날짜의 요약", summarySectionTitle(LocalDate(2026, 11, 25), today))
    }

    @Test
    fun `배뇨량 요약 표시는 미입력일 때 대시를 반환하고 값이 있으면 mL 단위를 포함한다`() {
        assertEquals("-" to null, (null as Int?).toSummaryVolumeDisplay())
        assertEquals("250" to "mL", 250.toSummaryVolumeDisplay())
    }

    @Test
    fun `배뇨량 빠른 선택 칩은 새 값을 설정하고 같은 값을 다시 누르면 해제한다`() {
        assertEquals("200", toggleVolumePreset("", 200))
        assertEquals("250", toggleVolumePreset("200", 250))
        assertEquals("", toggleVolumePreset("250", 250))
    }

    @Test
    fun `PDF 빠른 기간 프리셋은 기준일을 포함한 정확한 시작일과 종료일을 계산한다`() {
        val anchor = LocalDate(2026, 11, 26)
        assertEquals(
            LocalDate(2026, 11, 24) to anchor,
            PdfDateRangePreset.LAST_3_DAYS.toDateRange(anchor)
        )
        assertEquals(
            LocalDate(2026, 11, 20) to anchor,
            PdfDateRangePreset.LAST_7_DAYS.toDateRange(anchor)
        )
        assertEquals(
            LocalDate(2026, 11, 13) to anchor,
            PdfDateRangePreset.LAST_14_DAYS.toDateRange(anchor)
        )
        assertEquals(
            LocalDate(2026, 10, 28) to anchor,
            PdfDateRangePreset.LAST_30_DAYS.toDateRange(anchor)
        )
    }

    @Test
    fun `캘린더 월간 일평균은 이번 달에는 경과 일수로, 과거 월에는 전체 일수로 계산한다`() {
        val today = LocalDate(2026, 11, 4)
        assertEquals(
            5.0,
            calculateMonthlyDailyAverage(
                totalCount = 20,
                currentYearMonth = LocalDate(2026, 11, 1),
                today = today
            ),
            0.001
        )
        assertEquals(
            1.0,
            calculateMonthlyDailyAverage(
                totalCount = 31,
                currentYearMonth = LocalDate(2026, 10, 1),
                today = today
            ),
            0.001
        )
        assertEquals(
            0.0,
            calculateMonthlyDailyAverage(
                totalCount = 0,
                currentYearMonth = LocalDate(2026, 12, 1),
                today = today
            ),
            0.001
        )
    }

    @Test
    fun `클라우드 동기화 꺼짐 상태는 상단 아이콘을 숨긴다`() {
        val status = MainUiState(isCloudSyncEnabled = false).toHomeSyncStatus(TestHomePalette)

        assertNull(status)
    }

    @Test
    fun `클라우드 동기화 켜짐 idle 상태는 완료 아이콘을 표시한다`() {
        val status = MainUiState(isCloudSyncEnabled = true).toHomeSyncStatus(TestHomePalette)

        assertNotNull(status)
        assertEquals("동기화 완료", status?.label)
        assertEquals(TestHomePalette.primary, status?.tint)
    }

    @Test
    fun `클라우드 동기화 중 상태는 상단 아이콘을 표시한다`() {
        val status = MainUiState(
            isCloudSyncEnabled = true,
            isSyncing = true
        ).toHomeSyncStatus(TestHomePalette)

        assertNotNull(status)
        assertEquals("동기화 중", status?.label)
        assertEquals(TestHomePalette.syncPendingTint, status?.tint)
    }

    @Test
    fun `복원 기록 클라우드 업로드 중 상태는 별도 안내 문구를 표시한다`() {
        val status = MainUiState(
            isCloudSyncEnabled = true,
            isSyncing = true,
            pendingSyncCount = 2,
            shouldShowRestoreCloudUploadNotice = true
        ).toHomeSyncStatus(TestHomePalette)

        assertNotNull(status)
        assertEquals("복원 기록 동기화 중", status?.label)
        assertTrue(status?.message.orEmpty().contains("클라우드용으로 암호화해 업로드 중"))
        assertTrue(status?.message.orEmpty().contains("처음 한 번 오래 걸릴 수 있습니다"))
        assertEquals(TestHomePalette.syncPendingTint, status?.tint)
    }

    @Test
    fun `클라우드 동기화 대기 상태는 상단 아이콘을 표시한다`() {
        val status = MainUiState(
            isCloudSyncEnabled = true,
            pendingSyncCount = 2
        ).toHomeSyncStatus(TestHomePalette)

        assertNotNull(status)
        assertEquals("동기화 대기 2건", status?.label)
        assertEquals(TestHomePalette.syncPendingTint, status?.tint)
    }

    @Test
    fun `Drive 백업이 없으면 자동 백업 아이콘을 숨긴다`() {
        val status = MainUiState().toHomeBackupStatus(TestHomePalette)

        assertNull(status)
    }

    @Test
    fun `Drive 백업 연결 후 자동 백업 꺼짐 상태는 상단 아이콘을 숨긴다`() {
        val status = MainUiState(
            isDriveBackupConnected = true,
            isAutoBackupEnabled = false
        ).toHomeBackupStatus(TestHomePalette)

        assertNull(status)
    }

    @Test
    fun `자동 백업 켜짐 상태는 마지막 성공 시각을 안내한다`() {
        val status = MainUiState(
            isDriveBackupConnected = true,
            isAutoBackupEnabled = true,
            lastBackupSuccessEpochMs = 1_000L
        ).toHomeBackupStatus(TestHomePalette)

        assertNotNull(status)
        assertEquals("Google Drive 자동 백업 켜짐", status?.label)
        assertTrue(status?.message.orEmpty().contains("마지막 성공"))
        assertEquals(TestHomePalette.syncReadyTint, status?.tint)
    }

    @Test
    fun `백업 실패 상태는 확인 필요 문구를 표시한다`() {
        val status = MainUiState(
            isDriveBackupConnected = true,
            isAutoBackupEnabled = true,
            lastBackupFailureEpochMs = 1_000L,
            lastBackupErrorMessage = "네트워크 연결을 확인해 주세요."
        ).toHomeBackupStatus(TestHomePalette)

        assertNotNull(status)
        assertEquals("Google Drive 백업 확인 필요", status?.label)
        assertTrue(status?.message.orEmpty().contains("네트워크 연결"))
        assertEquals(TestHomePalette.syncErrorTint, status?.tint)
    }

    @Test
    fun `자동 백업 꺼짐 상태의 백업 실패는 상단 아이콘을 숨긴다`() {
        val status = MainUiState(
            isDriveBackupConnected = true,
            isAutoBackupEnabled = false,
            lastBackupFailureEpochMs = 1_000L,
            lastBackupErrorMessage = "네트워크 연결을 확인해 주세요."
        ).toHomeBackupStatus(TestHomePalette)

        assertNull(status)
    }
}

private val TestHomePalette = HomePalette(
    backgroundTop = Color.White,
    backgroundBottom = Color.White,
    backgroundGlowPrimary = Color.White,
    backgroundGlowSecondary = Color.White,
    backgroundGlowTertiary = Color.White,
    surfaceGlass = Color.White,
    surfaceStrong = Color.White,
    surfaceMuted = Color.White,
    surfaceTint = Color.White,
    noteSurface = Color.White,
    borderSoft = Color.Gray,
    borderStrong = Color.Gray,
    lineColor = Color.Gray,
    trackMuted = Color.Gray,
    titleText = Color.Black,
    bodyText = Color.Black,
    mutedText = Color.DarkGray,
    subtleText = Color.DarkGray,
    primary = Color.Blue,
    primaryStrong = Color.Blue,
    iconTint = Color(0xFF255A5A),
    primaryButtonStart = Color.Blue,
    primaryButtonEnd = Color.Blue,
    primaryButtonText = Color.White,
    secondaryButtonBackground = Color.White,
    secondaryButtonBorder = Color.Gray,
    secondaryButtonText = Color.Black,
    warningBackground = Color.Yellow,
    warningText = Color.Black,
    syncReadyTint = Color(0xFF1E8B6A),
    syncPendingTint = Color(0xFFC4801F),
    syncErrorTint = Color(0xFFB2453B),
    dangerTint = Color.Red,
    urgencyTones = listOf(
        UrgencyTone(
            container = Color.White,
            content = Color.Black,
            border = Color.Gray
        )
    )
)
