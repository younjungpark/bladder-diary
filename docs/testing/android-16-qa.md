# Android 16 대상 빌드 및 회귀 QA

> 로그인, 클라우드 동기화, OAuth 관련 항목은 1.0.x 당시 기록이다. 1.1.0부터 이 기능들은 없다.

## 빌드 기준

- JDK 17
- Android Gradle Plugin 8.13.2
- Gradle 8.13
- `compileSdk`: Android 16 QPR2 SDK 36.1
- `targetSdk`: Android 16 API 36
- `minSdk`: API 26

Android 16 QPR2 SDK를 컴파일에 사용하지만 앱 동작 호환성 기준은 `targetSdk = 36`이다.

## Android 16 동작 변경 검토

- Edge-to-edge: Android 16 대상 앱은 opt-out할 수 없다. 앱은 `MainActivity`에서 `WindowCompat.setDecorFitsSystemWindows(window, false)`를 사용하고 주요 화면에 상태 표시줄과 내비게이션 바 inset을 적용한다.
- Predictive back: 앱은 deprecated `onBackPressed()`나 back key event를 직접 가로채지 않는다. Compose와 `ComponentActivity`의 지원되는 뒤로가기 경로를 사용하며, 기록 편집기와 설정 대화상자가 시스템 뒤로가기로 닫히는지 확인한다.
- 대화면: manifest에 화면 방향, 크기 변경 가능 여부, 화면 비율 제한을 선언하지 않는다. Android 16에서 방향 제한이 무시되는 `sw600dp` 이상 조건을 포함해 세로와 가로 화면을 확인한다.
- 회전 상태: 기록 편집기의 입력 상태는 `rememberSaveable`을 사용한다. 메인 화면과 주요 진입점이 회전 후 유지되는지 확인한다.

## 자동 검증

```powershell
.\gradlew.bat spotlessCheck :app:testDebugUnitTest :app:assembleDebug
.\gradlew.bat :app:lintRelease :app:bundleRelease
.\gradlew.bat :app:connectedDebugAndroidTest
```

Release lint의 warning은 별도 기술 부채로 관리하며 error가 있으면 릴리스 후보로 취급하지 않는다.

## ADB 수동 회귀 체크리스트

Android 16/API 36 에뮬레이터에서 앱 데이터를 지우지 않는 `adb install -r` 방식으로 확인한다.

- [x] Debug APK 설치 후 package metadata가 `targetSdk=36`으로 표시된다.
- [x] 기존 로그인 세션에서 메인 화면이 복원된다.
- [x] 기록 추가 편집기가 열리고 시스템 뒤로가기로 닫힌다.
- [x] 클라우드 동기화 안내가 열리고 실제 활성화 없이 취소할 수 있다.
- [x] Google Drive 백업/복원 화면과 자동 백업 진입점이 표시된다.
- [x] PDF 내보내기 대화상자가 열리고 실제 공유 없이 취소할 수 있다.
- [x] 휴대폰 세로·가로 화면에서 제목, 요약, 기록 목록, 기록 추가, 설정 진입점이 유지된다.
- [x] 임시 `sw600dp` 이상 세로·가로 화면에서 핵심 UI가 잘리거나 겹치지 않는다.
- [x] 테스트 후 에뮬레이터 화면 크기와 회전 설정을 원래 값으로 복원한다.
- [x] 최종 실행에서 앱 프로세스가 유지되고 crash/ANR 신호가 없다.

## VC-22 OAuth 취소 회귀

Android 16/API 36 에뮬레이터에서 계정 정보나 callback URL을 기록하지 않고 아래 항목을 확인한다.

- [x] Google 외부 인증 화면을 X로 닫으면 로딩이 해제된다.
- [x] Google 취소 직후 Google 로그인을 다시 시작할 수 있다.
- [x] Kakao 외부 인증 화면을 X로 닫으면 로딩이 해제된다.
- [x] Kakao 취소 직후 Kakao 로그인을 다시 시작할 수 있다.
- [x] 취소 후 이메일 로그인 화면을 조작할 수 있다.
- [x] 외부 인증 중 홈/최근 앱을 거쳐 앱으로 복귀해도 고착되지 않는다.
- [x] 외부 인증 화면이 열린 상태에서 회전한 뒤 X로 닫아도 로그인 수단이 정상 표시되고 새 인증 시도를 시작할 수 있다.
- [x] 정상 callback과 인증 실패 callback은 단위 테스트로 취소 복귀와 구분된다.
- [x] 검증 중 callback URL, token, 이메일이 로그에 남지 않는다.

2026-07-26 `Medium_Phone_API_36.1`(Android 16, API 36)에서 최신 debug APK를 데이터 삭제 없이 덮어 설치해 Google/Kakao 각각 X 취소와 즉시 재시도, 이메일 입력 포커스, 홈 화면을 거친 앱 복귀, 외부 인증 중 가로 회전 후 X 복귀를 확인했다. 회전 설정은 검증 후 원래 세로 설정으로 복원했고 앱 프로세스에서 crash/ANR이 없었다. 실제 계정 입력이 필요한 최종 제공자 인증은 수행하지 않았으며, 정상 Google/Kakao callback은 단위 테스트로, 운영 Supabase의 시도 ID 왕복은 자격 증명 없는 오류 callback probe로 검증했다. 앱 프로세스 로그에서 callback URL, OAuth 시도 ID, token 키, 이메일 형태가 검출되지 않았다.

## Release AAB 및 Play 내부 테스트

Release AAB는 `app/build/outputs/bundle/release/app-release.aab`에 생성한다. 업로드 전 아래 값을 다시 확인한다.

- application ID: `com.chausoft.bladderdiary`
- versionCode: `21`
- versionName: `1.0.6`
- minSdk: `26`
- targetSdk: `36`
- 서명 검증: `jarsigner -verify` 성공

Play Console 내부 테스트 트랙에 AAB를 업로드한 뒤 API 36 인식 여부와 정책 차단 메시지 유무를 확인한다. 업로드와 제출은 외부 변경이므로 저장소 검증과 분리해 진행한다.

2026-07-26 VC-21 `versionCode=20` Play Console 내부 테스트 사전 점검 결과:

- [x] `versionCode=20`, `versionName=1.0.6` App Bundle 업로드
- [x] Play Console에서 최소 API 26, 타겟 SDK 36 인식
- [x] 16KB 메모리 페이지 크기 지원 인식
- [x] 내부 테스트 초안에 App Bundle과 한국어 출시 노트 저장
- [x] API 수준 또는 정책 관련 차단 오류 없음
- [x] 미리보기 경고는 테스터 미지정, 가독화 파일 미첨부, 네이티브 디버그 기호 미첨부 3건으로 확인

2026-07-26 VC-22 `versionCode=21` Play Console 내부 테스트 초안 결과:

- [x] 기존 `배뇨일기 - Bladder Diary`(`com.chausoft.bladderdiary`) 앱의 내부 테스트 초안에 `versionCode=21`, `versionName=1.0.6` App Bundle 연결
- [x] 초안에서 `versionCode=20` 연결만 제거하고 App Bundle 라이브러리 기록은 유지
- [x] Play Console에서 최소 API 26, 타겟 SDK 36 인식
- [x] App Bundle 세부정보에서 16KB 메모리 페이지 크기 지원 인식
- [x] 출시명 `21 (1.0.6)`과 Google/Kakao 로그인 취소 복구를 설명하는 한국어 출시 노트 저장
- [x] API 수준 또는 정책 관련 차단 오류 없음
- [x] 미리보기 경고는 테스터 미지정, 가독화 파일 미첨부, 네이티브 디버그 기호 미첨부 3건으로 확인
- [x] 사용자 최종 확인 후 `저장 및 출시` 실행
- [x] 최신 출시 버전 `21 (1.0.6)`이 `내부 테스터에게 제공됨` 상태로 표시됨
- [x] 테스터 미지정으로 트랙 요약이 `비활성`임을 확인

내부 테스트의 `저장 및 출시`는 명시적인 사용자 확인 후 2026-07-26 12:45 KST에 실행했다. Play Console의 `내부 테스터에게 제공됨`은 출시 처리가 완료됐다는 뜻이며, 실제 사용자가 설치하려면 내부 테스트 트랙에 테스터를 지정해야 한다.

## Play 프로덕션 출시

2026-07-26 프로덕션 출시 제출 결과:

- [x] 기존 프로덕션 최신 버전 `19 (1.0.6)`과 배포 국가 대한민국 1개 확인
- [x] `versionCode=21`, `versionName=1.0.6` App Bundle로 프로덕션 출시 구성
- [x] 대한민국 전체 대상 출시율 100% 유지
- [x] 이전 프로덕션 버전 대비 더 이상 지원되지 않는 기기 0대 확인
- [x] API 수준 또는 정책 관련 차단 오류 없음
- [x] 비차단 경고는 가독화 파일 미첨부, 네이티브 디버그 기호 미첨부 2건으로 확인
- [x] 게시 개요에서 `21 (1.0.6) 전체 출시 시작` 변경사항 1개를 Google 검토에 전송
- [x] Play Console에서 `검토 중인 변경사항` 상태 확인

관리형 게시가 사용 중지되어 있으므로 사전 검사와 Google 검토가 승인되면 프로덕션 v21이 자동 게시된다. 검토 완료 전 공개 프로덕션 최신 버전은 v19이며, Play Console은 검토가 일반적으로 7일 이내에 완료되지만 더 오래 걸릴 수 있다고 안내한다.

2026-08-17 VC-26 프로덕션 출시 제출 결과:

- [x] 기존 프로덕션 최신 버전 `21 (1.0.6)`이 Google Play에 제공 중인 상태 확인
- [x] `versionCode=22`, `versionName=1.0.7` App Bundle을 라이브러리에서 프로덕션 출시에 연결
- [x] Play Console에서 최소 API 26, 타겟 SDK 36 인식
- [x] 출시명 `22 (1.0.7)`과 오늘의 요약에서 야간뇨 횟수를 확인할 수 있다는 한국어 출시 노트 저장
- [x] 모든 대상 국가에 전체 출시율 100% 적용
- [x] 이전 프로덕션 버전 대비 더 이상 지원되지 않는 기기 0대 확인
- [x] API 수준 또는 정책 관련 차단 오류 없음
- [x] 비차단 경고는 가독화 파일 미첨부, 네이티브 디버그 기호 미첨부 2건으로 확인
- [x] 게시 개요에서 `22 (1.0.7) 전체 출시 시작` 변경사항 1개를 Google 검토에 제출
- [x] Play Console에서 `검토 중인 변경사항` 상태 확인

관리형 게시가 사용 중지되어 있으므로 빠른 검사와 Google 검토가 승인되면 프로덕션 v22가 자동 게시된다. 제출 직후 빠른 검사가 진행 중이며, 검사가 성공적으로 완료되면 변경사항이 Google 검토로 자동 전송된다.
