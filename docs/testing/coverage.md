# Coverage

## 현재 운영 방향

- 현재 저장소는 JaCoCo 같은 전용 coverage 리포트를 기본 하네스로 두고 있지 않다.
- 대신 변경한 동작에 맞는 단위 테스트와 수동 smoke 검증을 함께 요구한다.
- coverage 숫자보다 변경 위험을 줄이는 테스트 배치에 우선순위를 둔다.

## 현재 테스트가 다루는 영역

- `data/repository/`
  PIN 잠금 동작, 기본 절박감 계산
- `data/local/`
  1.0.x 이관 때 남길 계정 고르기
- `data/migration/`
  계정별 설정 키를 공통 키로 옮기기(실제 DataStore 파일 사용), 이관 순서와 재시도
- `data/security/`
  암호화 유틸
- `data/backup/`
  백업 v2 envelope 암호화, v1 백업 복원(독립 구현한 v1 fixture), 민감정보 평문 노출 방지, Drive client fake 기반 업로드/복원, 병합/교체 planner
- `export/`
  PDF 보고서 생성
- `presentation/`
  PIN, Main 화면 ViewModel(앱 데이터 초기화 포함)과 시간 상태 계산, Google Drive 백업 상태 아이콘과 메시지

## 테스트 추가 기준

- 저장소 계층 동작이 바뀌면 repository 또는 usecase 테스트를 추가한다.
- ViewModel 상태 전이, 에러 메시지, 이벤트 소비 방식이 바뀌면 presentation 테스트를 추가한다.
- 암호화, 날짜 계산, PDF 집계 같은 계산 로직이 바뀌면 순수 함수 테스트를 우선 추가한다.
- Google Drive 백업 파일 포맷, 복호화 실패, 병합/교체 정책이 바뀌면 `data/backup` 테스트를 우선 갱신한다.
- Google Drive 권한, 자동 백업 토글, 수동 백업 파일 UX가 바뀌면 ViewModel 테스트와 수동 smoke를 함께 갱신한다.
- UI 세부 배치만 바뀌고 로직 변화가 없으면 수동 smoke와 스크린샷 확인으로 충분할 수 있다.

## 기기 테스트(androidTest)

- `data/local/LegacyAccountMigrationTest`: Room 8 → 9 마이그레이션을 실제 SQLite로 확인한다(계정 하나, 여럿+세션, 여럿+세션 없음, 기록 없음).
- `presentation/main/`, `export/`: Compose 화면과 PDF 생성

## 기본 명령

```powershell
.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:connectedDebugAndroidTest
```
