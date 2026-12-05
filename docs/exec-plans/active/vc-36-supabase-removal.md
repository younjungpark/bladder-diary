# VC-36 Supabase 연동 제거 및 로컬 전용 앱 전환

## 빠른 요약

Supabase 로그인·동기화·E2EE·회원탈퇴를 모두 없애고, 계정이 없는 로컬 전용 앱(1.1.0, versionCode 24)으로 바꾼다. 업데이트 후 첫 실행 때 기존 기록, PIN, 백업 설정을 그대로 옮기고, 예전 백업 파일도 계속 복원할 수 있게 한다. 결정 근거는 `docs/adr/0001-계정과-서버-없는-로컬-전용-앱.md`, 용어는 `GLOSSARY.md`를 따른다.

## 배경

- 로그인 수단(Google, Kakao, 이메일)이 모두 Supabase Auth를 거친다. Drive 백업 권한은 별도의 `AuthorizationClient`를 쓰므로 Supabase와 상관없다.
- 기록(`voiding_events.user_id`), PIN(`PinStore`), 백업 설정, 자동 백업 키, 기록 입력 기본값, 동기화 설정이 모두 `userId`별로 저장되어 있다.
- 로그아웃은 세션만 지우고 로컬 DB는 그대로 둔다. 그래서 한 기기에 여러 `userId`의 기록이 섞여 있을 수 있다.
- 로컬 DB에는 기록이 항상 평문으로 있다. 동기화로 받아올 때 E2EE 잠금이 풀리지 않은 암호문 기록은 로컬에 넣지 않았다.
- 백업 v1(`BackupPlainPayloadV1`)에는 `userId`가 들어 있고, `BackupPayloadValidator`가 복원할 때 현재 계정과 같은지 검사한다.
- 백업 v1 암호화는 `userId`에 묶여 있다. `BackupCrypto`의 DEK 래핑 AAD(`...|dek-wrap|1|userId`)와 payload AAD(`...|payload|1|userId|payloadId|createdAt`)에 `userId`가 들어간다. 그런데 `BackupEnvelopeV1` 평문 헤더에는 `userId`가 없다. 그래서 원래 `userId`를 모르면 비밀번호가 맞아도 v1 백업을 풀 수 없다. 저장된 백업 키(`AndroidBackupDekStore`의 `passwordEnvelope`)도 같은 AAD로 래핑되어 있다.
- `BackupCrypto`는 `MemoCrypto`의 PBKDF2 기본값(`DEFAULT_PBKDF2_ITERATIONS`, `DEFAULT_PBKDF2_KEY_LENGTH_BITS`)을 쓴다.
- 백업 병합 복원은 `isDeleted`와 `updatedAtEpochMs`로 어느 쪽이 최신인지 판단한다.

## 목표

- 앱 코드, 테스트, 빌드 설정, 매니페스트에서 Supabase 참조를 모두 없앤다.
- 앱 시작 흐름을 "(최초 1회 안내) → PIN 잠금(설정한 경우) → 메인"으로 바꾼다.
- 업데이트할 때 기록과 설정을 잃지 않는다.
- 기존 v1 백업과 새 v2 백업 모두 복원할 수 있다.

## 비목표

- 기기 간 동기화를 다른 방식으로 다시 만들지 않는다.
- Drive에 있는 백업 파일을 앱에서 지우는 기능은 만들지 않는다.
- 외부 서비스(Play Console, Google Cloud, Kakao, Supabase)는 코드 작업에서 건드리지 않는다. `vc-36-supabase-removal-external-cleanup.md`를 따로 따른다.

## 결정 로그

| 번호 | 결정 |
| --- | --- |
| Q1 | 계정 개념을 없앤다. 로그인 화면, 이메일 가입·재설정, OAuth 딥링크, 세션 저장소를 지운다. |
| Q2 | E2EE 비밀문구 기능을 지운다. |
| Q3 | 1.1.0(versionCode 24) 한 번의 릴리스로 전환한다. |
| Q4 | 저장소의 `supabase/` 폴더와 `SUPABASE_*` 설정값을 지운다. 서버 프로젝트는 배포와 확인이 끝난 뒤 사용자가 직접 지운다. |
| Q5 | 업데이트 후 첫 실행 때 이관할 `userId`를 고른다. 하나뿐이면 그것을 쓴다. 여러 개면 세션 저장소에 남은 마지막 `userId`를 쓴다. 세션이 없으면 가장 최근에 수정된 기록의 `userId`를 쓴다. 나머지 `userId`의 기록은 지운다. |
| Q6 | `sync_queue` 테이블과 `user_id`, `sync_state`, `memo_ciphertext`, `memo_encryption`, `record_ciphertext`, `record_encryption` 컬럼을 지운다. `is_deleted`와 `updated_at_epoch_ms`는 남긴다. |
| Q7 | Q5에서 고른 `userId`의 PIN, 백업 설정, 자동 백업 키(backup DEK), 기록 입력 기본값을 공통 키로 옮긴다. |
| Q8 | 백업 v2에서는 `userId`를 뺀다. 복원 때 계정 검사를 없애고 v1도 읽는다. v1은 백업 키 식별자가 같은 기기에서만 풀린다(Q18). |
| Q9 | 회원탈퇴를 "앱 데이터 초기화"로 바꾼다. 로컬 정리만 하고, Drive 백업 파일이 남는다는 안내는 유지한다. |
| Q10 | 민감정보 안내를 "최초 실행 1회 안내"로 바꾼다. 안내 버전이 바뀌면 다시 보여 주고, 설정에서 다시 열 수 있다. |
| Q11 | 용어를 `GLOSSARY.md` 기준으로 맞춘다. 계정, 로그인, 동기화, 회원탈퇴, 클라우드 기록은 화면 문구에서 쓰지 않는다. |
| Q12 | 업데이트 전 안전 백업, 업데이트 후 확인, Supabase 프로젝트 삭제 순서를 외부 정리 런북에 둔다. |
| Q13 | 문서 정리 범위는 아래 7단계에 적는다. |
| Q14 | 외부 서비스 정리는 별도 런북(`vc-36-supabase-removal-external-cleanup.md`)으로 만든다. Supabase 프로젝트 삭제는 사용자가 직접 한다. |
| Q15 | 마이그레이션, 설정 이관, v1/v2 백업 테스트를 먼저 쓰고 구현한다(TDD). Supabase와 로그인 관련 테스트는 지운다. |
| Q16 | Linear VC-36과 이 문서로 작업을 관리한다. |
| Q17 | ADR 0001로 결정을 남긴다. |
| Q18 | (VC-35 비교) Q5에서 고른 `userId`를 **백업 키 식별자**로 남긴다. 백업 키 식별자는 기기에 하나 두지 않고 저장된 백업 키(DEK, `passwordEnvelope`)와 함께 보관한다. 새로 설치한 기기는 무작위 값을 만든다. v2 백업 헤더에 평문으로 적고 AAD에 쓴다. v1 백업은 저장된 백업 키 식별자로 푼다. |
| Q19 | (VC-35 비교) 복원하면 저장된 백업 키를 복원한 백업의 DEK, `passwordEnvelope`, 백업 키 식별자로 바꾼다. 이후 백업 비밀번호는 복원한 백업의 비밀번호다. 다시 래핑하는 단계는 두지 않는다. |
| Q20 | (VC-35 비교) 업데이트 후 첫 실행 때 Drive 자동 백업을 켠 사용자는 v2로 1회 다시 백업한다. 백업 파일 사용자에게는 앱 안과 출시 노트에서 새 백업 파일을 만들라고 안내한다. |
| Q21 | (VC-35 비교) 앱 데이터 초기화는 Drive 권한 연결도 해제한다. Drive 백업 파일은 지우지 않는다(비목표 유지). |
| Q22 | (VC-35 비교) `bladderdiary-web` 배포 중단·아카이브와, Supabase 삭제 전 개인정보처리방침에 서버 데이터 파기를 알리는 일을 외부 정리 런북에 넣는다. |
| Q23 | VC-35는 VC-36의 중복으로 닫는다. |
| Q24 | (구현 중 결정) `PIN 분실`은 PIN만 지우지 않고, 확인 후 앱 데이터 초기화로 처리한다. 1.0.x에서는 PIN 재설정이 로그아웃을 함께 해서 다시 로그인해야 했지만, 계정이 없으면 PIN만 지우는 것이 곧 잠금 우회다. 백업이 있으면 초기화 후 백업 비밀번호로 복원한다. `LockRepository.resetForForgotPin`은 지웠다. |
| Q25 | (구현 중 결정) Q5의 계정 고르기를 다듬었다. 후보(기록이 있는 계정)가 하나면 그 계정이다. 여럿이면 세션 계정이 후보 안에 있을 때만 세션 계정이고, 아니면 가장 최근에 고친 계정이다(기록을 덜 잃는 쪽). 후보가 없으면 세션 계정이다(설정만 옮김). |
| Q26 | (구현 중 결정) "DB를 열기 전 이관 단계" 대신, Room 8 → 9 마이그레이션 안에서 세션 계정을 읽어 기록을 옮기고 고른 계정을 `legacy_migration` 테이블에 남긴다. 그 뒤 `LegacyDataMigrator`가 설정을 옮기고 행을 지운다. 기록과 계정 선택이 한 트랜잭션에 묶이고, 설정 이관이 실패하면 다음 실행 때 다시 시도한다. 이관이 끝나기 전에는 스플래시를 유지하고 화면을 만들지 않는다(`AppStartupState`). PIN이 옮겨지기 전에 "PIN 없음"으로 보여 잠금을 건너뛰지 않게 하려는 것이다. |
| Q28 | (리뷰 후 결정) v1 백업을 풀 예전 백업 키 식별자는 저장된 백업 키와 별도로 `legacy_backup_key_id`에 둔다. Q19로 백업 키를 다른 기기 백업의 값으로 바꿔도, 앱 데이터 초기화(PIN 분실 포함)를 해도 지우지 않는다. 그래야 이 기기에서 만든 v1 백업 파일을 계속 복원할 수 있다. 기록 내용은 담지 않는 값이다. |
| Q29 | (리뷰 후 결정) 시작 순서는 "처음 실행 안내 → PIN 잠금 → 메인"이다. 저장된 PIN 상태를 읽기 전에는 화면을 그리지 않는다. 새 백업 안내는 잠금을 푼 뒤 보여 준다. v1 백업은 AES-GCM 특성상 비밀번호가 틀린 경우와 다른 기기 백업인 경우를 구분할 수 없어, 이 기기에 예전 식별자가 있을 때는 두 가능성을 함께 안내한다. |
| Q27 | (구현 중 결정) Q21의 Drive 권한 해제에 `AuthorizationClient.revokeAccess`를 쓰려고 `play-services-auth`를 21.2.0에서 21.4.0으로 올렸다. 해제할 계정은 조용한 권한 요청 결과에서 얻으며, 실패해도 초기화는 계속한다. |

## 작업 단계

1. **이관 테스트 먼저 작성**
   - Room 마이그레이션 테스트: `userId` 하나 / 여러 개(세션 있음) / 여러 개(세션 없음) 세 경우를 확인한다. 삭제 표시와 수정 시각이 그대로 유지되는지도 본다.
   - PIN, 백업 설정, backup DEK, 기록 입력 기본값이 공통 키로 옮겨지는지 확인한다.
   - 백업 키 식별자가 이관한 `userId`로 저장되는지, 새 설치에서는 무작위 값이 만들어지는지 확인한다.
   - v1 백업 복원: 백업 키 식별자가 같으면 복원되고, 다르면 "이 기기에서는 복원할 수 없는 예전 백업" 오류가 나는지 확인한다.
   - 이관한 저장 백업 키로 비밀번호 없이 만든 v2 백업을, 빈 기기(다른 백업 키 식별자)에서 비밀번호로 복원할 수 있는지 확인한다.
   - 복원 후 저장된 백업 키와 백업 키 식별자가 복원한 백업의 값으로 바뀌는지 확인한다.
   - 스키마 내보내기(`exportSchema`)가 꺼져 있으면, 마이그레이션 테스트 방식을 먼저 정한다.
2. **이관 구현**
   - 앱 시작 때 DB를 열기 전에 실행하는 1회성 이관 단계를 둔다. 세션 저장소에서 마지막 `userId`를 읽어 대상 `userId`를 고르고, Room 마이그레이션과 DataStore·Keystore 설정 이관에 넘긴다. 대상 `userId`는 백업 키 식별자로 저장된 백업 키 옆에 남긴다. 이관이 끝나면 세션 저장소와 E2EE 로컬 키를 지운다.
   - 자동 백업을 켠 사용자는 이관 직후 v2 Drive 백업을 1회 예약한다(Q20).
   - Room 마이그레이션은 새 테이블을 만들고 대상 `userId`의 행만 복사한 뒤, 예전 테이블과 `sync_queue`를 지운다.
3. **백업 v2**
   - `BackupPlainPayloadV2`에는 `userId`가 없다. 내보내기는 v2만 만든다.
   - v2 봉투 평문 헤더에 백업 키 식별자를 넣는다. payload AAD는 v2 형식에 백업 키 식별자를 쓴다.
   - DEK 래핑 AAD는 v1 문자열(`...|dek-wrap|1|<백업 키 식별자>`)을 그대로 쓴다. 버전 숫자를 바꾸면 이관한 `passwordEnvelope`을 다시 쓸 수 없다.
   - 복원은 v1과 v2를 모두 읽고, 계정 검사를 지운다. v1은 저장된 백업 키 식별자로, v2는 헤더의 값으로 푼다. v1을 풀지 못하면 비밀번호 오류와 구분되는 안내를 보여 준다.
   - 복원을 확정하면 저장된 백업 키와 백업 키 식별자를 복원한 백업의 값으로 바꾼다(Q19).
   - `BackupRestorePlanner`에서 `userId`와 sync queue 정리 코드를 지운다.
4. **인증·세션 제거**
   - `AuthRepository`, `AuthRepositoryImpl`, `SupabaseAuthClient`, `SessionStore`, `AuthScreen`, `AuthViewModel`, 인증 오류 문구, 딥링크 처리 코드를 지운다.
   - `AppNavGraph`의 시작 흐름을 "안내 → PIN → 메인"으로 바꾼다.
   - `LockRepository`, `BackupRepository`가 세션 대신 공통 키를 쓰게 한다.
5. **동기화·E2EE 제거**
   - `SupabaseApi`, 원격 DTO, `SyncWorker`, `SyncScheduler`, `SyncEventsUseCase`, `CloudSyncPreferenceStore`, `CloudNetworkRecovery`, `E2eeRepository`, E2EE 화면, `E2eeLocalKeyStore`, `MemoCrypto`의 기록 암호화 경로를 지운다. `BackupCrypto`가 쓰는 PBKDF2 기본값은 백업 쪽으로 옮긴다.
   - `VoidingRepositoryImpl`을 로컬 전용으로 줄이고, 메인 화면의 동기화 상태 표시를 지운다.
   - 자동 백업은 기록 변경 후 약 30분 뒤 예약하는 지금 방식을 유지한다.
6. **초기화와 안내 화면**
   - 회원탈퇴를 "앱 데이터 초기화"로 바꾼다. 초기화할 때 Drive 권한 연결도 해제한다(Q21).
   - 업데이트 후 백업 파일 사용자에게 새 백업 파일을 만들라는 1회 안내를 보여 주고, 출시 노트에도 적는다(Q20).
   - `SensitiveCloudNotice`와 `CloudDataNoticeStore`를 "최초 실행 1회 안내"로 바꾸고 안내 버전을 올린다.
7. **빌드·저장소·문서 정리**
   - `app/build.gradle.kts`의 `SUPABASE_*` 설정값, `AndroidManifest.xml`의 `bladderdiary://auth/callback` 딥링크, `local.properties.example`의 Supabase 키를 지운다. 인터넷 권한과 Ktor는 Drive 때문에 남긴다.
   - `supabase/` 폴더를 지운다.
   - 지울 문서: `docs/product-specs/oauth-configuration.md`, `docs/product-specs/sync-behavior.md`, `docs/design-docs/offline-sync-flow.md`, `docs/testing/email-auth-qa.md`
   - `docs/exec-plans/active/bla-19-email-auth.md`에 "Supabase 제거로 폐기"라고 적고 `completed/`로 옮긴다(VC-19는 이미 Done).
   - 고칠 문서: `README.md`, `PRIVACY_POLICY.md`, `MEDICAL_DISCLAIMER.md`, `AGENTS.md`(`supabase/` 탐색 제외 규칙 삭제), `docs/README.md`, `docs/SECURITY.md`, `docs/RELIABILITY.md`, `docs/DESIGN.md`, `docs/PLANS.md`, `docs/CODING_RULES.md`, `docs/design-docs/`(데이터 구조도, 보안·잠금 흐름, 백업, 목차), `docs/product-specs/`(설정 항목, 목차), `docs/testing/`(스모크 테스트, Android 16 QA, 백업 QA)
8. **버전**
   - `versionCode 24`, `versionName "1.1.0"`으로 올린다.

## 검증 방법

- `.\gradlew.bat spotlessCheck`
- `.\gradlew.bat :app:testDebugUnitTest`
- `.\gradlew.bat :app:assembleDebug`
- `git grep -i supabase`의 결과가 ADR, 계획 문서, 외부 정리 런북, 개인정보처리방침의 서버 데이터 파기 안내, "1.0.x 기록"이라고 표시한 문서 절에만 있어야 한다.
- 에뮬레이터에서 1.0.8을 설치하고 로그인한 뒤 기록과 PIN을 만든다. 그다음 새 빌드로 덮어 설치해서 기록 수, PIN 잠금, 자동 백업 상태가 유지되는지 확인한다.
- 1.0.8에서 만든 `.bdbackup` 파일을 덮어 설치한 앱에서 복원해 본다. 새로 설치한 앱에서는 v1 백업이 안내와 함께 거부되는지 확인한다.
- 덮어 설치한 앱이 다시 만든 v2 Drive 백업을 다른 에뮬레이터의 새 설치 앱에서 복원해 본다.

## 검증 결과 (2026-12-05)

환경: Nexus_7 AVD와 Nexus_10 AVD(둘 다 Android 15). APK는 디버그 빌드다. 1.0.8은 커밋 `1abf9e0`, 1.1.0은 `main` `6e510d9`에서 빌드했고, 두 APK 모두 같은 디버그 키로 서명했다. 에뮬레이터 시간대는 GMT다.

| 확인 항목 | 결과 | 근거 |
| --- | --- | --- |
| 동기화를 켠 1.0.8 사용자가 1.1.0으로 덮어 설치 | 통과 | 기록 3건(암호문 포함, `SYNCED`)이 유지됐다. 메모와 배뇨량도 그대로다. PIN, 자동 백업 설정은 계정별 키에서 공통 키로 옮겨졌다. 세션, E2EE 키, 동기화 설정 저장소, `sync_queue`, 암호문 컬럼은 지워졌다. 첫 실행 순서는 처음 실행 안내 → PIN 잠금 → 새 백업 안내 → 메인이었고, 1.0.8 PIN으로 잠금이 풀렸다. 수동 Drive 백업도 성공했다. |
| 로컬만 사용한 1.0.8 사용자가 1.1.0으로 덮어 설치 | 통과 | 기록 3건의 모든 필드가 업데이트 전과 같았다. 1.0.8이 로컬 전용 상태에서도 쌓아 둔 `sync_queue` 5건은 지워졌다. |
| v2 Drive 백업을 다른 기기의 새 설치 앱에서 복원 | 통과 | Nexus_7의 v2 백업(기록 3건, 앱 1.1.0, DB 9)을 Nexus_10에서 "백업으로 교체"로 복원했다. 복원된 기록의 ID와 모든 필드가 Nexus_7과 같았다. |
| 1.0.8에서 만든 `.bdbackup`(v1)을 업데이트한 앱에서 복원 | 통과 | 기기에 남긴 예전 백업 키로 미리보기(기록 3건)가 열렸고 복원이 끝났다. |
| 같은 v1 파일을 새 설치 앱에서 가져오기 | 통과(거부됨) | `BackupLegacyBackupUnavailableException`으로 거부됐다. 안내 문구: "예전(1.0.x) 버전에서 만든 백업은 그 백업을 만든 기기에서만 복원할 수 있습니다. 예전 기기에서 앱을 업데이트한 뒤 새 백업을 만들어 주세요." |

검증 중에 발견한 점:

- 1.0.8에서 E2EE를 설정하지 않은 계정이 "클라우드 동기화 선택" 대화상자의 "동기화 켜기"를 누르면, 대화상자가 비밀문구 설정 화면 위에 남아 화면을 가린다. 1.1.0에서는 이 화면이 없어졌으므로 고치지 않는다.
- v1 백업 거부 안내가 기본 길이 스낵바로 잠깐만 보여서 끝까지 읽기 어렵다. 후속 이슈 VC-37로 남겼다.

## 후속 작업

- 외부 서비스 정리: `vc-36-supabase-removal-external-cleanup.md`
- `doc/store_release_checklist.md`는 이 작업 트리에서 sparse checkout(skip-worktree)으로 빠져 있다. 릴리스 체크리스트 갱신이 필요하면 해당 파일을 체크아웃한 뒤 런북의 릴리스 절차를 옮겨 적는다.
