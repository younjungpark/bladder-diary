package com.bladderdiary.app.presentation.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthScreenNoticePolicyTest {
    @Test
    fun `민감정보 안내를 확인하기 전에는 로그인 화면에 확인 영역을 표시한다`() {
        assertTrue(shouldShowCloudDataNoticeAcknowledgement(isAcknowledged = false))
    }

    @Test
    fun `민감정보 안내를 확인한 뒤에는 로그인 화면에서 확인 영역을 숨긴다`() {
        assertFalse(shouldShowCloudDataNoticeAcknowledgement(isAcknowledged = true))
    }
}
