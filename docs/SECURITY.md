# SECURITY

## 보안의 핵심 축

- Google / Kakao 소셜 로그인과 이메일/비밀번호 인증 세션 관리
- 사용자별 4자리 PIN 잠금
- 클라우드 기록 본문 E2EE 비밀문구와 로컬 복호화 키 보관
- Google Drive 백업 전용 비밀번호와 로컬 자동 백업용 backup DEK 보관
- 민감 건강정보 및 선택형 Supabase 클라우드 저장에 대한 앱 내 고지
- `local.properties` 기반 비밀값 관리
- 개인정보 및 의료 고지 문서와의 정합성 유지

## 먼저 볼 문서

1. `../README.md`
2. `design-docs/security-and-lock-flow.md`
3. `product-specs/configuration-reference.md`
4. `product-specs/oauth-configuration.md`
5. `../PRIVACY_POLICY.md`
6. `../MEDICAL_DISCLAIMER.md`

## 현재 저장소 안의 관련 코드

- `app/src/main/java/com/bladderdiary/app/data/remote/SessionStore.kt`
- `app/src/main/java/com/bladderdiary/app/data/remote/PinStore.kt`
- `app/src/main/java/com/bladderdiary/app/data/remote/SupabaseAuthClient.kt`
- `app/src/main/java/com/bladderdiary/app/data/repository/AuthRepositoryImpl.kt`
- `app/src/main/java/com/bladderdiary/app/data/repository/LockRepositoryImpl.kt`
- `app/src/main/java/com/bladderdiary/app/data/repository/E2eeRepositoryImpl.kt`
- `app/src/main/java/com/bladderdiary/app/data/security/`
- `app/src/main/java/com/bladderdiary/app/data/backup/`
- `app/src/main/java/com/bladderdiary/app/data/drive/`
- `app/src/main/java/com/bladderdiary/app/presentation/auth/`
- `app/src/main/java/com/bladderdiary/app/presentation/pin/`
- `app/src/main/java/com/bladderdiary/app/presentation/e2ee/`
- `app/src/main/java/com/bladderdiary/app/presentation/main/`

## 문서 갱신 규칙

- 로그인 제공자, 콜백 URI, 세션 저장 방식이 바뀌면 `product-specs/oauth-configuration.md`와 이 문서를 함께 갱신한다.
- PIN 정책이나 잠금 해제 흐름이 바뀌면 설계 문서와 테스트 범위를 함께 갱신한다.
- E2EE 비밀문구, 원격 키 저장, 로컬 키 보관 방식이 바뀌면 관련 설계 문서와 사용자-facing 고지 문구를 함께 점검한다.
- 비밀값 저장 위치나 릴리즈 서명 방식이 바뀌면 `product-specs/configuration-reference.md`도 함께 갱신한다.

## 현재 방향

- Google/Kakao 소셜 로그인과 이메일/비밀번호 인증은 Supabase Auth를 사용한다.
- 이메일 회원가입은 운영에서 이메일 확인을 요구하고, 확인·비밀번호 복구 callback은 기존 OAuth와 같은 `bladderdiary://auth/callback`에서 종류를 구분해 처리한다.
- 비밀번호 복구 callback의 세션은 새 비밀번호 저장이 성공하기 전까지 일반 로그인 세션으로 저장하지 않는다.
- 로그인, 가입, 확인 재전송, 복구 오류는 원시 Supabase 응답을 노출하지 않고 계정 존재 여부를 불필요하게 드러내지 않는 문구로 변환한다.
- callback URL 전체, access token, refresh token, 비밀번호, 이메일 주소는 앱 로그와 진단 로그에 기록하지 않는다.
- OAuth callback은 redirect에 넣은 불투명한 시도 ID가 현재 pending 시도와 일치하고 기존 정상 세션이 없을 때만 저장한다. 취소되거나 이미 소비된 시도의 늦은 callback은 정상 세션으로 저장하지 않으며, 앱을 foreground하면 현재 외부 인증을 안전하게 중단해 다시 시도할 수 있는 상태로 복구한다.
- Supabase automatic identity linking은 확인된 동일 이메일에 한해 서버 정책대로 동작하도록 두며, 앱에서 manual linking이나 임의 계정 병합을 제공하지 않는다.
- 로그인 전에는 배뇨 기록의 민감정보 성격과 선택형 Supabase 클라우드 저장 사실을 안내하고, 기존 로그인 사용자는 안내 버전별 1회 확인을 거친다.
- 클라우드 동기화는 기본적으로 꺼진 상태이며, 로그인 후 사용자가 로컬만 사용하거나 동기화를 켜도록 명시적으로 선택한다.
- PIN은 로컬 잠금 기능이며, 계정 비밀번호를 대체하지 않는다.
- 클라우드 기록 암호화는 클라우드 동기화 사용 전 필요한 기능이며, 비밀문구를 잊어버리면 암호화된 클라우드 기록 본문을 복구할 수 없다.
- Google Drive 백업 암호화는 Supabase E2EE 비밀문구와 분리된 백업 전용 비밀번호를 사용한다.
- 백업 파일 manifest와 파일명에는 기록 수, 날짜 범위, 메모, 배뇨량, 절박감 같은 민감 건강정보를 넣지 않는다.
- Google Drive 권한은 설정 화면에서 사용자가 백업/복원 작업을 명시적으로 시작할 때 `AuthorizationClient`로 요청하며, `drive.appdata` scope만 사용한다.
- 자동 백업용 backup DEK는 Android Keystore로 감싼 뒤 DataStore에 보관하고, Drive access token은 장기 저장하지 않는다.
- 복원 미리보기는 백업 비밀번호로 payload 복호화와 validation이 끝난 뒤에만 기록 수와 생성 시각을 보여준다. 파일명과 Drive manifest에는 민감 기록 의미를 담지 않는다.
- Supabase에는 날짜, 계정/기록 식별자, 삭제/동기화 메타데이터가 남을 수 있다.
- 기존 평문 클라우드 기록은 최신 앱에서 암호문으로 재업로드하지만, 과거 Supabase 백업이나 로그에 남은 평문까지 즉시 삭제된다고 보장할 수는 없다.
- 회원탈퇴는 클라이언트에 `service_role` 키를 두지 않고, 운영자 확인용 요청 기록을 남긴 뒤 앱 데이터만 사용자 권한으로 삭제한다.
- `local.properties`와 개인 SDK/서명 정보는 버전 관리에 포함하지 않는다.

## Supabase 운영 보안 점검 결과

### 2026-05-09

- 운영 프로젝트 `bladder-diary`는 Supabase Dashboard 기준 Healthy 상태다.
- Security Advisor는 Errors 0건이다.
- Security Advisor 경고 중 `public.touch_user_e2ee_keys_updated_at`의 search_path 미고정은 운영 DB와 `supabase/sql/002_e2ee_memo.sql`에 `set search_path = public, pg_temp`를 추가해 보정했다.
- Security Advisor 경고 중 leaked password protection은 현재 Free 조직에서 Pro 이상 기능으로 표시되어 즉시 활성화하지 못했다. Auth provider 집계상 email 사용자 2명이 있어 Email provider를 임의로 끄지는 않았다.
- 조직 Team은 1명 Owner 구성으로 확인되어 운영자 접근 인원은 최소화되어 있다. 다만 Owner MFA가 Disabled로 표시되어, 계정 보안을 위해 Supabase 계정 MFA 설정이 필요하다.
- 운영 public 테이블은 `voiding_events`, `user_e2ee_keys`, `account_deletion_requests` 3개만 확인되었고 별도 백업 테이블은 없었다.
- 운영 RLS는 세 테이블 모두 활성화되어 있다. `voiding_events`와 `user_e2ee_keys`는 select/insert/update/delete가 `auth.uid() = user_id` 기준이고, `account_deletion_requests`는 insert만 `auth.uid() = user_id` 기준으로 허용된다.
- 익명 REST 점검에서 `voiding_events` 조회는 빈 배열만 반환했고, `account_deletion_requests` 익명 insert는 401로 차단되었다.
- 저장소의 tracked 파일에는 `service_role` 키가 없고, 앱은 `SUPABASE_ANON_KEY`와 사용자 access token으로 REST를 호출한다. 로컬 `local.properties`에는 `SUPABASE_URL`, `SUPABASE_ANON_KEY`, 릴리즈 서명 비밀값만 존재함을 값 노출 없이 확인했다.
- 운영 탈퇴 요청 큐 `account_deletion_requests`는 상태별 집계 결과 0건이었다.
- 운영 `voiding_events` 집계에서 총 800건 중 645건은 `E2EE_RECORD_V1`, 155건은 legacy/plain row다. `E2EE_RECORD_V1` 행의 `record_ciphertext` 누락은 0건이었다.
- 다만 `E2EE_RECORD_V1` 행 중 385건은 기존 민감 컬럼 일부가 남아 있었다. 원인은 Supabase REST JSON 직렬화가 null/default 값을 생략해 upsert 시 기존 `volume_ml`, `urgency`, `memo_ciphertext`, boolean 기본값을 명시적으로 지우지 못한 점으로 확인했다.
- 앱 코드는 Supabase REST JSON 직렬화에서 null/default 값을 명시적으로 보내도록 보정했다. 운영 DB의 기존 잔존 평문 컬럼은 아래 형태의 일괄 정리 SQL을 별도 승인 후 적용한다.

```sql
update public.voiding_events
set
  voided_at = local_date::timestamp at time zone 'UTC',
  volume_ml = null,
  urgency = null,
  has_incontinence = false,
  is_nocturia = false,
  memo_ciphertext = null,
  memo_encryption = 'NONE'
where record_encryption = 'E2EE_RECORD_V1';
```
