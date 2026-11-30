# ADR-0001: GA4 BigQuery export 는 결제 없는 샌드박스에 두고, 59일 만료 + 주간 요약 마트로 장기 보관한다

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-11-30 |
| 도메인 | common |
| 관심사 | 관측성 (데이터 파이프라인) |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 참고 |
| 관련 이슈 | — |

## Context — 무엇이 문제였나

- GA4 → BigQuery export(`datedate-analytics.analytics_516824378`, asia-northeast3)는 2026-05-09 부터 쌓였지만
  **2026-08-07 테이블이 마지막**이었다. GA4 화면에는 그 뒤로도 주 900명대 사용자가 들어오고 있었다.
- `region-asia-northeast3.INFORMATION_SCHEMA.JOBS_BY_PROJECT` 확인 결과 2026-08-08 23:45 UTC 부터 11-30 까지
  `firebase-measurement@system.gserviceaccount.com` 의 LOAD 작업 **1,554건이 전부 `billingNotEnabled`** 로 실패했다.
  메시지: *Datasets must have a default expiration time and default partition expiration time of less than 60 days while in sandbox mode.*
- 원인: GCP 무료 체험(결제 계정) 종료로 프로젝트가 **샌드박스**(결제 미연결)로 떨어졌는데, 데이터셋은 체험 기간에
  "만료되지 않음"으로 만들어져 샌드박스 조건을 어겼다. GA4 export 는 소급 적재를 하지 않으므로 08-08~11-29 는 BigQuery 에서 영구 결측이다.
- GA4 이벤트 데이터 보관 기간도 기본값 2개월이라, 탐색 분석에서도 이벤트 단위 데이터가 빠르게 사라지고 있었다.
- 사용자 제약: **무료 플랜을 벗어나지 않는다.**

## Decision — 무엇을 골랐나

샌드박스를 유지하고, 원시 export 는 59일 롤링으로 받아들이되 일 단위 요약을 별도 마트에 주기적으로 다시 만들어 장기 보관한다.

- `ALTER SCHEMA analytics_516824378 SET OPTIONS (default_table_expiration_days = 59, default_partition_expiration_days = 59)`
  — 새로 생기는 `events_*`/`pseudonymous_users_*` 만 59일 뒤 삭제. 기존 91일치(05-09~08-07)는 만료 없음 그대로.
- 마트 데이터셋 `datedate_mart`(같은 리전, 기본 만료 59일)에 `daily_events`(일×이벤트 이름)·`daily_sessions`
  (일×랜딩 유형×최초 유입 소스) 두 테이블. 갱신 SQL 은 `src/main/resources/warehouse/mart-refresh.sql` 하나가 원천.
- 갱신은 `CREATE OR REPLACE TABLE … AS (새로 집계 ∪ 기존 마트 중 원시가 사라진 날짜)` — 다시 만들 때마다 만료 시계가 리셋된다.
- 실행 주체는 앱(`WarehouseScheduler`, 매주 월 12:40 KST). BigQuery 예약 쿼리는 샌드박스에서
  "Billing is disabled for this project" 로 생성이 거부돼 쓸 수 없다.
- GA4 이벤트 데이터 보관 2개월 → 14개월(무료 최대).

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 기각 이유 |
|---|---|---|
| 결제 계정 연결(종량제) | 만료 제약·예약 쿼리 해제. 현재 규모(80MB, 쿼리 30MB/회)면 실비용 사실상 0 | 사용자 제약 "무료 플랜 유지" 위반. 실수로 큰 쿼리·스트리밍을 켜면 과금 위험 |
| 예약 쿼리로 마트 갱신 | 앱 코드 불필요 | 샌드박스에서 생성 거부 (실측) |
| 수동 월 1회 갱신 | 코드 불필요 | 59일 안에 한 번이라도 빠지면 마트 소실. 앱 경로가 꺼져 있을 때의 비상 수단으로만 남긴다 |
| **59일 만료 + 앱이 주간 CTAS 로 마트 재생성 (선택)** | 무료 범위, 원시 59일 + 요약 무기한 | 마트는 일 단위 요약뿐 — 이벤트 단위 장기 분석은 GA4 탐색(14개월)으로 대체 |

## Consequences — 영향

- **긍정:** GA4 export 재개(다음 날부터 `events_*` 생성). 마트에 2026-05-09~08-07 요약이 이미 들어 있다.
- **부정:** 원시 이벤트는 59일만 남는다. 마트 갱신이 59일 넘게 멈추면 마트 테이블 자체가 만료된다 —
  `warehouse.enabled=false` 인 동안은 수동으로 `mart-refresh.sql` 을 콘솔에서 돌려야 한다.
- **부정:** 2026-08-08~11-29 는 BigQuery 원시·마트 모두 결측(GA4 표준 보고서 집계는 남아 있음).
- **후속:** 앱 실행 경로와 도메인 스냅샷은 [0002](0002-domain-snapshot-export-without-pii.md), 이벤트 수집 정정은
  [0003](0003-gtm-business-event-mapping.md).

## References

- 갱신 SQL: `src/main/resources/warehouse/mart-refresh.sql`
- 실행: `src/main/java/me/singingsandhill/calendar/datedate/infrastructure/warehouse/WarehouseScheduler.java`
- 진단·현황: `docs/data-analysis/01-current-state.md` §7
