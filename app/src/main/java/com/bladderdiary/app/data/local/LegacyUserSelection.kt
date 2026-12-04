package com.bladderdiary.app.data.local

/** 1.0.x DB에 기록을 가진 예전 계정 하나와 그 계정의 가장 최근 수정 시각이다. */
internal data class LegacyUserCandidate(val userId: String, val latestUpdatedAtEpochMs: Long)

/**
 * 1.0.x에서 업데이트할 때 남길 예전 계정 식별자를 고른다.
 *
 * - 기록을 가진 계정이 없으면 세션 저장소의 마지막 계정을 쓴다. PIN과 백업 설정을 옮기기 위해서다.
 * - 기록을 가진 계정이 하나면 그 계정을 쓴다.
 * - 여러 개면 세션 저장소의 마지막 계정을 쓴다. 그 계정에 기록이 없으면 기록을 잃지 않도록
 *   가장 최근에 수정된 기록의 계정을 쓴다.
 *
 * @return 남길 계정 식별자다. 기록도 세션도 없으면 `null`이다.
 */
internal fun selectLegacyUserId(
    sessionUserId: String?,
    candidates: List<LegacyUserCandidate>
): String? {
    val session = sessionUserId?.takeIf { it.isNotBlank() }
    return when {
        candidates.isEmpty() -> session

        candidates.size == 1 -> candidates.single().userId

        session != null && candidates.any { it.userId == session } -> session

        else -> candidates.maxWith(
            compareBy<LegacyUserCandidate> { it.latestUpdatedAtEpochMs }.thenBy { it.userId }
        ).userId
    }
}
