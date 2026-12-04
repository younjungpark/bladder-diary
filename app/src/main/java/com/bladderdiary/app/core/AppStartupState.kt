package com.bladderdiary.app.core

/** 앱 시작 때 데이터 준비(1.0.x 이관 포함) 상태다. 준비가 끝나기 전에는 기록과 PIN을 읽지 않는다. */
sealed interface AppStartupState {
    data object Preparing : AppStartupState

    data object Ready : AppStartupState

    data class Failed(val message: String) : AppStartupState
}
