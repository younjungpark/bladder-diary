package com.bladderdiary.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MainActivityAuthReturnTrackerTest {
    @Test
    fun `외부 화면에서 callback 없이 복귀하면 취소로 판별한다`() {
        val tracker = AuthReturnTracker()

        tracker.onStopped(isChangingConfigurations = false)

        assertTrue(tracker.onResumed())
        assertFalse(tracker.onResumed())
    }

    @Test
    fun `정상 callback과 함께 복귀하면 취소로 판별하지 않는다`() {
        val tracker = AuthReturnTracker()

        tracker.onStopped(isChangingConfigurations = false)
        tracker.onAuthCallbackReceived()

        assertFalse(tracker.onResumed())
    }

    @Test
    fun `화면 회전으로 중단되면 OAuth 취소로 판별하지 않는다`() {
        val tracker = AuthReturnTracker()

        tracker.onStopped(isChangingConfigurations = true)

        assertFalse(tracker.onResumed())
    }

    @Test
    fun `외부 인증 중 Activity가 재생성되어도 중단 상태를 유지한다`() {
        val processTracker = AuthReturnTracker()

        processTracker.onStopped(isChangingConfigurations = false)
        processTracker.onStopped(isChangingConfigurations = true)

        assertTrue(processTracker.onResumed())
        assertFalse(processTracker.onResumed())
    }
}
