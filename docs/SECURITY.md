# SECURITY

## 보안의 핵심 축

- 계정과 서버가 없는 로컬 전용 저장(1.1.0부터, `adr/0001-계정과-서버-없는-로컬-전용-앱.md`)
- 4자리 PIN 잠금
- Google Drive 백업 전용 비밀번호와 로컬 자동 백업용 backup DEK 보관
- 1.0.x에서 업데이트할 때 PIN과 백업 키를 잃지 않는 데이터 이관
- 민감 건강정보와 저장 방식에 대한 처음 실행 안내
- `local.properties` 기반 비밀값 관리
- 개인정보 및 의료 고지 문서와의 정합성 유지

## 먼저 볼 문서

1. `../README.md`
2. `design-docs/security-and-lock-flow.md`
3. `design-docs/google-drive-backup-restore.md`
4. `product-specs/configuration-reference.md`
5. `../PRIVACY_POLICY.md`
6. `../MEDICAL_DISCLAIMER.md`

## 현재 저장소 안의 관련 코드

- `app/src/main/java/com/bladderdiary/app/data/local/PinStore.kt`
- `app/src/main/java/com/bladderdiary/app/data/repository/LockRepositoryImpl.kt`
- `app/src/main/java/com/bladderdiary/app/data/repository/AppDataResetRepositoryImpl.kt`
- `app/src/main/java/com/bladderdiary/app/data/migration/`
- `app/src/main/java/com/bladderdiary/app/data/security/`
- `app/src/main/java/com/bladderdiary/app/data/backup/`
- `app/src/main/java/com/bladderdiary/app/data/drive/`
- `app/src/main/java/com/bladderdiary/app/presentation/pin/`
- `app/src/main/java/com/bladderdiary/app/presentation/navigation/AppNavGraph.kt`
- `app/src/main/java/com/bladderdiary/app/presentation/main/`

## 문서 갱신 규칙

- PIN 정책이나 잠금 해제 흐름이 바뀌면 설계 문서와 테스트 범위를 함께 갱신한다.
- 백업 암호화 형식, 백업 키 보관 방식이 바뀌면 `design-docs/google-drive-backup-restore.md`와 사용자 안내 문구, `../PRIVACY_POLICY.md`를 함께 점검한다.
- 비밀값 저장 위치나 릴리즈 서명 방식이 바뀌면 `product-specs/configuration-reference.md`도 함께 갱신한다.

## 현재 방향

- 앱에는 로그인, 세션, 개발자 서버가 없다. 앱이 외부와 통신하는 곳은 사용자가 시작한 Google Drive 백업/복원과 자동 백업뿐이다.
- PIN은 기기 안의 잠금 기능이다. PIN 해시와 솔트만 DataStore에 저장하고, 앱을 새로 시작하면 항상 잠긴 상태로 시작한다.
- 계정이 없어서 PIN만 따로 재설정할 수 없다. `PIN 분실`은 확인 후 앱 데이터 초기화로 이어진다. PIN만 지우면 누구나 잠금을 풀 수 있기 때문이다. 1.0.x에서는 PIN 재설정이 로그아웃을 함께 해서 다시 로그인해야 했다.
- 1.0.x 데이터 이관이 끝나기 전에는 화면을 만들지 않는다. 그래서 계정별 PIN 키가 공통 키로 옮겨지기 전에 PIN이 "없음"으로 보여 잠금을 건너뛰는 일이 없다.
- 앱 데이터 초기화는 백업 작업을 취소하고, Drive 권한 연결을 해제(`AuthorizationClient.revokeAccess`)한 뒤 DB, PIN, 백업 키, 백업 설정, 기록 입력 기본값, 안내 확인 상태를 지운다. Drive 권한 해제는 실패해도 초기화를 막지 않는다. 이미 만든 Drive 백업과 백업 파일은 지우지 않는다.
- Google Drive 백업 암호화는 PIN과 분리된 백업 전용 비밀번호를 사용한다. 백업 비밀번호를 잊으면 복원할 방법이 없다.
- 백업 파일 헤더와 파일명에는 기록 수, 날짜 범위, 메모, 배뇨량, 절박감 같은 민감 건강정보를 넣지 않는다. v2 헤더의 백업 키 식별자는 무작위 값(1.0.x에서 이관한 기기는 예전 계정 식별자)이다.
- Google Drive 권한은 사용자가 백업/복원 작업을 명시적으로 시작할 때 `AuthorizationClient`로 요청하며, `drive.appdata` scope만 사용한다.
- 자동 백업용 backup DEK는 Android Keystore로 감싼 뒤 DataStore에 보관하고, Drive access token은 장기 저장하지 않는다.
- 복원 미리보기는 백업 비밀번호로 payload 복호화와 validation이 끝난 뒤에만 기록 수와 생성 시각을 보여준다.
- 1.0.x 이관은 세션 토큰, E2EE 로컬 키, 동기화 설정 DataStore 파일과 E2EE Keystore 별칭을 지운다.
- 1.0.x 시절 Supabase 서버에 남은 데이터는 외부 정리 런북(`exec-plans/active/vc-36-supabase-removal-external-cleanup.md`)에 따라 프로젝트 삭제로 파기한다.
- `local.properties`와 개인 SDK/서명 정보는 버전 관리에 포함하지 않는다.

## 1.0.x Supabase 운영 보안 점검 기록

아래는 1.0.x 운영 당시의 점검 기록이다. 1.1.0부터 앱은 Supabase를 쓰지 않으며, 서버 데이터는 프로젝트 삭제로 파기할 예정이다.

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
