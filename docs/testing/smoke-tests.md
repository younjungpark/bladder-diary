# Smoke Tests

## 목적

이 문서는 기본 CLI 검증과 수동 앱 smoke 절차를 정리한다.

## 사전 조건

- `local.properties`에 `sdk.dir`가 설정되어 있어야 한다.
- Google Drive 백업 smoke를 위해서는 `../product-specs/configuration-reference.md` 기준의 Android OAuth 클라이언트가 등록되어 있어야 한다.

## 기본 CLI smoke

```powershell
.\gradlew.bat spotlessCheck
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
```

## 수동 앱 smoke 체크리스트

1. 새로 설치한 앱이 실행되고 처음 실행 안내가 표시되며, 확인 후 메인 화면으로 진입하는지 확인한다.
2. 1.0.8에서 업데이트한 경우 기록 수가 같고, PIN을 켰다면 첫 화면이 PIN 잠금이며, 새 백업 안내가 1회 표시되는지 확인한다.
3. 설정 메뉴의 개인정보 안내가 다시 열리는지 확인한다.
4. 기록을 추가하고 목록과 일일 집계가 즉시 반영되는지 확인한다.
5. 기록을 수정한 뒤 시간, 절박감, 메모, 배뇨량이 정상 반영되는지 확인한다.
6. 기록 삭제 후 목록과 집계가 정상 갱신되는지 확인한다.
7. 캘린더 화면에서 월간 집계와 날짜 이동이 정상 동작하는지 확인한다.
8. PIN 설정, 잠금 해제, 오입력 잠금이 정상 동작하는지 확인한다.
9. PIN 분실과 메뉴의 앱 데이터 초기화가 확인 후 기록과 PIN을 지우고, Drive 백업으로 다시 복원할 수 있는지 확인한다.
10. 백업 및 복원에서 Google Drive 백업, Google Drive 복원, 자동 백업 토글, `.bdbackup` 파일 내보내기/가져오기가 정상 동작하는지 확인한다.
11. PDF 내보내기에서 기록 존재 / 미존재 케이스가 정상 처리되는지 확인한다.

## 참고

- `app/src/androidTest`에는 Room 마이그레이션, 메인 화면, PDF 생성 instrumentation 테스트가 있다.
- 기기 의존 동작은 수동 smoke를 기준으로 본다.
- Google Drive 백업/복원 상세 QA는 `google-drive-backup-restore-qa.md`에서 관리한다.
