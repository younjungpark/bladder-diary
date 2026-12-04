# RELIABILITY

이 문서는 안정성과 검증 관련 상위 진입 문서다.
`docs/` 루트에서는 빠른 라우팅만 제공하고, 테스트 상세 기준은 `testing/` 아래에서 관리한다.

## 안정성 관점의 핵심 영역

- 기기 안의 Room DB에만 저장하는 로컬 전용 기록
- 1.0.x에서 업데이트할 때 한 번 실행하는 데이터 이관과 앱 시작 준비 게이트
- WorkManager 기반 Google Drive 자동 백업과 암호화 백업/복원 엔진
- 날짜 경계와 기기 로컬 타임존 처리
- 백업 병합 복원 흐름
- PDF 내보내기와 공유 파일 생성
- 기본 단위 테스트와 수동 smoke 검증

## 테스트/검증 문서 빠른 진입

1. `testing/README.md`
2. `SMOKE_TEST.md`
3. `TEST_COVERAGE.md`
4. `testing/test-catalog-guide.md`
5. `design-docs/google-drive-backup-restore.md`
6. `../README.md`

## 현재 저장소 안의 관련 코드

- `app/src/main/java/com/bladderdiary/app/core/AppGraph.kt`
- `app/src/main/java/com/bladderdiary/app/data/local/`
- `app/src/main/java/com/bladderdiary/app/data/migration/`
- `app/src/main/java/com/bladderdiary/app/data/backup/`
- `app/src/main/java/com/bladderdiary/app/data/drive/`
- `app/src/main/java/com/bladderdiary/app/data/repository/VoidingRepositoryImpl.kt`
- `app/src/main/java/com/bladderdiary/app/worker/`
- `app/src/main/java/com/bladderdiary/app/export/`
- `app/src/main/java/com/bladderdiary/app/presentation/main/`
- `app/src/test/java/com/bladderdiary/app/`

## 갱신 포인트

- 1.0.x 이관 규칙이나 앱 시작 준비 흐름이 바뀌면 `design-docs/data-model-er.md`와 이 문서를 함께 갱신한다.
- Google Drive 백업/복원 정책이 바뀌면 `design-docs/google-drive-backup-restore.md`와 이 문서를 함께 갱신한다.
- smoke 실행 기준이 바뀌면 `testing/smoke-tests.md`와 `SMOKE_TEST.md`를 함께 갱신한다.
- 테스트 전략이나 coverage 기준이 바뀌면 `testing/coverage.md`와 `TEST_COVERAGE.md`를 함께 갱신한다.
- 날짜 계산, 타임존 기준, PDF 범위 계산이 바뀌면 설계 문서와 제품 문서를 함께 점검한다.

## Google Drive 백업 안정성 메모

- Google Drive 백업은 최신 스냅샷 1개를 생성/업로드/다운로드하는 엔진이다.
- 자동 백업은 `google_drive_backup_work` unique WorkManager 작업으로 예약한다. 기록 추가, 수정, 삭제 후 약 30분 지연으로 다시 예약해 짧은 연속 변경을 하나의 백업으로 합친다.
- 복원은 먼저 백업 비밀번호 복호화와 payload validation을 끝낸 뒤 Room transaction 안에서 반영한다.
- 병합 복원은 같은 `localId`에서 `updatedAtEpochMs`가 더 최신인 백업 기록만 반영하고, 더 최신인 로컬 기록은 유지한다. 방금 삭제한 기록처럼 로컬 tombstone이 백업 기록보다 최신이면 병합에서는 되살리지 않으므로, 백업 시점으로 되돌리는 복구 테스트에는 `백업으로 교체`를 사용한다.
- 교체 복원은 기기의 로컬 기록을 백업 스냅샷으로 바꾼다.
- 복원을 확정하면 기기에 저장된 백업 키와 백업 키 식별자를 복원한 백업의 값으로 바꾼다. 그래서 다음 자동 백업도 같은 백업 비밀번호로 풀린다.
- 수동 `.bdbackup` 내보내기/가져오기는 Drive가 없거나 권한을 거부한 환경에서 같은 envelope와 같은 복원 정책을 사용하는 fallback이다.

## Google Play 시작 오류 진단 메모

- 앱 시작 시 Google Play 활성화/최신 버전 오류가 다시 보이면 `BladderDiaryStartup`, `DriveAuthorization`, `BackupWorker`, `BackupRepository` 태그를 우선 확인한다.
- 앱은 시작, Google Drive 권한 클라이언트 생성/요청, 자동 백업 흐름의 breadcrumb를 내부 진단 로그 파일에도 남긴다. PC 연결 없이 재현된 경우 앱이 다시 열릴 때 설정 메뉴의 `진단 로그 내보내기`로 파일을 저장해 대조한다.
- 진단 로그에는 건강 기록 본문, 백업 비밀번호, Google access token 같은 민감값을 기록하지 않는다.
- `BladderDiaryStartup` 로그가 전혀 남지 않았다면 앱 프로세스가 뜨기 전에 Google Play 또는 설치 출처 검증 레이어에서 막힌 것으로 본다.
- Google Play 오류 다이얼로그가 앱 프로세스 시작 전에 표시되면 앱이 해당 순간의 새 진단 로그를 쓸 수 없다. 이 경우 마지막 정상 시작 이후 `BladderDiaryStartup` 항목이 추가되지 않은 점과 오류 화면 스크린샷, Android 버그 리포트를 함께 증거로 본다.
- `DriveAuthorization` 로그가 앱 시작 직후가 아니라 백업/복원 사용자 동작 또는 자동 백업 worker 뒤에만 남아야 정상이다.
- 재현 시 아래 명령으로 전체 로그를 저장한 뒤 관련 태그를 대조한다.

```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" logcat -c
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" logcat -v time > bladder-diary-google-play-startup.log
```

## 앱 시작 준비와 1.0.x 이관

- `AppGraph`는 백그라운드에서 DB를 먼저 열어 Room 8 → 9 마이그레이션을 실행한다. 마이그레이션은 남길 예전 계정 하나의 기록만 새 테이블로 옮기고, 고른 계정 식별자를 `legacy_migration` 테이블에 남긴다.
- 남길 계정 고르기: 기록이 있는 계정이 하나면 그 계정, 여럿이면 세션에 남은 마지막 계정(후보에 없으면 가장 최근에 고친 계정), 기록이 없으면 세션 계정이다.
- 이어서 `LegacyDataMigrator`가 PIN, 백업 설정, 백업 키, 기록 입력 기본값을 공통 키로 옮기고, 세션·E2EE 키·동기화 설정 같은 예전 저장소를 지운다. 다 끝난 뒤에만 `legacy_migration` 행을 지우므로, 중간에 실패하면 다음 실행 때 다시 시도한다. 각 이관 단계는 두 번 실행해도 결과가 같다.
- 준비가 끝나기 전(`AppStartupState.Preparing`)에는 스플래시 화면을 유지하고 화면과 ViewModel을 만들지 않는다. PIN을 읽기 전에 이관이 끝나야 PIN 잠금을 건너뛰지 않기 때문이다. `BackupWorker`도 준비가 끝날 때까지 기다린다.
- 준비에 실패하면 `BladderDiaryStartup` 태그로 진단 로그를 남기고 다시 실행하라는 화면을 보여 준다.
