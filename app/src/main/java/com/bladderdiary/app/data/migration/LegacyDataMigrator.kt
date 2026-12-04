package com.bladderdiary.app.data.migration

/**
 * 1.0.x에서 업데이트한 뒤 한 번 실행하는 설정 이관 단계다.
 *
 * Room 마이그레이션이 남긴 예전 계정 식별자로 PIN, 백업 설정, 백업 키, 기록 입력 기본값을 공통 키로
 * 옮긴다. 다 옮긴 뒤에만 식별자를 지우므로, 중간에 실패해도 다음 실행 때 다시 시도한다.
 *
 * @param readLegacyUserId Room 마이그레이션이 남긴 예전 계정 식별자를 읽는다. 없으면 `null`이다.
 * @param clearLegacyUserId 이관이 끝난 뒤 예전 계정 식별자를 지운다.
 * @param settings 계정별 설정을 가진 저장소 목록이다.
 * @param cleanLegacyStorage 세션, E2EE 키, 동기화 설정처럼 더 쓰지 않는 저장소를 지운다.
 * @param onLegacyUserMigrated 이관 직후 한 번 할 일(자동 백업 예약, 새 백업 안내)을 실행한다.
 */
class LegacyDataMigrator(
    private val readLegacyUserId: suspend () -> String?,
    private val clearLegacyUserId: suspend () -> Unit,
    private val settings: List<LegacyUserSettings>,
    private val cleanLegacyStorage: suspend () -> Unit,
    private val onLegacyUserMigrated: suspend () -> Unit
) {
    /** @return 이번 실행에서 예전 계정의 설정을 옮겼으면 `true`다. */
    suspend fun run(): Boolean {
        val legacyUserId = readLegacyUserId()
        if (legacyUserId != null) {
            settings.forEach { store -> store.adoptLegacyUser(legacyUserId) }
        }
        cleanLegacyStorage()
        if (legacyUserId == null) return false
        onLegacyUserMigrated()
        clearLegacyUserId()
        return true
    }
}
