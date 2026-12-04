package com.bladderdiary.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import com.bladderdiary.app.core.AppGraph
import com.bladderdiary.app.core.AppStartupState
import com.bladderdiary.app.presentation.navigation.AppNavGraph
import com.bladderdiary.app.ui.theme.BladderDiaryTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        // 데이터 준비(1.0.x 이관 포함)가 끝날 때까지 스플래시를 유지해 PIN 화면보다 기록이 먼저 보이지 않게 한다.
        splashScreen.setKeepOnScreenCondition {
            AppGraph.startupState.value is AppStartupState.Preparing
        }
        WindowCompat.setDecorFitsSystemWindows(window, false)

        setContent {
            BladderDiaryTheme {
                AppNavGraph()
            }
        }
    }
}
