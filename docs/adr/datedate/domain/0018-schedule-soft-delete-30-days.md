# ADR-0018: 일정 삭제 30일 보관·되돌리기

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-25 |
| 도메인 | datedate |
| 관심사 | 도메인 모델 / 데이터 보관 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 269 |
| 관련 | [0011 일정 설명](0011-schedule-description.md)·[0017 편집 모드](0017-edit-mode-rename-delete.md) 의 링크 공개 모델을 따름 |

## Context — 무엇이 문제였나

- 대시보드의 "삭제" 는 로그인 없이 누구나 누를 수 있고, 참여자·날짜·투표까지 바로 영구 삭제됐다.
- 주최자 본인의 실수도 되돌릴 방법이 없었다.

## Decision — 무엇을 골랐나

1. **소프트 삭제:** `deletedAt`·`deletedOwnerId`(둘 다 nullable) 를 남기고 `owner` 를 비운다. 참여자·투표는 그대로 둔다.
2. **되돌리기:** `POST /api/owners/{ownerId}/schedules/deleted/{scheduleId}/restore`. 대시보드 아래 접힌 "최근 삭제한 일정" 에서 누른다. 삭제한 일정이 없으면 이 구역을 그리지 않는다.
3. **같은 달 충돌:** 그 달에 새 일정이 있으면 409 `SCHEDULE_RESTORE_CONFLICT`. 합치거나 덮어쓰지 않는다.
4. **영구 삭제:** 30일(`DeletedSchedule.RETENTION_DAYS`)이 지나면 `DeletedScheduleCleanupScheduler` 가 매일 04:20 KST 에 지운다.
5. **권한:** 링크 공개 모델 그대로. 대시보드를 여는 누구나 되돌릴 수 있다.

## Rationale — 왜 이 선택인가

| 대안 | 기각 이유 |
|---|---|
| 로그인한 주최자만 삭제 | 로그인 없이 쓰는 대다수가 자기 일정을 못 지운다 |
| 삭제 플래그만 두고 `owner` 유지 | 유니크 제약 `(owner_id, year, month)` 때문에 같은 달을 다시 만들 수 없다. `ddl-auto: update` 는 기존 제약을 고치지 못한다 |
| 삭제 때 별도 보관 테이블로 이동 | 하위 테이블 5개를 함께 옮기고 되돌려야 해 실패 지점이 는다 |

## Consequences — 영향

- **긍정:** 실수나 남이 누른 삭제를 30일 안에 되돌린다. 삭제한 달에 새 일정을 바로 만들 수 있다.
- **부정:** 링크를 아는 누구나 되돌리기도 할 수 있다. 되돌리려면 그 달의 새 일정을 먼저 지워야 한다.
- `owner` 를 거치지 않는 조회·집계는 삭제분을 직접 빼야 한다(`countByScheduleDeletedAtIsNull` 등). 새 쿼리를 넣을 때 확인한다.
- 이 버전에서 이전 버전으로 롤백하면 보관 중인 일정은 `owner` 가 비어 있어 이전 코드에서 읽을 때 오류가 날 수 있다.
- 개인정보처리방침·약관·FAQ 의 삭제 설명을 "30일 보관 뒤 영구 삭제" 로 고쳤다. 기간을 바꾸면 함께 고친다.
- **회귀 가드:** `ScheduleRestoreIntegrationTest`.
