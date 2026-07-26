# Android 16 대상 빌드 및 회귀 QA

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

## Release AAB 및 Play 내부 테스트

Release AAB는 `app/build/outputs/bundle/release/app-release.aab`에 생성한다. 업로드 전 아래 값을 다시 확인한다.

- application ID: `com.chausoft.bladderdiary`
- versionCode: `20`
- versionName: `1.0.6`
- minSdk: `26`
- targetSdk: `36`
- 서명 검증: `jarsigner -verify` 성공

Play Console 내부 테스트 트랙에 AAB를 업로드한 뒤 API 36 인식 여부와 정책 차단 메시지 유무를 확인한다. 업로드와 제출은 외부 변경이므로 저장소 검증과 분리해 진행한다.

2026-07-26 Play Console 내부 테스트 사전 점검 결과:

- [x] `versionCode=20`, `versionName=1.0.6` App Bundle 업로드
- [x] Play Console에서 최소 API 26, 타겟 SDK 36 인식
- [x] 16KB 메모리 페이지 크기 지원 인식
- [x] 내부 테스트 초안에 App Bundle과 한국어 출시 노트 저장
- [x] API 수준 또는 정책 관련 차단 오류 없음
- [x] 미리보기 경고는 테스터 미지정, 가독화 파일 미첨부, 네이티브 디버그 기호 미첨부 3건으로 확인

내부 테스트의 `저장 및 출시`는 즉시 게시되는 별도 외부 변경이므로 사전 점검 범위에서 실행하지 않는다.
