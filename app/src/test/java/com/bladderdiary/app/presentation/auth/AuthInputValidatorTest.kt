package com.bladderdiary.app.presentation.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AuthInputValidatorTest {
    @Test
    fun `이메일 앞뒤 공백은 허용하고 올바른 형식을 통과시킨다`() {
        assertNull(validateEmail("  user@example.com  "))
    }

    @Test
    fun `빈 이메일과 잘못된 이메일 형식을 구분한다`() {
        assertEquals("이메일을 입력해주세요.", validateEmail("  "))
        assertEquals("올바른 이메일 형식으로 입력해주세요.", validateEmail("user@invalid"))
    }

    @Test
    fun `회원가입 비밀번호는 최소 길이를 검증한다`() {
        assertEquals(
            "비밀번호는 ${MIN_PASSWORD_LENGTH}자 이상 입력해주세요.",
            validatePassword("12345", requirePolicy = true)
        )
        assertNull(validatePassword("123456", requirePolicy = true))
    }

    @Test
    fun `비밀번호 확인 불일치를 검증한다`() {
        assertEquals(
            "비밀번호가 서로 일치하지 않습니다.",
            validatePasswordConfirmation("123456", "654321")
        )
        assertNull(validatePasswordConfirmation("123456", "123456"))
    }
}
