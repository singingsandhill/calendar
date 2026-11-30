# ADR-0002: 도메인 DB 는 일정 단위 집계 스냅샷만, GCS·SDK 없이 BigQuery REST 로 직접 적재한다

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-11-30 |
| 도메인 | common (구현은 datedate 인프라) |
| 관심사 | 관측성 (데이터 파이프라인), 데이터 보호 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 참고 |
| 관련 이슈 | — |

## Context — 무엇이 문제였나

- GA4 이벤트만으로는 "초대받은 사람이 실제로 날짜를 저장했나, 투표까지 갔나" 같은 결과를 볼 수 없다.
  5~8월 세션의 80%가 공유 링크로 일정 페이지에 바로 들어오는데(BigQuery 실측), 그 뒤 행동은 fetch 기반이라 자동 수집에 안 잡힌다.
- 기존 백로그(04-todo P1-1)는 GCS JSONL → 외부 테이블 경로였지만 GCS 는 결제 계정이 필요하다 — [0001](0001-ga4-bigquery-sandbox-pipeline.md) 의 샌드박스 유지와 충돌.
- 운영 DB 는 H2 파일이라 CDC(Datastream)도 불가.
- 도메인 테이블에는 참여자·투표자 이름(`participants.name`, `*_votes.voter_name`), 자유 텍스트(장소·메뉴 이름, 메뉴 URL, 일정 설명),
  사람 이름일 수 있는 owner 슬러그가 있다.
- 이 세션 환경은 Maven Central 에 닿지 않아 새 의존성(google-cloud-bigquery)을 받아 빌드·검증할 수 없었다.

## Decision — 무엇을 골랐나

일정 1행 = 집계 숫자만 담은 스냅샷을 매일 BigQuery 멀티파트 업로드 적재 작업으로 올린다. 새 라이브러리는 들이지 않는다.

- 행 형태 `ScheduleSnapshotRow`: schedule_id, owner_id_hash(SHA-256 hex — 브라우저 `DDAnalytics.sha256Hex` 와 같은 값),
  연·월·주 모드·생성 시각, 설명 유무, 참여자 수·날짜 저장한 참여자 수·마지막 갱신, 장소/메뉴/시간 후보 수와 각 표 수.
  **이름·URL·설명 본문·owner 원문은 SELECT 도 하지 않는다** (`ScheduleSnapshotReaderTest` 가드).
- 테이블은 `datedate_mart.schedule_snapshot_YYYYMMDD`(KST 날짜) — 날마다 새 테이블이라 샌드박스 59일 만료와 맞물려 최근 59일 이력이 자연히 남는다.
- 인증: 서비스 계정 JSON 키 → JWT-bearer(RFC 7523) 를 기존 의존성 `com.auth0:java-jwt` RS256 으로 서명 → 액세스 토큰.
  HTTP 는 Spring `RestClient`, JSON 은 기존 `jackson-databind`.
- 작업은 제출만 하고 완료를 기다리지 않는다(공용 스케줄러 풀 4스레드를 트레이딩·주식 루프와 공유). 제출 응답의 `errorResult` 만 본다. fail-soft(WARN).
- `warehouse.enabled` 기본 false. 키 파일은 첫 토큰 요청 때 읽어 경로가 틀려도 부팅·배포 헬스 게이트에 영향이 없다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 기각 이유 |
|---|---|---|
| GCS JSONL + 외부 테이블 (기존 백로그) | 표준 경로 | GCS 에 결제 계정 필요 |
| google-cloud-bigquery SDK | 코드 짧음 | 의존성 트리가 크고, 이 환경에서 받아 검증 불가 |
| 원본 테이블 그대로 미러링 | 분석 자유도 최대 | 이름·자유 텍스트가 Google 쪽으로 나간다 |
| **집계 스냅샷 + REST 직접 적재 (선택)** | 무료·PII 없음·의존성 0 | 행 단위 분석(참여자별 패턴)은 불가 — 필요해지면 해시·버킷화 범위를 별도 ADR 로 |

## Consequences — 영향

- **긍정:** GA4 `schedule_id` 이벤트와 DB 결과(참여·저장·투표)를 조인할 수 있다.
- **부정:** 서비스 계정 키라는 비밀이 하나 늘었다 — 서버 `./data/secrets/` 등 이미지 밖에 두고 `WAREHOUSE_CREDENTIALS_FILE` 로 가리킨다.
- **부정:** 멀티파트 업로드는 작은 페이로드용이다. 일정 수가 수만 건으로 늘면 재개 가능 업로드로 바꿔야 한다.
- **부정:** 적재 실패는 다음 날까지 로그·작업 기록으로만 보인다(완료 대기 없음).
- **후속:** 마트 주간 갱신도 같은 클라이언트로 실행한다([0001](0001-ga4-bigquery-sandbox-pipeline.md)).

## References

- 코드: `src/main/java/me/singingsandhill/calendar/datedate/infrastructure/warehouse/`
- 설정: `application.yaml` `warehouse.*`
- 테스트: `src/test/java/me/singingsandhill/calendar/datedate/infrastructure/warehouse/`
