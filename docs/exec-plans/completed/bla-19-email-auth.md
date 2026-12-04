# BLA-19 이메일 인증 정식 지원

> **폐기:** 1.1.0(VC-36)에서 Supabase 연동과 로그인을 모두 없애면서 이 계획은 폐기했다. 기록용으로만 남긴다. 배경은 `docs/adr/0001-계정과-서버-없는-로컬-전용-앱.md`를 본다.

## 빠른 요약

기존 Google·카카오 Supabase OAuth 흐름을 유지하면서 일반 사용자를 위한 이메일 회원가입, 로그인, 확인 메일 재전송, 비밀번호 재설정, 인증 콜백 처리를 추가한다. 로그아웃 후에는 별도 보호 단계 없이 원하는 계정으로 로그인할 수 있게 한다. 코드·단위 테스트·문서·에뮬레이터 검증을 완료하되 운영 Supabase, SMTP, Play Console 설정은 변경하지 않는다.

## 현재 상태

- Linear BLA-19는 `Backlog`이며 기존 댓글은 없다.
- 작업 시작 시 `main`은 `origin/main`과 일치하고 작업 트리는 깨끗하다.
- `AuthRepositoryImpl`과 `SupabaseApi`에는 기본 이메일 가입·로그인 코드가 남아 있으나, 현재 `AuthScreen`은 Google·카카오만 노출한다.
- `bladderdiary://auth/callback` 딥링크와 cold/warm start 수신 경로는 존재하지만 OAuth callback만 전제로 처리한다.
- 운영 Supabase 공개 Auth 설정은 이메일·Google·카카오 provider 및 신규 가입이 활성화되어 있다.
- 운영 Supabase의 `mailer_autoconfirm`은 현재 `true`다. 앱은 확인 필수/자동 확인 설정을 모두 처리하고, 이메일 확인을 정식 흐름으로 쓰려면 운영자가 Dashboard에서 확인 요구를 활성화해야 한다.
- 프로젝트는 Supabase Kotlin SDK 대신 Ktor로 Auth REST API를 직접 호출한다.

## 목표

- 이메일 로그인·회원가입을 숨김 없는 일반 사용자 기능으로 제공한다.
- 확인 대기, 확인 메일 재전송, 비밀번호 찾기·재설정 상태를 명시적으로 모델링한다.
- 콜백 종류를 OAuth, 가입 확인, 비밀번호 복구로 구분하고 잘못되거나 만료된 콜백을 안전하게 처리한다.
- 원시 Supabase 오류와 인증 토큰·비밀번호·이메일을 로그에 남기지 않는다.
- 기존 OAuth, PIN, E2EE, 동기화 선택, 로그아웃·탈퇴 흐름을 유지한다.

## 비목표

- 운영 Supabase Dashboard, Custom SMTP, 사용자 계정, Play Console을 변경하지 않는다.
- OAuth identity 수동 연결 기능이나 DB migration을 추가하지 않는다.
- versionCode/versionName을 올리거나 AAB를 생성하지 않는다.

## 작업 단계

1. Auth REST 계약과 오류 모델, 입력 검증, callback 분류를 작은 단위로 추가한다.
2. Repository가 확인 필요 가입과 자동 확인 가입을 모두 처리하고 recovery 세션은 비밀번호 변경 전까지 일반 로그인으로 저장하지 않게 한다.
3. ViewModel에 로그인·가입·확인 대기·비밀번호 찾기·새 비밀번호 상태와 중복 요청 방지를 추가한다.
4. 현재 Material 3 화면 안에 스크롤 가능한 이메일 폼과 접근성·키보드 처리를 통합한다.
5. 단위 테스트와 인증 운영 문서를 갱신한다.
6. Spotless, 인증 테스트, 전체 단위 테스트, Debug APK 빌드를 실행한다.
7. 기존 데이터를 보존한 채 에뮬레이터에 업데이트 설치하고 UI, 잘못된 callback, 회전·복귀, logcat을 확인한다.
8. 결과와 외부 설정 대기 항목을 Linear에 기록하고 완료 여부를 판단한다.

## 검증 방법

- `spotlessCheck`, 인증 관련 unit test, `:app:testDebugUnitTest`, `:app:assembleDebug`
- 가능하면 `:app:connectedDebugAndroidTest`
- `adb devices -l`, `install -r`, cold/warm start, UIAutomator, 잘못된 딥링크, 회전·백그라운드 복귀, PID 범위 logcat
- 토큰·비밀번호·이메일이 앱 로그와 진단 로그에 기록되지 않는지 점검

## 결정 로그

- 2026-07-12: 현재 아키텍처를 유지하고 Ktor Auth REST 호출을 확장한다. Supabase Kotlin SDK는 새로 추가하지 않는다.
- 2026-07-12: Supabase 자동 identity linking 동작을 문서화하되 manual linking은 구현하지 않는다.
- 2026-07-12: 운영 `mailer_autoconfirm=true`는 코드에서 강제로 우회하지 않는다. 확인 요구 활성화와 SMTP 검증을 외부 운영 작업으로 분리한다.

## 후속 작업

- 운영 Supabase에서 이메일 확인 요구, Redirect URL, Custom SMTP, 발신 도메인, 템플릿, rate limit을 점검한다.
- 확인 완료된 리뷰용 이메일 계정을 준비하고 Play Console 보안 입력란에만 자격증명을 등록한다.
- 다음 릴리스 요청에서 새 versionCode의 AAB 생성과 실제 배포본 로그인을 검증한다.
