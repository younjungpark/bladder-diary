package com.bladderdiary.app.domain.model

/** 기기 안의 기록, PIN, 백업 설정을 모두 지우는 "앱 데이터 초기화"를 맡는다. */
interface AppDataResetRepository {
    /**
     * 앱 데이터를 초기화한다. Drive 권한 연결은 해제하지만 이미 내보낸 백업은 지우지 않는다.
     */
    suspend fun resetAppData(): Result<Unit>
}
