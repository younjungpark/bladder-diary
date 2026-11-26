package com.bladderdiary.app.data.repository

import com.bladderdiary.app.domain.model.DEFAULT_URGENCY
import org.junit.Assert.assertEquals
import org.junit.Test

class DefaultUrgencyResolutionTest {
    @Test
    fun `저장된 이전 절박감이 있으면 최근 기록보다 우선 사용한다`() {
        val result = resolveDefaultUrgency(
            savedUrgency = 2,
            latestEventUrgency = 5
        )

        assertEquals(2, result)
    }

    @Test
    fun `저장된 이전 절박감이 없으면 최근 기록의 절박감을 사용한다`() {
        val result = resolveDefaultUrgency(
            savedUrgency = null,
            latestEventUrgency = 4
        )

        assertEquals(4, result)
    }

    @Test
    fun `저장된 값과 최근 기록이 모두 없으면 기본값 3을 사용한다`() {
        val result = resolveDefaultUrgency(
            savedUrgency = null,
            latestEventUrgency = null
        )

        assertEquals(DEFAULT_URGENCY, result)
    }

    @Test
    fun `범위를 벗어난 저장값은 무시하고 최근 기록이나 기본값으로 대체한다`() {
        assertEquals(
            1,
            resolveDefaultUrgency(
                savedUrgency = 0,
                latestEventUrgency = 1
            )
        )
        assertEquals(
            DEFAULT_URGENCY,
            resolveDefaultUrgency(
                savedUrgency = 6,
                latestEventUrgency = -1
            )
        )
    }
}
