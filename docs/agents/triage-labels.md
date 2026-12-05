# 트리아지 라벨

스킬은 다섯 가지 표준 트리아지 역할로 말한다. 이 파일은 각 역할을 Linear `VC` 팀에서 실제로 쓰는 라벨이나 상태에 연결한다.

| mattpocock/skills 역할 | 우리 트래커의 값 | 의미 |
| --- | --- | --- |
| `needs-triage` | 라벨 `needs-triage` | 메인테이너가 검토해야 하는 이슈 |
| `needs-info` | 라벨 `needs-info` | 보고자의 추가 정보를 기다리는 이슈 |
| `ready-for-agent` | 라벨 `ready-for-agent` | 명세와 테스트 경계가 확정되어 에이전트가 바로 구현할 수 있는 이슈 |
| `ready-for-human` | 라벨 `ready-for-human` | 사람이 직접 구현해야 하는 이슈 |
| `wontfix` | **상태** `Canceled` (라벨 아님) | 처리하지 않을 이슈 |

스킬이 어떤 역할을 언급하면(예: "AFK-ready 트리아지 라벨을 붙여라") 이 표의 값을 쓴다. `wontfix`는 라벨을 붙이지 않는다. 이유를 댓글로 남기고 `save_issue`에서 `state: "Canceled"`로 바꾼다.

트리아지 라벨은 항상 `BladderDiary` 라벨과 함께 쓴다.

실제로 쓰는 값이 바뀌면 "우리 트래커의 값" 열을 고친다.
