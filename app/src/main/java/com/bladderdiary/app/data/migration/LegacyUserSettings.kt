package com.bladderdiary.app.data.migration

/** 1.0.x에서 계정별로 저장한 설정을 공통 키로 옮길 수 있는 저장소다. */
interface LegacyUserSettings {
    /**
     * [legacyUserId] 계정의 값을 공통 키로 옮기고, 계정별로 남은 값은 모두 지운다.
     * 두 번 실행해도 결과가 같아야 한다.
     */
    suspend fun adoptLegacyUser(legacyUserId: String)
}
