package com.bladderdiary.app.data.remote

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SupabaseApiAuthTest {
    @Test
    fun `회원가입 요청에 앱 callback redirect를 포함한다`() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/auth/v1/signup", request.url.encodedPath)
            assertEquals("bladderdiary://auth/callback", request.url.parameters["redirect_to"])
            respond(
                content = """{"user":{"id":"user-1","email":"user@example.com"}}""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders()
            )
        }
        val api = testApi(engine)

        val response = api.signUp(
            email = "user@example.com",
            password = "password",
            redirectUri = "bladderdiary://auth/callback"
        )

        assertEquals("user-1", response.user?.id)
    }

    @Test
    fun `인증 재전송과 비밀번호 찾기 요청에 callback redirect를 포함한다`() = runTest {
        val requestedPaths = mutableListOf<String>()
        val engine = MockEngine { request ->
            requestedPaths += request.url.encodedPath
            assertEquals("bladderdiary://auth/callback", request.url.parameters["redirect_to"])
            respond("{}", HttpStatusCode.OK, jsonHeaders())
        }
        val api = testApi(engine)

        api.resendSignupConfirmation("user@example.com", "bladderdiary://auth/callback")
        api.requestPasswordReset("user@example.com", "bladderdiary://auth/callback")

        assertEquals(listOf("/auth/v1/resend", "/auth/v1/recover"), requestedPaths)
    }

    @Test
    fun `비밀번호 변경은 인증된 user endpoint를 사용한다`() = runTest {
        val engine = MockEngine { request ->
            assertEquals(HttpMethod.Put, request.method)
            assertEquals("/auth/v1/user", request.url.encodedPath)
            assertEquals("Bearer recovery-token", request.headers[HttpHeaders.Authorization])
            respond(
                content = """{"id":"user-1","email":"user@example.com"}""",
                status = HttpStatusCode.OK,
                headers = jsonHeaders()
            )
        }
        val api = testApi(engine)

        val user = api.updatePassword("recovery-token", "new-password")

        assertEquals("user-1", user.id)
    }

    @Test
    fun `원시 Auth 오류 본문 대신 안전한 오류 코드만 전달한다`() = runTest {
        val engine = MockEngine {
            respond(
                content = """{"code":"invalid_credentials","msg":"raw server detail"}""",
                status = HttpStatusCode.BadRequest,
                headers = jsonHeaders()
            )
        }
        val api = testApi(engine)

        val error = runCatching {
            api.signIn("user@example.com", "wrong-password")
        }.exceptionOrNull() as SupabaseAuthException

        assertEquals("invalid_credentials", error.errorCode)
        assertEquals("Supabase 인증 요청에 실패했습니다.", error.message)
    }

    private fun testApi(engine: MockEngine): SupabaseApi {
        val client = HttpClient(engine) {
            install(ContentNegotiation) {
                json(SupabaseJson)
            }
        }
        return SupabaseApi(
            client = client,
            baseUrl = "https://example.supabase.co",
            anonKey = "public-test-key"
        )
    }

    private fun jsonHeaders() = headersOf(
        HttpHeaders.ContentType,
        ContentType.Application.Json.toString()
    )
}
