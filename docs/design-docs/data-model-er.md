# Data Model ER

## 목적

로컬 Room DB(버전 9)의 테이블 구조를 보여준다. 1.1.0부터 원격 DB는 없다.

## 테이블

- 로컬 Room DB
  - `voiding_events`: 배뇨 기록
  - `legacy_migration`: 1.0.x에서 업데이트할 때만 잠시 쓰는 이관 상태(행 0개 또는 1개)

```mermaid
erDiagram
    VOIDING_EVENTS {
        string local_id PK
        long voided_at_epoch_ms
        string local_date
        boolean is_deleted
        long updated_at_epoch_ms
        string memo
        int volume_ml
        int urgency
        boolean has_incontinence
        boolean is_nocturia
    }

    LEGACY_MIGRATION {
        int id PK
        string legacy_user_id
    }
```

## 메모

- `local_date`는 기기 로컬 타임존 기준 날짜(`yyyy-MM-dd`)다.
- `is_deleted`와 `updated_at_epoch_ms`는 삭제 표시(tombstone)와 수정 시각이다. 동기화가 없어졌어도 백업 병합 복원에서 "더 최신인 쪽을 남긴다" 규칙에 쓰므로 유지한다.
- `legacy_migration`은 설정 이관(PIN, 백업 설정, 백업 키)이 끝나면 비운다. 중간에 실패하면 남아 있어 다음 실행 때 다시 시도한다.

## 버전 8(1.0.x)에서 바뀐 점

- `voiding_events`에서 `user_id`, `sync_state`, `memo_ciphertext`, `memo_encryption`, `record_ciphertext`, `record_encryption`을 지웠다. 1.0.x도 기기에는 복호화한 값을 평문 컬럼에 두었으므로, 평문 컬럼만 옮기면 된다.
- `sync_queue` 테이블을 지웠다.
- 8 → 9 마이그레이션(`LegacyAccountMigration`)은 남길 예전 계정 하나의 기록만 새 테이블로 복사한다. 계정 고르는 규칙은 `../RELIABILITY.md`의 "앱 시작 준비와 1.0.x 이관"을 본다.

## 관련 코드

- `app/src/main/java/com/bladderdiary/app/data/local/AppDatabase.kt`
- `app/src/main/java/com/bladderdiary/app/data/local/VoidingEventEntity.kt`
- `app/src/main/java/com/bladderdiary/app/data/local/LegacyMigrationEntity.kt`
- `app/src/main/java/com/bladderdiary/app/data/local/LegacyAccountMigration.kt`
- `app/src/main/java/com/bladderdiary/app/data/local/LegacyUserSelection.kt`
- `app/src/androidTest/java/com/bladderdiary/app/data/local/LegacyAccountMigrationTest.kt`
