package com.bladderdiary.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LegacyUserSelectionTest {
    @Test
    fun `기록을 가진 계정이 하나면 세션과 상관없이 그 계정을 고른다`() {
        val selected = selectLegacyUserId(
            sessionUserId = "other",
            candidates = listOf(LegacyUserCandidate("only", 10L))
        )

        assertEquals("only", selected)
    }

    @Test
    fun `계정이 여러 개면 세션 저장소의 마지막 계정을 고른다`() {
        val selected = selectLegacyUserId(
            sessionUserId = "older",
            candidates = listOf(
                LegacyUserCandidate("older", 10L),
                LegacyUserCandidate("newer", 20L)
            )
        )

        assertEquals("older", selected)
    }

    @Test
    fun `계정이 여러 개이고 세션이 없으면 가장 최근에 수정된 기록의 계정을 고른다`() {
        val selected = selectLegacyUserId(
            sessionUserId = null,
            candidates = listOf(
                LegacyUserCandidate("older", 10L),
                LegacyUserCandidate("newer", 20L)
            )
        )

        assertEquals("newer", selected)
    }

    @Test
    fun `세션 계정에 기록이 없으면 기록을 잃지 않도록 가장 최근 계정을 고른다`() {
        val selected = selectLegacyUserId(
            sessionUserId = "empty-session",
            candidates = listOf(
                LegacyUserCandidate("older", 10L),
                LegacyUserCandidate("newer", 20L)
            )
        )

        assertEquals("newer", selected)
    }

    @Test
    fun `기록이 없으면 설정 이관을 위해 세션 계정을 고른다`() {
        assertEquals("session", selectLegacyUserId("session", emptyList()))
        assertNull(selectLegacyUserId(null, emptyList()))
        assertNull(selectLegacyUserId(" ", emptyList()))
    }
}
