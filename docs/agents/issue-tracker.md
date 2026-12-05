# 이슈 트래커: Linear

이 저장소의 이슈와 명세는 Linear 워크스페이스의 **VibeCoding 팀(키 `VC`)**에 둔다. GitHub Issues(`younjungpark/bladder-diary`)는 기본 트래커가 아니다. 모든 작업은 Linear MCP 도구(`mcp__claude_ai_Linear__*`)로 한다. Orca 환경에서는 `orca-linear` 스킬도 쓸 수 있다.

`VC` 팀은 여러 프로젝트(Monatendard, KADA 등)가 함께 쓰므로, 이 앱의 이슈는 항상 `BladderDiary` 라벨로 구분한다.

## 규칙

- **이슈 만들기**: 먼저 `list_issues`(team `VC`, label `BladderDiary`, `query`)로 중복을 확인한다. 그다음 `save_issue`에 `team: "VC"`, 제목, 본문, `labels`를 넘긴다. `labels`에는 `BladderDiary`를 반드시 넣고, 유형 라벨(`Bug`, `Feature`, `Improvement`)을 함께 붙인다. 제목은 `[BladderDiary] ...` 접두어로 시작하고 한글로 쓴다.
- **이슈 읽기**: 본문은 `get_issue`(예: `VC-26`)로 읽고, 토론은 `list_comments`로 읽는다.
- **이슈 목록**: `list_issues`에 `team: "VC"`, `label: "BladderDiary"`를 넘기고 필요하면 `state`와 다른 `label` 필터를 더한다. 결과가 여러 페이지면 `cursor`로 이어서 읽는다.
- **하위 이슈**: `save_issue`에 `parentId: "VC-<n>"`를 넘긴다.
- **댓글**: `save_comment`.
- **라벨 붙이기/떼기**: `save_issue`의 `addLabels` / `removeLabels`를 쓴다. `labels`는 전체 라벨 집합을 바꾸므로 부분 변경에는 쓰지 않는다.
- **닫기**: 완료는 `state: "Done"`, 처리하지 않기로 한 이슈는 `state: "Canceled"`, 중복은 `duplicateOf`를 쓴다. 이유는 먼저 댓글로 남긴다.
- **상태**: `Backlog`, `Todo`, `In Progress`, `In Review`, `Done`, `Canceled`, `Duplicate`.

## 커밋과 계획 문서 연결

커밋 메시지와 `docs/exec-plans/` 문서에서는 이슈를 `VC-<n>` 식별자로 참조한다.

## 스킬이 "이슈 트래커에 게시"하라고 할 때

위 규칙대로 `VC` 팀에 `BladderDiary` 라벨을 붙여 Linear 이슈를 만든다.

## 스킬이 "관련 티켓을 가져오라"고 할 때

위 **이슈 읽기** 방식으로 읽는다.

## Wayfinding 작업

`/wayfinder`가 쓴다. **맵**은 하나의 부모 이슈이고, 티켓은 그 **하위 이슈**다.

- **맵**: `BladderDiary`와 `wayfinder:map` 라벨을 붙인 이슈 하나. 본문에 Notes / Decisions-so-far / Fog를 둔다.
- **하위 티켓**: `parentId`로 맵에 연결한 이슈. 라벨은 `BladderDiary`와 `wayfinder:<type>`(`research`/`prototype`/`grilling`/`task`)이다. 티켓을 맡으면 담당자를 지정한다.
- **차단 관계**: Linear 기본 이슈 관계를 쓴다. `save_issue`의 `blockedBy` / `removeBlockedBy`로 관리한다.
- **다음 작업 고르기(frontier)**: `list_issues`에 `parentId: <맵>`과 열린 상태 필터를 넘긴다. 열린 차단 이슈가 있거나 담당자가 있는 이슈는 뺀다. 남은 것 중 맵 순서상 첫 번째를 고른다.
- **맡기**: `save_issue`에 `assignee: "me"`를 넘긴다. 이 세션의 첫 쓰기 작업이다.
- **해결**: 답을 `save_comment`로 남기고, `state: "Done"`으로 바꾼 뒤, 맵의 Decisions-so-far에 요지와 링크를 덧붙인다(`patch` 사용).

`wayfinder:*` 라벨은 처음 쓸 때 `VC` 팀에 만든다.
