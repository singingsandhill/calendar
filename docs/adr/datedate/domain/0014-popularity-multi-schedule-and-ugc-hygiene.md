# ADR-0014: 인기 순위 노출 기준 강화 — 다중 일정(≥2) · 외부 UGC URL 비노출 · 영문 로케일 분리

| 항목 | 값 |
|---|---|
| 상태 | Accepted — [ADR 0006](0006-popularity-exposure-criteria.md) 의 노출 기준을 확장·강화 |
| 날짜 | 2026-11-23 |
| 도메인 | datedate |
| 관심사 | 도메인 모델 / 콘텐츠 품질 |
| 관련 ADR | [datedate/domain/0006](0006-popularity-exposure-criteria.md) (최소 2표 + 블록리스트), [datedate/domain/0012](0012-popularity-order-votes-first.md) (표수 우선 정렬), [datedate/domain/0013](0013-meetup-data-report.md) (모임 데이터 리포트) |
| 관련 문서 | [AdSense 기준선 2026-11-23](../../../audit/adsense-baseline-2026-11-23.md) |

## Context — 무엇이 문제였나

- [ADR 0006](0006-popularity-exposure-criteria.md) 은 집계 합산 `totalVotes >= 2` 와 비속어 11단어 블록리스트만 요구했다.
- 2026-11-23 라이브(`datedate.site/` 및 `/insights/trends`) 실측에서 다음 3가지 품질·프라이버시 결함이 확인됐다:
  1. **단일 일정 집중 투표 노출:** 한 모임 안에서 4~8명이 투표한 사적 장소(`베니네집 (판교)` 8표), 오타(`고기?` 5표, `회?` 4표), 특정 소규모 상호명이 전체 서비스 인기 TOP 10 과 홈페이지에 그대로 노출됐다.
  2. **미검증 외부 UGC 링크 노출:** 메뉴 등록 시 사용자가 붙인 외부 단축 URL(`https://naver.me/...` 등)이 홈페이지와 `/insights/trends` 에 `<a target="_blank">` 로 직접 렌더링됐다.
  3. **영문 페이지 내 한글 UGC 혼재:** `/?lang=en` 과 `/insights/trends?lang=en` 영문 페이지에 한글 장소·메뉴 목록(`강남`, `홍대`, `곱창`, `고기?`)이 그대로 출력됐다.

## Decision — 무엇을 골랐나

`PopularityService` 의 공개 인기 순위 노출 기준을 강화하고, 영문 뷰에서는 한글 UGC 인기 순위 블록을 숨긴다.

- **다중 일정 하한(`MIN_DISTINCT_SCHEDULES = 2`):** 서로 다른 `scheduleId` 2개 이상에서 등장하고 총합 `totalVotes >= 2` 인 항목만 공개 인기 순위에 노출한다(`scheduleId == null` 은 유효 일정으로 세지 않는다).
- **이름 정규화:** 집계 키 생성 시 `name.trim().toLowerCase()` 를 적용하고 표시 이름도 `trim()` 해 앞뒤 공백 차이로 인한 중복 분리를 막는다.
- **공개 인기 순위 외부 URL 비노출:** `PopularityService` 는 `PopularItemDto.url` 을 항상 `null` 로 반환해 홈·`/insights/trends` 에 사용자 입력 외부 링크를 렌더하지 않는다(개별 일정 페이지의 `MenuResponse.url` 은 그대로 유지).
- **영문 로케일 한글 UGC 분리:** `index.html` 과 `insights/trends.html` 에서 `#locale.language != 'en'` 일 때만 인기 장소·메뉴 UGC 블록을 렌더한다(영문 `/insights/trends?lang=en` 은 다국어 번역된 모임 데이터 리포트·이용 현황만 표시).
- `/insights/trends` 의 "순위 계산 방식" 설명(`insights.trend.desc`, ko/en)을 실제 다중 일정·표수 기준과 일치시킨다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 채택/기각 |
|---|---|---|
| `MIN_DISTINCT_SCHEDULES = 3` 이상 | 노이즈 제거는 더 강하지만 현재 DB 메뉴 176건 규모에서 메뉴 TOP 전체가 비어 `/insights/trends` 의 `hasData` 와 콘텐츠가 과도하게 축소될 위험 | 기각(현 표본 규모) |
| **(선택) `MIN_DISTINCT_SCHEDULES = 2` + URL 비노출 + en 분리** | 단일 일정 사적 장소·오타·소규모 상호를 100% 차단하면서도 범용 인기 항목(`강남`, `홍대`, `곱창`, `치킨` 등)은 유지 | 채택 |
| 수동 화이트리스트/관리자 큐레이션 | 정확하지만 1인 운영 유지비 과다 | 기각 |

## Consequences — 영향

- **긍정:** 단일 모임의 사적 장소명·물음표 오타·외부 `naver.me` UGC 링크가 홈과 인사이트에서 제거되며, 영문 페이지의 한글 혼재가 해소된다.
- **부정:** 1개 일정에서만 등장한 신규 유행 장소·메뉴는 다른 일정에서도 등장할 때까지 공개 랭킹에 오르지 않는다(의도된 보수화).
- **후속:** 메뉴·장소 표본이 크게 늘어나면 `MIN_DISTINCT_SCHEDULES` 상향(예: 3)을 재검토한다.
- **회귀 가드:** `PopularityServiceTest`(단일 일정 8표 제외, 2일정 합산 통과, 공백 trim 정규화, 외부 URL null), `HomeControllerTest`(en 홈 popular 섹션 미노출), `InsightsMeetupReportRenderingTest`(en 인사이트 한글 UGC 미노출·리포트 유지).

## References

- `src/main/java/me/singingsandhill/calendar/datedate/application/service/PopularityService.java`
- `src/main/resources/templates/index.html`, `src/main/resources/templates/insights/trends.html`
- `src/test/java/me/singingsandhill/calendar/datedate/application/service/PopularityServiceTest.java`
