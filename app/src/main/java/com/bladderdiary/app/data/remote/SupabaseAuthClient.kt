package com.bladderdiary.app.data.remote

import com.bladderdiary.app.BuildConfig
import com.bladderdiary.app.data.remote.dto.AuthUserDto
import com.bladderdiary.app.domain.model.AuthCallbackType
import com.bladderdiary.app.domain.model.SocialProvider
import com.bladderdiary.app.domain.model.UserSession
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLBuilder
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class AuthCallbackSession(
    val type: AuthCallbackType,
    val session: UserSession,
    val oauthAttemptId: String?
)

internal data class AuthCallbackParameters(
    val type: AuthCallbackType,
    val accessToken: String,
    val refreshToken: String,
    val oauthAttemptId: String?
)

internal data class AuthCallbackEnvelope(
    val type: AuthCallbackType,
    val oauthAttemptId: String?,
    val errorCode: String?
)

@OptIn(ExperimentalSerializationApi::class)
class SupabaseAuthClient {
    private val baseUrl = BuildConfig.SUPABASE_URL.trimEnd('/')
    private val anonKey = BuildConfig.SUPABASE_ANON_KEY
    val redirectUri: String = BuildConfig.SUPABASE_REDIRECT_URI

    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                }
            )
        }
    }

    fun buildOAuthSignInUrl(provider: SocialProvider, attemptId: String): String =
        URLBuilder("$baseUrl/auth/v1/authorize").apply {
            parameters.append("provider", provider.providerKey)
            parameters.append("redirect_to", buildOAuthRedirectUri(redirectUri, attemptId))
        }.buildString()

    suspend fun createSessionFromCallback(
        callbackUrl: String,
        fallbackProvider: String? = null
    ): AuthCallbackSession {
        val parameters = parseAuthCallback(callbackUrl)
        val user = fetchUser(parameters.accessToken)

        return AuthCallbackSession(
            type = parameters.type,
            oauthAttemptId = parameters.oauthAttemptId,
            session = UserSession(
                userId = user.id,
                accessToken = parameters.accessToken,
                refreshToken = parameters.refreshToken,
                email = user.email,
                provider = resolveProvider(
                    preferredProvider = user.appMetadata?.provider,
                    fallbackProvider = if (parameters.type == AuthCallbackType.OAUTH) {
                        fallbackProvider
                    } else {
                        "email"
                    }
                )
            )
        )
    }

    private suspend fun fetchUser(accessToken: String): AuthUserDto {
        val response = client.get("$baseUrl/auth/v1/user") {
            header("apikey", anonKey)
            header(HttpHeaders.Authorization, "Bearer $accessToken")
        }
        if (response.status != HttpStatusCode.OK) {
            throw SupabaseAuthException(response.status.value, "invalid_or_expired_callback")
        }
        return response.body()
    }
}

internal fun parseAuthCallback(callbackUrl: String): AuthCallbackParameters {
    val envelope = parseAuthCallbackEnvelope(callbackUrl)
    val uri = runCatching { URI(callbackUrl) }
        .getOrElse { throw SupabaseAuthException(400, "invalid_callback") }
    val fragmentMap = uri.rawFragment.toParameterMap()
    val queryMap = uri.rawQuery.toParameterMap()
    if (!envelope.errorCode.isNullOrBlank()) {
        throw SupabaseAuthException(400, envelope.errorCode)
    }
    val accessToken = fragmentMap["access_token"] ?: queryMap["access_token"]
        ?: throw SupabaseAuthException(400, "missing_access_token")
    val refreshToken = fragmentMap["refresh_token"] ?: queryMap["refresh_token"].orEmpty()
    return AuthCallbackParameters(
        type = envelope.type,
        accessToken = accessToken,
        refreshToken = refreshToken,
        oauthAttemptId = envelope.oauthAttemptId
    )
}

internal fun parseAuthCallbackEnvelope(callbackUrl: String): AuthCallbackEnvelope {
    val uri = runCatching { URI(callbackUrl) }
        .getOrElse { throw SupabaseAuthException(400, "invalid_callback") }
    if (!uri.scheme.equals("bladderdiary", ignoreCase = true) ||
        !uri.host.equals("auth", ignoreCase = true) ||
        !uri.path.orEmpty().lowercase().startsWith("/callback")
    ) {
        throw SupabaseAuthException(400, "invalid_callback")
    }

    val fragmentMap = uri.rawFragment.toParameterMap()
    val queryMap = uri.rawQuery.toParameterMap()
    val callbackType = when (val type = fragmentMap["type"] ?: queryMap["type"]) {
        null, "" -> AuthCallbackType.OAUTH
        "signup" -> AuthCallbackType.EMAIL_CONFIRMATION
        "recovery" -> AuthCallbackType.PASSWORD_RECOVERY
        else -> throw SupabaseAuthException(400, "unsupported_callback_type:$type")
    }
    return AuthCallbackEnvelope(
        type = callbackType,
        oauthAttemptId = (
            fragmentMap[OAUTH_ATTEMPT_ID_PARAMETER]
                ?: queryMap[OAUTH_ATTEMPT_ID_PARAMETER]
            )?.trim()?.takeIf { it.isNotEmpty() },
        errorCode = (fragmentMap["error"] ?: queryMap["error"])
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    )
}

internal fun buildOAuthRedirectUri(redirectUri: String, attemptId: String): String =
    URLBuilder(redirectUri).apply {
        parameters.append(OAUTH_ATTEMPT_ID_PARAMETER, attemptId)
    }.buildString()

private const val OAUTH_ATTEMPT_ID_PARAMETER = "oauth_attempt_id"

internal fun resolveProvider(preferredProvider: String?, fallbackProvider: String?): String? {
    val normalizedPreferred = preferredProvider?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    val normalizedFallback = fallbackProvider?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
    return when {
        normalizedPreferred == null -> normalizedFallback

        normalizedPreferred == "email" &&
            normalizedFallback in setOf("google", "kakao") -> normalizedFallback

        else -> normalizedPreferred
    }
}

private fun String?.toParameterMap(): Map<String, String> {
    if (this.isNullOrBlank()) return emptyMap()
    return split("&")
        .mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val idx = part.indexOf('=')
            val key = if (idx >= 0) part.substring(0, idx) else part
            val value = if (idx >= 0) part.substring(idx + 1) else ""
            URLDecoder.decode(key, StandardCharsets.UTF_8.name()) to
                URLDecoder.decode(value, StandardCharsets.UTF_8.name())
        }
        .toMap()
}
