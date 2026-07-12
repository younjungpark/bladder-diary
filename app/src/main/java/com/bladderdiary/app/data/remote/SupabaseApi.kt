package com.bladderdiary.app.data.remote

import com.bladderdiary.app.BuildConfig
import com.bladderdiary.app.data.remote.dto.AccountDeletionRequestDto
import com.bladderdiary.app.data.remote.dto.AuthErrorDto
import com.bladderdiary.app.data.remote.dto.AuthRequest
import com.bladderdiary.app.data.remote.dto.AuthResponseDto
import com.bladderdiary.app.data.remote.dto.AuthUserDto
import com.bladderdiary.app.data.remote.dto.EmailRequest
import com.bladderdiary.app.data.remote.dto.RefreshTokenRequest
import com.bladderdiary.app.data.remote.dto.ResendEmailRequest
import com.bladderdiary.app.data.remote.dto.SoftDeleteRequestDto
import com.bladderdiary.app.data.remote.dto.UpdatePasswordRequest
import com.bladderdiary.app.data.remote.dto.UserE2eeKeyRemoteDto
import com.bladderdiary.app.data.remote.dto.VoidingEventRemoteDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.encodeURLParameter
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

class SupabaseApi(
    private val diagnosticLog: (String) -> Unit = {},
    private val client: HttpClient = createSupabaseHttpClient(),
    baseUrl: String = BuildConfig.SUPABASE_URL,
    anonKey: String = BuildConfig.SUPABASE_ANON_KEY
) {
    private val baseUrl = baseUrl.trimEnd('/')
    private val anonKey = anonKey

    suspend fun signUp(email: String, password: String, redirectUri: String): AuthResponseDto {
        val response = client.post(authUrl("signup", redirectUri)) {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            setBody(AuthRequest(email, password))
        }
        if (response.status !in listOf(HttpStatusCode.OK, HttpStatusCode.Created)) {
            throw response.toAuthException()
        }
        return response.body()
    }

    suspend fun signIn(email: String, password: String): AuthResponseDto {
        val response = client.post("$baseUrl/auth/v1/token?grant_type=password") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            setBody(AuthRequest(email, password))
        }
        if (response.status != HttpStatusCode.OK) {
            throw response.toAuthException()
        }
        return response.body()
    }

    suspend fun resendSignupConfirmation(email: String, redirectUri: String) {
        val response = client.post(authUrl("resend", redirectUri)) {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            setBody(ResendEmailRequest(type = "signup", email = email))
        }
        if (response.status != HttpStatusCode.OK) {
            throw response.toAuthException()
        }
    }

    suspend fun requestPasswordReset(email: String, redirectUri: String) {
        val response = client.post(authUrl("recover", redirectUri)) {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            setBody(EmailRequest(email))
        }
        if (response.status != HttpStatusCode.OK) {
            throw response.toAuthException()
        }
    }

    suspend fun updatePassword(accessToken: String, newPassword: String): AuthUserDto {
        val response = client.put("$baseUrl/auth/v1/user") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            setBody(UpdatePasswordRequest(newPassword))
        }
        if (response.status != HttpStatusCode.OK) {
            throw response.toAuthException()
        }
        return response.body()
    }

    suspend fun refreshSession(refreshToken: String): AuthResponseDto = retryTransientCloudCall(
        operation = "auth_refresh",
        diagnosticLog = diagnosticLog
    ) {
        val response = client.post("$baseUrl/auth/v1/token?grant_type=refresh_token") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            setBody(RefreshTokenRequest(refreshToken))
        }
        if (response.status != HttpStatusCode.OK) {
            throw response.toAuthException()
        }
        response.body()
    }

    suspend fun upsertVoidingEvent(accessToken: String, event: VoidingEventRemoteDto) {
        val response = client.post("$baseUrl/rest/v1/voiding_events?on_conflict=id") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header("Prefer", "resolution=merge-duplicates,return=minimal")
            setBody(listOf(event))
        }
        if (
            response.status !in listOf(
                HttpStatusCode.OK,
                HttpStatusCode.Created,
                HttpStatusCode.NoContent
            )
        ) {
            throw IllegalStateException("이벤트 업로드 실패: ${response.bodyAsText()}")
        }
    }

    suspend fun softDeleteVoidingEvent(
        accessToken: String,
        id: String,
        userId: String,
        deletedAtIso: String
    ) {
        val response = client.patch(
            "$baseUrl/rest/v1/voiding_events?id=eq.$id&user_id=eq.$userId"
        ) {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header("Prefer", "return=minimal")
            setBody(SoftDeleteRequestDto(deletedAtIso))
        }
        if (response.status !in listOf(HttpStatusCode.OK, HttpStatusCode.NoContent)) {
            throw IllegalStateException("이벤트 삭제 동기화 실패: ${response.bodyAsText()}")
        }
    }

    suspend fun getVoidingEvents(accessToken: String, userId: String): List<VoidingEventRemoteDto> =
        retryTransientCloudCall(
            operation = "records_download",
            diagnosticLog = diagnosticLog
        ) {
            val response = client.get("$baseUrl/rest/v1/voiding_events?user_id=eq.$userId") {
                contentType(ContentType.Application.Json)
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            }
            if (response.status != HttpStatusCode.OK) {
                throw IllegalStateException("이벤트 다운로드 실패: ${response.bodyAsText()}")
            }
            response.body()
        }

    suspend fun deleteAccountData(accessToken: String, userId: String) {
        deleteOwnRows(
            tableName = "voiding_events",
            accessToken = accessToken,
            userId = userId,
            failureMessage = "클라우드 기록 삭제 실패"
        )
        deleteOwnRows(
            tableName = "user_e2ee_keys",
            accessToken = accessToken,
            userId = userId,
            failureMessage = "클라우드 E2EE 키 삭제 실패"
        )
    }

    suspend fun createAccountDeletionRequest(
        accessToken: String,
        request: AccountDeletionRequestDto
    ) {
        val response = client.post("$baseUrl/rest/v1/account_deletion_requests") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header("Prefer", "return=minimal")
            setBody(request)
        }
        if (
            response.status !in listOf(
                HttpStatusCode.OK,
                HttpStatusCode.Created,
                HttpStatusCode.NoContent
            )
        ) {
            throw IllegalStateException("탈퇴 요청 기록 실패: ${response.bodyAsText()}")
        }
    }

    suspend fun upsertUserE2eeKey(accessToken: String, key: UserE2eeKeyRemoteDto) {
        retryTransientCloudCall(
            operation = "e2ee_key_upsert",
            diagnosticLog = diagnosticLog
        ) {
            val response = client.post("$baseUrl/rest/v1/user_e2ee_keys?on_conflict=user_id") {
                contentType(ContentType.Application.Json)
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
                header("Prefer", "resolution=merge-duplicates,return=minimal")
                setBody(listOf(key))
            }
            if (
                response.status !in listOf(
                    HttpStatusCode.OK,
                    HttpStatusCode.Created,
                    HttpStatusCode.NoContent
                )
            ) {
                throw IllegalStateException("E2EE 키 저장 실패: ${response.bodyAsText()}")
            }
        }
    }

    suspend fun getUserE2eeKey(accessToken: String, userId: String): UserE2eeKeyRemoteDto? =
        retryTransientCloudCall(
            operation = "e2ee_state_read",
            diagnosticLog = diagnosticLog
        ) {
            val endpoint = "$baseUrl/rest/v1/user_e2ee_keys?user_id=eq.$userId&limit=1"
            val response = client.get(endpoint) {
                contentType(ContentType.Application.Json)
                header("apikey", anonKey)
                header(HttpHeaders.Authorization, "Bearer $accessToken")
            }
            if (response.status != HttpStatusCode.OK) {
                throw IllegalStateException("E2EE 키 조회 실패: ${response.bodyAsText()}")
            }
            response.body<List<UserE2eeKeyRemoteDto>>().firstOrNull()
        }

    private suspend fun deleteOwnRows(
        tableName: String,
        accessToken: String,
        userId: String,
        failureMessage: String
    ) {
        val response = client.delete("$baseUrl/rest/v1/$tableName?user_id=eq.$userId") {
            contentType(ContentType.Application.Json)
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $accessToken")
            header("Prefer", "return=minimal")
        }
        if (response.status !in listOf(HttpStatusCode.OK, HttpStatusCode.NoContent)) {
            throw IllegalStateException("$failureMessage: ${response.bodyAsText()}")
        }
    }

    private fun authUrl(path: String, redirectUri: String): String =
        "$baseUrl/auth/v1/$path?redirect_to=${redirectUri.encodeURLParameter()}"
}

private fun createSupabaseHttpClient(): HttpClient = HttpClient(OkHttp) {
    install(HttpTimeout) {
        requestTimeoutMillis = REQUEST_TIMEOUT_MS
        connectTimeoutMillis = CONNECT_TIMEOUT_MS
        socketTimeoutMillis = SOCKET_TIMEOUT_MS
    }
    install(ContentNegotiation) {
        json(SupabaseJson)
    }
}

private const val REQUEST_TIMEOUT_MS = 20_000L
private const val CONNECT_TIMEOUT_MS = 8_000L
private const val SOCKET_TIMEOUT_MS = 15_000L

private suspend fun io.ktor.client.statement.HttpResponse.toAuthException(): SupabaseAuthException {
    val error = runCatching {
        SupabaseJson.decodeFromString<AuthErrorDto>(bodyAsText())
    }.getOrNull()
    return SupabaseAuthException(
        statusCode = status.value,
        errorCode = error?.code ?: error?.errorCode
    )
}

@OptIn(ExperimentalSerializationApi::class)
internal val SupabaseJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = true
    encodeDefaults = true
}
