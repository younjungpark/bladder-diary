# 배뇨일기 BladderDiary

배뇨일기(BladderDiary)는 배뇨 기록을 빠르게 남기고, 날짜별 패턴을 확인하며, 필요 시 PDF로 내보낼 수 있는 안드로이드 앱입니다. 1.1.0부터 로그인과 서버가 없는 로컬 전용 앱이며, 기록은 기기에만 저장됩니다. 기기 밖에 남는 사본은 사용자가 직접 만드는 암호화 백업(Google Drive 백업, `.bdbackup` 파일)뿐입니다. 배경은 [docs/adr/0001-계정과-서버-없는-로컬-전용-앱.md](docs/adr/0001-계정과-서버-없는-로컬-전용-앱.md)를 봅니다.

## 주요 기능

- 4자리 PIN 잠금
- 날짜별 배뇨 기록 추가, 수정, 삭제
- 기록 항목별 메모, 배뇨량, 절박감, 요실금 여부, 야간뇨 여부 저장
- 메인 화면 타임라인과 월간 캘린더 조회
- 처음 실행할 때 민감 건강정보와 저장 방식 안내를 1회 확인하고, 확인 후에는 설정에서 다시 열람
- 설정 메뉴의 Google Drive 암호화 백업/복원, 자동 백업, 수동 `.bdbackup` 파일 내보내기/가져오기
- 설정 메뉴의 진단 로그 내보내기
- 기간 선택 기반 PDF 내보내기
- 설정 메뉴에서 경고 확인 후 앱 데이터 초기화

## 화면 구성

- 메인 화면: 선택 날짜 기준 기록 타임라인, 요약 정보, 자동 백업 상태 확인
- 기록 입력 시트: 시간, 절박감, 요실금 여부, 야간뇨 여부, 배뇨량, 메모 입력
- 캘린더 화면: 월간 기록 밀도와 날짜별 기록 유무 확인
- 보안 화면: PIN 설정 및 잠금 해제

## 기술 스택

- Kotlin
- Jetpack Compose + Material 3
- Room
- DataStore
- WorkManager
- Ktor Client(Google Drive API 호출)
- kotlinx.serialization
- Google Identity Services AuthorizationClient
- Google Drive `appDataFolder` 암호화 백업/복원

## 프로젝트 구조

```text
app/src/main/java/com/bladderdiary/app
|- core/           앱 그래프, 의존성 초기화, 시작 준비 상태
|- data/           로컬 DB, 백업 엔진, Drive 연동, 1.0.x 이관, 저장소 구현, 보안 처리
|- domain/         모델 및 유스케이스
|- export/         PDF 보고서 생성
|- presentation/   메인, 캘린더, PIN, 안내 화면과 ViewModel
|- ui/theme/       앱 테마, 색상, 타이포그래피
|- worker/         Google Drive 자동 백업 작업
```

## 개발 환경

- Android Studio 최신 안정 버전 권장
- JDK 17
- Android SDK 36.1
- 최소 SDK 26

## 시작하기

- Android Studio에서 프로젝트를 연 뒤 Gradle Sync를 수행합니다. 디버그 빌드에는 따로 설정할 비밀값이 없습니다.
- 에뮬레이터 또는 실기기에서 `app` 모듈을 실행합니다.
- Google Drive 백업을 시험하려면 Google Cloud Console에 패키지명과 서명 SHA-1을 등록한 Android OAuth 클라이언트가 있어야 합니다. 자세한 내용은 [docs/product-specs/configuration-reference.md](docs/product-specs/configuration-reference.md)를 봅니다.

CLI로 빌드할 경우:

```bash
./gradlew :app:assembleDebug
```

## 릴리즈 APK 빌드

릴리즈 서명까지 포함해 APK를 만들려면 `local.properties`에 아래 항목을 추가합니다.

```properties
RELEASE_STORE_FILE=your-release-keystore.jks
RELEASE_STORE_PASSWORD=your_store_password
RELEASE_KEY_ALIAS=your_key_alias
RELEASE_KEY_PASSWORD=your_key_password
```

그다음 아래 명령으로 릴리즈 APK를 생성할 수 있습니다.

```bash
./gradlew :app:assembleRelease
```

생성 위치:

```text
app/build/outputs/apk/release/app-release.apk
```

## 동작 메모

- 일별 기준은 기기 로컬 타임존의 자정입니다.
- 기록은 기기 안의 Room DB에만 저장됩니다. 로그인, 클라우드 동기화, 회원탈퇴는 1.1.0에서 없앴습니다.
- Google Drive 백업/복원은 실시간 동기화가 아니라 백업 전용 비밀번호로 암호화한 최신 스냅샷 1개를 `appDataFolder`에 저장하는 기능입니다.
- 설정 메뉴의 `백업 및 복원`에서 Google Drive 백업/복원, 자동 백업, 수동 백업 파일 내보내기/가져오기를 사용할 수 있습니다.
- Google Drive 백업/복원에는 Google 계정 선택과 `drive.appdata` 권한 동의가 필요합니다. Google Drive 앱 설치는 필수가 아니지만 Google Play services, Google 계정, 네트워크 사용 가능 상태가 필요할 수 있습니다.
- Google Drive를 사용할 수 없거나 권한을 거부한 경우에도 같은 암호화 포맷의 `.bdbackup` 수동 파일 내보내기/가져오기를 사용할 수 있습니다.
- 자동 백업은 백업 비밀번호로 최초 백업을 만든 뒤 로컬에 보관된 backup DEK가 있을 때만 동작하며, 기록 변경 후 약 30분 뒤 WorkManager 작업으로 예약됩니다.
- 백업 비밀번호 변경은 기존 비밀번호로 최신 Google Drive 백업을 복호화해 확인한 뒤, 같은 백업 내용을 새 비밀번호로 다시 암호화해 업로드합니다.
- 백업 형식은 v2입니다. 봉투 평문 헤더에 백업 키 식별자가 있어 어느 기기에서든 백업 비밀번호로 복원할 수 있습니다. 1.0.x가 만든 v1 백업은 업데이트한 그 기기에서만 복원할 수 있습니다.
- 1.0.x에서 업데이트하면 첫 실행 때 기기의 기록과 설정을 계정 없는 형식으로 옮깁니다. 기기에 여러 계정의 기록이 있었다면 마지막으로 로그인한 계정(알 수 없으면 가장 최근에 고친 계정)의 기록만 남깁니다. 옮기는 동안에는 스플래시 화면이 유지됩니다.
- 업데이트 직후 자동 백업을 켠 사용자는 v2 Drive 백업이 1회 예약되고, 모든 사용자에게 새 백업을 만들라는 안내가 1회 표시됩니다.
- 백업 파일에는 PIN과 WorkManager 상태가 포함되지 않습니다. 기록을 푸는 키는 백업 비밀번호로 암호화된 형태로만 들어갑니다.
- 앱 데이터 초기화는 기기의 기록, PIN, 백업 설정과 백업 키를 지우고 Google Drive 권한 연결을 해제합니다. 이 기기에서 만든 1.0.x 백업을 계속 복원할 수 있도록 예전 백업 키 식별자는 남깁니다. 이미 Google Drive `appDataFolder`에 저장된 암호화 백업이나 사용자가 내보낸 `.bdbackup` 파일은 지우지 않습니다.
- 계정이 없으므로 PIN만 따로 재설정할 수 없습니다. PIN을 잊으면 잠금 화면의 `PIN 분실`에서 확인 후 앱 데이터를 초기화하고, 백업이 있으면 백업 비밀번호로 복원합니다.
- 배뇨 기록은 건강 관련 민감정보일 수 있으며, 앱은 처음 실행할 때 민감정보와 저장 방식 안내를 표시합니다.
- 삭제는 백업 병합 복원을 위해 삭제 표시(소프트 삭제)로 남깁니다.
- 절박감은 `없음`부터 `매우 강함`까지의 의미 라벨과 기존 1~5단계를 함께 표시하며, 새 기록 추가 시 이전에 선택한 절박감(이전 선택이 없으면 최근 기록 절박감, 기록이 없으면 3단계)이 자동으로 선택됩니다.
- 기록 입력 시트는 하단 `취소`/`저장` 버튼이 고정되어 있고 배뇨량 빠른 선택(100~300 mL)과 수정 시 삭제 버튼을 제공합니다.
- 홈 화면과 캘린더 화면은 오늘 날짜가 아닐 때 빠른 이동 버튼을 제공하며, 캘린더 일평균은 이번 달의 경우 오늘까지 경과한 일수를 기준으로 계산합니다.
- 진단 로그에는 앱 시작 준비, Drive 권한, 백업 결과를 남기되 토큰, 비밀번호, 기록 내용은 기록하지 않습니다.
- PDF 내보내기는 최근 3일/7일/14일/30일 빠른 기간 프리셋을 지원하며, 요약과 일별 표에 야간뇨·요실금 횟수와 평균/최대 1회 배뇨량을 함께 출력합니다. PDF는 개인 참고용 기록이며 의료적 진단이나 치료 판단을 대체하지 않습니다.

## 관련 문서

- [docs/README.md](docs/README.md)
- [docs/CODING_RULES.md](docs/CODING_RULES.md)
- [LICENSE](LICENSE)
- [TRADEMARK_POLICY.md](TRADEMARK_POLICY.md)
- [PRIVACY_POLICY.md](PRIVACY_POLICY.md)
- [MEDICAL_DISCLAIMER.md](MEDICAL_DISCLAIMER.md)

## 라이선스

이 프로젝트는 Apache License 2.0을 따릅니다.  
단, `배뇨일기`, `BladderDiary` 이름, 로고, 아이콘 등 브랜드 자산은 별도 정책의 적용을 받을 수 있습니다.
