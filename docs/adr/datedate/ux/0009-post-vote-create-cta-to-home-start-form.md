# ADR-0009: 투표 후 만들기 카드는 홈 시작 폼으로 + 생성 이벤트에 entry_point

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-20 |
| 도메인 | datedate |
| 관심사 | UX / 공유·성장, 분석 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 257 |
| 대체 | [0008](0008-schedule-kakao-share-summary-and-create-prompt.md) Decision 5 의 "헤더의 일정 만들기 모달을 연다" |

## Context — 무엇이 문제였나
- 0008 의 만들기 카드는 일정 화면의 생성 모달(`create-schedule-modal.js`)을 열었다. 이 모달은 화면의 주최자 ID(`SCHEDULE_DATA.ownerId`)로 일정을 만든다.
  참여자가 누르면 자기 페이지가 아니라 **주최자 밑에** 새 달 일정이 생기고(같은 달이면 중복 오류), `markOwnedSchedule(주최자 ID)` 로 이 기기가 주최자로 표시돼
  카드가 다시 안 뜨고 `is_owner` 측정도 틀어진다.
- 0008 이 정한 측정 "CTA 클릭→생성" 을 볼 수단이 없었다. `schedule_created` 에 어디서 시작했는지가 없고, 운영 GTM 정규식에는 `create_cta_*` 도 빠져 있었다(2026-12-20 GTM 버전 5 로 추가).

## Decision — 무엇을 골랐나
1. 카드의 "새 일정 만들기" 는 홈 시작 폼(`/#start-form`, `localeUrl` 유지)으로 보낸다. 참여자는 자기 ID 로 페이지를 만든 뒤 일정을 만든다.
2. 카드 클릭 때 `sessionStorage` `dd_create_entry_point = post_vote_cta` 를 남기고(`DDAnalytics.setCreateEntryPoint`), 같은 탭에서 처음 일어나는
   `schedule_created`(대시보드 모달·`schedule/create.html` 두 곳)에 `entry_point` 로 실은 뒤 지운다(`takeCreateEntryPoint`). 값이 없으면 `entry_point: undefined` 로 push 해 GTM 데이터 모델의 이전 값을 지운다.
3. GTM: `DLV - entry_point` 변수와 GA4 태그 매개변수 `entry_point` 를 `business-events-import.json` 에 추가. GA4 맞춤 측정기준 `entry_point`(이벤트 범위) 등록.

## Consequences
- 헤더의 "일정 만들기" 는 일정 화면에서 여전히 주최자 ID 모달을 연다 — 주최자 본인 사용을 전제한 기존 동작이라 이번 범위 밖(보고만).
- 표시는 탭 단위라 카드를 누르고 같은 탭에서 한참 뒤 만든 일정도 `post_vote_cta` 로 잡힌다. 다른 탭·기기에서 만든 일정은 잡히지 않는다(과소 집계).
- 홈 시작 폼 → 대시보드 → 모달까지 단계가 늘어 클릭 대비 생성률이 모달보다 낮게 보일 수 있다. 대신 생성된 일정이 실제로 참여자의 것이다.

## Alternatives
- 모달 유지 + entry_point 만 추가: 귀속은 되지만 참여자 일정이 주최자 밑에 생기는 문제가 남는다 — 기각.
- 카드 전용 ID 입력 모달: 홈 폼(랜덤 ID·중복 검사·카카오 로그인 연결)을 복제해야 한다 — 기각.
