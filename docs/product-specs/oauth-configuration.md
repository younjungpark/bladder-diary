# 인증 및 OAuth 설정 기준

## 목적

이 문서는 배뇨일기(BladderDiary)의 이메일 인증과 Google/Kakao OAuth 설정 기준을 한곳에 고정한다. OAuth 기능은 Android 앱이 Google/Kakao SDK를 직접 붙이는 방식이 아니라 Supabase Auth Providers를 통해 동작한다.

## 현재 기준

- 제공자: Email, Google, Kakao
- 인증 중계: Supabase Auth Providers
- 앱 패키지명: `com.chausoft.bladderdiary`
- 앱 딥링크 리다이렉트 URI: `bladderdiary://auth/callback`(OAuth, 이메일 확인, 비밀번호 복구 공용)
- Supabase Redirect URLs: `bladderdiary://auth/callback`

## 인증 흐름

```text
앱
-> Supabase Auth authorize
-> Google 또는 Kakao OAuth
-> Supabase Auth callback
-> bladderdiary://auth/callback
-> 앱 복귀 및 세션 저장
```

앱은 OAuth 제공자별 Android SDK를 직접 호출하지 않는다. 앱은 Supabase Auth authorize URL을 열고, 인증 완료 후 커스텀 스킴 딥링크로 돌아오는 콜백을 처리한다.

## 이메일 인증 흐름

### 회원가입과 확인

```text
앱 이메일 회원가입
-> Supabase Auth signup
-> 확인 메일 발송
-> 사용자가 확인 링크 선택
-> bladderdiary://auth/callback#...&type=signup
-> 앱이 callback 세션 검증 및 저장
```

앱은 이메일 확인이 필요한 응답과 Dashboard에서 자동 확인이 켜진 응답을 모두 처리한다. 운영 기준은 이메일 확인 요구 활성화다. 이메일 확인이 필요한 경우 확인 대기 화면에서 주소 수정과 재전송을 제공하며, 재전송 중에는 중복 요청을 막는다.

### 비밀번호 재설정

```text
앱 비밀번호 찾기
-> Supabase Auth recover
-> 재설정 메일 발송
-> bladderdiary://auth/callback#...&type=recovery
-> 새 비밀번호 입력
-> 인증된 Supabase user password update
-> 정상 로그인 세션 저장
```

recovery callback으로 받은 세션은 새 비밀번호 저장 전까지 일반 로그인 세션으로 저장하지 않는다. 만료·오류 callback은 원시 서버 메시지나 token을 표시하지 않고 새 메일 요청 경로를 안내한다.

## Supabase 설정

Supabase Dashboard에서 아래 항목을 유지한다.

```text
Authentication
URL Configuration
Redirect URLs
```

필수 값:

```text
bladderdiary://auth/callback
```

Email/Google/Kakao provider는 Supabase Auth Providers에서 활성화한다. Provider별 Client ID, Client Secret, 앱 키 같은 외부 콘솔 값은 Supabase에 등록하고, Android 앱에는 넣지 않는다.

이메일 provider는 신규 가입과 이메일 확인 요구를 활성화한다. 2026-07-12 공개 Auth 설정 조회에서는 Email provider와 신규 가입은 활성화되어 있지만 이메일 자동 확인이 켜져 있었다. 운영자는 코드 배포와 별도로 이메일 확인 요구를 켜야 한다.

URL Configuration에서는 Site URL을 실제 운영 안내 페이지 또는 운영 웹 URL로 지정하고, Redirect URLs에 정확한 `bladderdiary://auth/callback`을 등록한다. Site URL을 기본 `localhost`로 두지 않는다. 앱은 signup, resend, recover 요청마다 `redirect_to`를 명시한다.

Redirect URLs 등록값은 base URI로 유지하고 OAuth authorize 요청에서만 불투명한 `oauth_attempt_id` 쿼리를 붙인다. 2026-07-26 운영 설정의 안전한 오류 callback probe에서 base URI와 쿼리 변형이 모두 허용되고 시도 ID가 앱 callback까지 왕복하는 것을 확인했으며, 운영 URL 설정을 바꾸면 이 probe를 다시 수행한다.

## SMTP와 발송 보호

- Supabase 기본 SMTP는 개발 확인용 best-effort 서비스다. 운영 사용자는 Custom SMTP를 기준으로 준비한다.
- 발신자 주소와 도메인을 정하고 SPF, DKIM 등 공급자가 요구하는 도메인 인증을 마친다.
- 확인·복구 템플릿의 링크가 허용된 callback으로 이어지는지 실제 수신 메일로 검증한다.
- 재전송과 복구 요청의 rate limit을 확인하고 앱의 재시도 안내와 맞춘다.
- 2026-06-03 이후 새 Free 프로젝트의 기본 SMTP는 템플릿 사용자 지정이 제한될 수 있다. Custom SMTP를 쓰면 운영 템플릿을 관리할 수 있다.
- CAPTCHA는 남용 신호가 있을 때 검토한다. Dashboard 설정만 먼저 켜지 않고 모바일 앱에서 CAPTCHA token 전달을 지원하는 변경과 함께 배포한다.
- SMTP 비밀번호, secret/service role key, 실제 계정 비밀번호와 인증 token은 앱, Git, 문서, Linear에 기록하지 않는다.

## 동일 이메일과 identity linking

Supabase Auth는 확인된 동일 이메일의 identity를 자동으로 하나의 사용자에 연결한다. 연결 후보가 생기면 사전 계정 탈취를 막기 위해 기존의 미확인 identity를 제거할 수 있다. OAuth로 먼저 가입한 이메일을 다시 이메일 회원가입하면 사용자 열거 방지를 위한 모호한 응답이 반환되고 확인 메일이 발송되지 않을 수 있으므로 앱도 계정 존재 여부를 단정하지 않는다.

현재 앱은 manual identity linking을 구현하지 않는다. 로그인된 OAuth 계정에 비밀번호를 추가하는 Supabase API는 존재하지만, 현재 비밀번호 재인증과 명시적인 사용자 의도 확인 절차를 제공하지 않으므로 일반 회원가입 화면에서 임의로 연결하지 않는다. authorization 판단에는 사용자가 바꿀 수 있는 `user_metadata`를 사용하지 않고 기존 사용자 UUID와 RLS ownership 조건을 유지한다.

## Google 설정 기준

Google Cloud Console에서는 Supabase Auth callback URL을 OAuth 웹 클라이언트의 승인된 리다이렉트 URI로 등록한다.

```text
https://<SUPABASE_PROJECT_REF>.supabase.co/auth/v1/callback
```

현재 OAuth가 Supabase 웹 콜백을 경유하므로, 일반적인 로그인 동작에는 Android 패키지명이나 SHA 인증서 등록이 직접 관여하지 않는다. Google 로그인 방식을 Android 네이티브 SDK나 App Links 기반 흐름으로 바꾸는 경우에만 패키지명과 SHA-1/SHA-256 설정을 별도로 검토한다.

## Google Drive 백업 권한 설정

Google Drive 백업/복원은 Supabase 로그인과 별개의 Android 네이티브 authorization 흐름이다. 이 기능은 Google Identity Services `AuthorizationClient`로 `https://www.googleapis.com/auth/drive.appdata` scope를 요청하므로, Google Cloud Console에 Android OAuth 클라이언트를 별도로 등록해야 한다.

등록 기준:

- 패키지명: `com.chausoft.bladderdiary`
- SHA-1 인증서 지문: 실기기에 설치하는 APK의 서명 인증서 지문
- 디버그 APK 검증 시: 로컬 `androiddebugkey`의 SHA-1을 등록
- 릴리즈 APK/AAB 검증 시: 실제 배포 서명 또는 Play App Signing 인증서의 SHA-1을 등록

OAuth 앱 게시 상태가 Testing이면 Android OAuth 클라이언트를 디버그용과 릴리즈용으로 모두 등록해도 테스트 사용자 목록은 프로젝트의 Google 인증 플랫폼 Audience 설정을 공유한다. 테스트에 사용할 Google 계정은 Audience의 테스트 사용자에 추가해야 하며, 테스트 사용자가 아닌 계정은 릴리즈 APK에서도 접근이 차단될 수 있다.

디버그 키 SHA-1 확인 명령:

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -list -v -alias androiddebugkey -keystore "$env:USERPROFILE\.android\debug.keystore" -storepass android -keypass android
```

Google Drive 권한 화면 이후 로그에 `UNREGISTERED_ON_API_CONSOLE`이 나오면, 현재 설치된 APK의 패키지명과 SHA-1 조합이 Google Cloud Console Android OAuth 클라이언트에 등록되지 않은 상태로 판단한다.

릴리즈 APK를 직접 설치해 검증할 때는 APK가 실제로 어떤 인증서로 서명되었는지 확인한 뒤 해당 SHA-1을 등록한다. Play Store 배포본은 로컬 upload key가 아니라 Play App Signing 인증서로 다시 서명될 수 있으므로, Play Console의 앱 서명 인증서 SHA-1을 별도 확인한다.

## Kakao 설정 기준

Kakao Developers에서는 Supabase Auth callback URL과 Supabase Provider에서 요청하는 동의항목을 맞춘다.

확인 항목:

- 카카오 로그인 사용 설정
- Supabase Provider scope와 Kakao 동의항목의 일치 여부
- `account_email`, `profile_nickname`, `profile_image` 같은 요청 항목의 동의 설정

현재 OAuth가 Supabase callback을 경유하므로, 일반적인 로그인 동작에는 Android 패키지명이나 키 해시 등록이 직접 관여하지 않는다. Kakao Android SDK를 직접 쓰거나 App Links 기반 흐름으로 바꾸는 경우에만 패키지명과 릴리즈 키 해시 설정을 별도로 검토한다.

## Android 앱 설정 기준

`local.properties`에는 아래 값을 둔다.

```properties
SUPABASE_REDIRECT_URI=bladderdiary://auth/callback
```

`AndroidManifest.xml`은 아래 딥링크를 수신할 수 있어야 한다. OAuth, 이메일 확인, 비밀번호 복구 callback은 `type`으로 구분한다.

```text
scheme: bladderdiary
host: auth
pathPrefix: /callback
```

인증 복귀 안정성을 위해 `MainActivity`는 cold start와 실행 중 `onNewIntent`에서 딥링크를 받아야 하며 동일 콜백 중복 처리를 막는다. callback URL 전체와 fragment token은 로그에 남기지 않는다.

앱은 Google/Kakao 로그인을 시작할 때 제공자와 무작위 OAuth 시도 ID를 함께 기록하고, `redirect_to`의 `oauth_attempt_id` 쿼리로 같은 ID를 callback까지 왕복시킨다. 이 ID는 자격 증명으로 사용하지 않지만 callback URL 전체와 함께 로그에 남기지 않는다. 외부 인증 화면을 닫아 callback 없이 앱으로 복귀하면 이를 취소로 판별해 진행 상태와 해당 pending 시도만 해제한다. Activity나 ViewModel이 재생성되어 메모리의 시도 ID가 없어도 callback 없는 복귀에서는 저장소의 pending 시도를 정리한다. 화면 회전은 구성 변경으로 구분해 취소로 처리하지 않으며, 정상 callback이 포함된 복귀는 취소 이벤트보다 우선한다.

OAuth callback은 활성 pending 시도가 있고 callback의 시도 ID가 일치하며 기존 정상 세션이 없을 때만 세션으로 저장한다. 정리 작업도 같은 ID가 여전히 pending일 때만 수행한다. 취소되거나 이미 소비된 시도의 늦은 callback, 이전 시도의 인증 실패, 정상 세션 이후 중복 callback은 현재 세션으로 저장하지 않는다. 늦은 callback이 새 외부 인증보다 먼저 앱을 foreground하면 현재 인증 화면이 더 이상 전면에 있지 않으므로 로딩과 pending 시도를 안전하게 정리해 즉시 재시도할 수 있게 한다. 이미 연이어 도착한 현재 callback은 순서대로 처리해 버리지 않는다. 로그인 제공자 판별은 identity linking으로 달라질 수 있는 사용자 메타데이터가 아니라 시도 ID 검증과 분리한다. 이메일 확인과 비밀번호 복구 callback 종류 구분은 기존 계약을 유지한다.

## 새 패키지명 전환 영향

Google Play 새 앱 등록을 위해 `applicationId`는 아래 값을 사용한다.

```text
com.chausoft.bladderdiary
```

OAuth 콜백 URI는 패키지명이 아니라 커스텀 스킴 기준으로 유지되므로, 현재 구조에서는 패키지명 변경만으로 Supabase Redirect URLs를 바꾸지 않는다.

향후 HTTPS App Links로 전환하면 `assetlinks.json`의 `package_name`과 릴리즈 SHA-256 지문을 새 패키지명 기준으로 작성한다.

```json
{
  "package_name": "com.chausoft.bladderdiary",
  "sha256_cert_fingerprints": [
    "RELEASE_CERT_SHA256_FINGERPRINT"
  ]
}
```

## 검증 절차

릴리즈 빌드 실기기 기준으로 확인한다.

1. Google 로그인 후 앱으로 정상 복귀하는지 확인한다.
2. Google 로그인 후 Supabase 데이터가 복구되는지 확인한다.
3. 로그아웃 후 Kakao 로그인으로 앱에 정상 복귀하는지 확인한다.
4. Kakao 로그인 후 Supabase 데이터가 복구되는지 확인한다.
5. 실패 시 앱 로그와 Supabase Auth 로그를 함께 확인한다.
6. 이메일 회원가입 확인 링크와 비밀번호 복구 링크가 앱으로 돌아오는지 확인한다.
7. token 없음, 만료, 지원하지 않는 callback이 crash 없이 안내되는지 확인한다.

## 문제 해결 기준

- 앱 복귀 실패: Supabase Redirect URLs와 `SUPABASE_REDIRECT_URI`가 `bladderdiary://auth/callback`으로 일치하는지 확인한다.
- Google 로그인 실패: Google OAuth 웹 클라이언트의 승인된 리다이렉트 URI가 Supabase Auth callback URL인지 확인한다.
- Kakao 로그인 실패: Supabase Provider scope와 Kakao Developers 동의항목이 일치하는지 확인한다.
- 특정 브라우저에서만 복귀 실패: Chrome Custom Tab, 기본 브라우저, `MainActivity` 딥링크 수신 흐름을 실기기에서 확인한다.
- 확인 메일 미수신: Email provider, 이메일 확인 요구, Custom SMTP, 발신 도메인, rate limit, Auth 로그를 확인한다.
- 비밀번호 복구 후 입력 화면 미표시: recovery 링크의 Redirect URL과 callback `type=recovery`를 확인하되 링크 전체를 로그에 복사하지 않는다.

## Play Console 후속 기준

이번 코드 변경만으로 Play Console은 자동 갱신되지 않는다. 다음 릴리스에서 새 versionCode의 AAB를 업로드한 뒤 앱 액세스 권한 안내를 이메일 로그인 방식으로 바꾼다. 확인 완료된 리뷰용 계정을 준비하고 `이메일로 로그인`을 선택하는 영문 단계를 기록한다. 비밀번호는 Play Console 보안 입력란에만 저장하며 Git, 문서, Linear 댓글에는 남기지 않는다.
