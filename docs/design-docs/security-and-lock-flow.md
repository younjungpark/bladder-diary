# Security And Lock Flow

## 목적

이 문서는 로그인, 계정 전환 보호, PIN 잠금, 클라우드 기록 E2EE 비밀문구 흐름을 설명한다.

## 핵심 구성요소

- `data/remote/SessionStore.kt`
- `data/remote/PinStore.kt`
- `data/repository/AuthRepositoryImpl.kt`
- `data/repository/LockRepositoryImpl.kt`
- `data/repository/E2eeRepositoryImpl.kt`
- `data/security/PinCrypto.kt`
- `data/security/MemoCrypto.kt`
- `presentation/auth/`
- `presentation/pin/`
- `presentation/e2ee/`

## 기본 흐름

1. 사용자는 Supabase Auth를 통해 Google, Kakao 또는 확인된 이메일/비밀번호로 로그인한다.
2. 세션 정보와 remembered account가 로컬에 저장된다.
3. 기존 계정이 남아 있으면 account switch guard가 다른 계정 로그인 전 명시적 허용을 요구한다.
4. PIN이 설정되어 있으면 앱 잠금 해제에 로컬 PIN 검증이 필요하다.
5. 클라우드 기록 E2EE가 켜져 있으면 정확한 배뇨 시각, 배뇨량, 절박감, 요실금 여부, 야간뇨 여부, 메모는 업로드 전에 하나의 기록 본문 페이로드로 암호화되고, 읽을 때 로컬에서 복호화된다.

## 설계 메모

- OAuth 설정 기준은 `../product-specs/oauth-configuration.md`를 따른다.
- 이메일 확인과 비밀번호 복구는 OAuth와 같은 앱 callback을 사용하되 callback type을 구분한다.
- recovery session은 새 비밀번호 저장 전까지 일반 세션으로 승격하지 않는다.
- 확인된 동일 이메일의 identity 자동 연결은 Supabase 정책에 맡기며 앱은 manual linking을 제공하지 않는다.
- PIN은 로컬 잠금 기능이며, 원격 인증 정보와 별개다.
- 클라우드 동기화는 E2EE 설정 또는 잠금 해제 후에만 켤 수 있으며 사용자가 직접 비밀문구를 관리한다.
- 원격 E2EE 상태 조회가 네트워크 오류로 실패한 경우에는 `미설정`으로 추정하지 않는다. 상태를 `확인되지 않음`으로 유지하고 사용자가 다시 조회할 수 있게 한다.
- 이미 확인된 E2EE 상태와 로컬 잠금 해제 키는 후속 동기화의 일시적인 네트워크 실패만으로 초기화하지 않는다.
- Supabase에는 날짜, 계정/기록 식별자, 삭제/동기화 메타데이터가 남을 수 있다.
- 비밀문구나 서명 정보는 저장소에 커밋하지 않는다.

## 검증 포인트

- 계정 전환 보호가 의도대로 동작하는지
- PIN 오입력 잠금과 해제 흐름이 정상인지
- E2EE 활성화 후 기존 평문 클라우드 기록 재업로드와 복호화가 정상인지
- E2EE 원격 상태 조회 실패가 새 비밀문구 설정 화면으로 잘못 이어지지 않는지
