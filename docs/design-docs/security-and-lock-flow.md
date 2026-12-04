# Security And Lock Flow

## 목적

이 문서는 앱 시작 준비, PIN 잠금, PIN 분실과 앱 데이터 초기화 흐름을 설명한다. 1.1.0부터 로그인과 클라우드 E2EE는 없다(`../adr/0001-계정과-서버-없는-로컬-전용-앱.md`).

## 핵심 구성요소

- `core/AppStartupState.kt`, `core/AppGraph.kt`
- `data/local/PinStore.kt`
- `data/repository/LockRepositoryImpl.kt`
- `data/repository/AppDataResetRepositoryImpl.kt`
- `data/security/PinCrypto.kt`
- `presentation/navigation/AppNavGraph.kt`
- `presentation/pin/`

## 기본 흐름

1. 앱을 켜면 `AppGraph`가 백그라운드에서 DB를 열고 1.0.x 데이터 이관을 마친다. 그동안 스플래시 화면이 유지된다.
2. 준비가 끝나면(`AppStartupState.Ready`) 화면과 ViewModel을 만든다. 준비에 실패하면 다시 실행하라는 화면을 보여 준다.
3. 처음 실행 안내를 확인하지 않았으면 PIN 잠금보다 먼저 안내를 보여 준다. 저장된 PIN 상태를 읽기 전에는 화면을 그리지 않는다.
4. PIN이 설정되어 있으면 앱을 새로 시작할 때마다 잠긴 상태로 시작하고, 로컬 PIN 검증으로 잠금을 푼다. 5회 틀리면 30초 동안 입력을 막는다.
5. 잠금을 푼 뒤, 1.0.x에서 업데이트한 사용자에게는 새 백업을 만들라는 안내를 1회 보여 준다.
6. PIN을 잊은 사용자는 잠금 화면의 `PIN 분실`에서 확인 후 앱 데이터를 초기화한다.

## 설계 메모

- 계정이 없어서 PIN만 따로 재설정할 수 없다. PIN만 지우면 누구나 잠금을 풀 수 있으므로 PIN 분실은 앱 데이터 초기화로만 처리한다. 백업이 있으면 초기화 후 백업 비밀번호로 복원한다.
- 앱 데이터 초기화 순서: 백업 작업 취소 → Drive 권한 해제(실패해도 계속) → DB 전체 삭제 → PIN, 백업 키(v1 복원용 예전 백업 키 식별자는 남김), 백업 설정, 기록 입력 기본값, 안내 상태 삭제 → 실행 중 잠금 해제 상태 초기화.
- 이관 전에 화면을 만들지 않는 이유: 계정별 PIN 키가 공통 키로 옮겨지기 전에 PIN을 읽으면 "PIN 없음"으로 보여 잠금을 건너뛸 수 있다.
- 비밀번호나 서명 정보는 저장소에 커밋하지 않는다.

## 검증 포인트

- 1.0.8에서 PIN을 켠 채 업데이트하면 첫 화면이 PIN 잠금인지
- PIN 오입력 잠금과 해제 흐름이 정상인지
- PIN 분실 → 취소하면 잠금 화면에 머무르고, 확인하면 기록과 PIN이 지워져 메인 화면으로 가는지
- 메뉴의 앱 데이터 초기화 후 Drive 백업이 남아 있고, 다시 백업할 때 Google 권한을 새로 요청하는지
