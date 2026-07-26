package com.bladderdiary.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.bladderdiary.app.presentation.navigation.AppNavGraph
import com.bladderdiary.app.ui.theme.BladderDiaryTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        emitAuthCallbackIfNeeded(intent)

        setContent {
            BladderDiaryTheme {
                AppNavGraph()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        emitAuthCallbackIfNeeded(intent)
    }

    override fun onResume() {
        super.onResume()
        if (authReturnTracker.onResumed()) {
            authBrowserClosedChannel.trySend(Unit)
        }
    }

    override fun onStop() {
        authReturnTracker.onStopped(isChangingConfigurations)
        super.onStop()
    }

    private fun emitAuthCallbackIfNeeded(intent: Intent?) {
        val data = intent?.data ?: return
        if (!data.isCustomSchemeAuthCallback()) return
        val callback = data.toString()
        if (isDuplicateCallback(callback)) return
        authReturnTracker.onAuthCallbackReceived()
        authCallbackChannel.trySend(callback)
    }

    companion object {
        private val authReturnTracker = AuthReturnTracker()
        private val authCallbackChannel: Channel<String> = Channel(Channel.BUFFERED)
        val authCallbackFlow: Flow<String> = authCallbackChannel.receiveAsFlow()
        private val authBrowserClosedChannel: Channel<Unit> = Channel(Channel.BUFFERED)
        val authBrowserClosedFlow: Flow<Unit> = authBrowserClosedChannel.receiveAsFlow()
        private const val AUTH_CALLBACK_DEDUPE_WINDOW_MS = 2_500L
        private var lastCallbackHash: Int? = null
        private var lastCallbackHandledAtMs: Long = 0L

        @Synchronized
        private fun isDuplicateCallback(url: String): Boolean {
            val now = System.currentTimeMillis()
            val callbackHash = url.hashCode()
            val isDuplicate = lastCallbackHash == callbackHash &&
                (now - lastCallbackHandledAtMs) <= AUTH_CALLBACK_DEDUPE_WINDOW_MS
            lastCallbackHash = callbackHash
            lastCallbackHandledAtMs = now
            return isDuplicate
        }
    }
}

internal class AuthReturnTracker {
    private var wasStopped = false
    private var receivedAuthCallback = false

    fun onStopped(isChangingConfigurations: Boolean) {
        if (isChangingConfigurations) return
        wasStopped = true
        receivedAuthCallback = false
    }

    fun onAuthCallbackReceived() {
        receivedAuthCallback = true
    }

    fun onResumed(): Boolean {
        val returnedWithoutCallback = wasStopped && !receivedAuthCallback
        wasStopped = false
        receivedAuthCallback = false
        return returnedWithoutCallback
    }
}

private fun android.net.Uri.isCustomSchemeAuthCallback(): Boolean =
    scheme.equals("bladderdiary", ignoreCase = true) &&
        host.equals("auth", ignoreCase = true) &&
        normalizedPathStartsWith("/callback")

private fun android.net.Uri.normalizedPathStartsWith(prefix: String): Boolean {
    val normalizedPath = (path ?: "").lowercase()
    val normalizedPrefix = prefix.lowercase()
    return normalizedPath.startsWith(normalizedPrefix)
}
