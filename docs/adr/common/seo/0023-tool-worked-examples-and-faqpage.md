# ADR-0023: 도구 3종 계산 예시 섹션과 FAQPage 구조화 데이터

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-20 |
| 도메인 | common (datedate 도구 화면) |
| 관심사 | SEO, AdSense "가치가 별로 없는 콘텐츠" 대응 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 254 |
| 관련 | [ADR-0020](0020-tools-suite-and-staged-guide-rollout.md), [ADR-0022](0022-updates-page-and-guide-faqpage.md) |

## Context — 무엇이 문제였나

- 2026-12-20 라이브 감사: 검색 유입이 가장 많은 도구 3종(`/tools/date-diff`·`/tools/d-day`·`/tools/split-bill`)의
  `<main>` 텍스트는 1,500~1,650자로 가이드(약 3,300자)의 절반. 심사관이 검색으로 먼저 들어올 가능성이 큰 페이지다.
- 세 페이지 모두 화면 FAQ 는 있지만 JSON-LD 는 WebApplication + BreadcrumbList 뿐이었다(가이드는 0022 로 FAQPage 추가).
- 계획 문서 원칙: 분량 늘리기 금지 — 덧붙이는 글은 그 도구로만 얻는 구체적인 값이어야 한다.

## Decision — 무엇을 골랐나

1. **계산 예시 섹션** — FAQ 앞에 고정 날짜·금액으로 계산한 예시(date-diff 3·d-day 3·split-bill 2)를 둔다.
   날짜는 '오늘' 에 따라 바뀌지 않는 2026-12~2029 고정값. 각 예시의 '이 예시로 계산' 버튼(`.tool-example-btn`, data 속성)은
   계산기에 같은 값을 넣고 기존 렌더 함수(`calculateDiff`·`renderDDay`·`renderPrepTimeline`·`renderSplitUI`)를 호출한다.
   새 CSS 없음(기존 `.tool-content`·`.btn`).
2. **FAQ 보강** — 도구 규칙에서 생기는 실제 질문만 추가: 양 끝 포함 일수·개월 근사(date-diff), 2월 29일 1주년·아기 백일(d-day),
   부분 부담·입력 한도(split-bill). 문항 수 date-diff 3→5, d-day 4→6, split-bill 4→6.
3. **FAQPage** — `SeoService.buildToolSeo` 에 FAQ 접두사·문항 수를 받는 오버로드를 두고, 화면과 같은 메시지 키로 FAQPage 를
   배열 끝에 붙인다. 문항 수 상수(`DATE_DIFF_FAQ_COUNT` 등) = 템플릿 `#numbers.sequence` 상한. 한국 공휴일 도구는 범위 밖.
   → 2026-12-25 확장: `/tools/korean-holidays` 도 화면 FAQ 4문항(`KOREAN_HOLIDAYS_FAQ_COUNT`)으로 FAQPage 를 낸다. 계산 예시는 추가하지 않았다.

## Rationale — 왜 이 선택인가

| 대안 | 판정 |
|---|---|
| 설명 문단 추가 | 분량만 늘고 검색 의도에 답하지 않음 — 계획 문서 §4 위반 |
| 오늘 기준 동적 예시 | 매일 바뀌어 색인 내용이 흔들림, 검증 어려움 |
| **고정 예시 + 버튼 + FAQPage (선택)** | 도구 규칙(종료일 미포함·1일 포함·사람별 합계 올림)을 실제 값으로 보여 주고, 숫자는 테스트가 재계산 |

## Consequences — 영향

- **긍정:** 회귀 가드 `ToolExamplesAndFaqTest` — 화면 FAQ 수 = FAQPage Question 수(ko/en), 예시 버튼 수,
  본문 숫자를 `KoreanPublicHolidays`·`java.time`·100원 올림으로 다시 계산해 대조. `StructuredDataVisibilityTest` 가 FAQ 가시성 확인.
- **부정:** 예시 문구와 JS 예시 값(`SPLIT_EXAMPLES`, data 속성)이 두 곳에 있다 — 숫자는 테스트가 메시지를 검증하지만 버튼 값은 검증하지 않는다.
- 2028년 공휴일이 추가돼도 예시는 2026~2027 범위라 영향 없음.
