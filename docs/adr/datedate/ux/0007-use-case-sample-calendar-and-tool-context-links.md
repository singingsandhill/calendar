# ADR-0007: 활용 사례 읽기 전용 예시 달력 임베드 및 도구→색인 콘텐츠 맥락 링크

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-11-27 |
| 도메인 | datedate |
| 관심사 | UX / 프론트 |
| 관련 ADR | [datedate/ux/0004](0004-ten-color-participant-palette.md) (10색 팔레트), [datedate/ux/0005](0005-wcag-aa-color-tokens.md) (WCAG AA 색 토큰), [datedate/ux/0006](0006-schedule-action-hierarchy-sticky-save.md) (일정 페이지 액션 위계) |
| 관련 문서 | [AdSense 기준선 2026-11-23](../../../audit/adsense-baseline-2026-11-23.md) |

## Context — 무엇이 문제였나

- 90일 GA4 기준선에서 전체 조회수의 82.9%가 동적 일정/대시보드(`noindex` 도구 화면)에 머무는 반면, 공개 색인 페이지(`/guides`, `/use-cases`, `/tools/date-diff`, `/insights/trends`)는 합산 0.2% 수준에 불과했다. 도구 화면(`schedule/view.html`, `owner/dashboard.html`, `recap/recap.html`) 하단에서 색인 콘텐츠·도구로 자연스럽게 이어지는 맥락 동선이 없었다.
- `/use-cases/{slug}` 5개 상세 페이지는 슬러그별 예시 문단(`sample.body`)을 텍스트로만 설명해, 처음 방문한 사용자나 심사 리뷰어가 DateDate 특유의 "참여자별 색상 도트 + 겹침 색 농도(heat scale) 달력" UI 를 페이지 안에서 바로 체감할 수 없었다.

## Decision — 무엇을 골랐나

1. **도구 → 색인 콘텐츠 맥락 링크(Phase 3-B):**
   - `schedule/view.html` 하단(`<main>` 끝)에 컴팩트 `.tool-context-links` 를 배치해 `/guides/how-to-pick-a-date` 와 `/tools/date-diff` 로 연결한다.
   - `owner/dashboard.html` 하단(일정이 1개 이상일 때만)에 `.tool-context-links` 를 배치해 `/guides/how-to-pick-a-date` 와 `/insights/trends` 로 연결한다.
   - `recap/recap.html` 하단(기록이 비어있지 않을 때만)에 `.recap-explore` 카드를 배치해 `/insights/trends` 와 `/guides` 로 연결한다.
   - 주 작업 동선(날짜 선택·저장·투표·공유)과 REST API(앱인토스 미니앱 계약 포함)는 일절 변경하지 않으며, 모든 링크는 `@localeLinks.href(...)` 로 로케일을 유지한다.
2. **활용 사례 읽기 전용 예시 달력 임베드(Phase 3-C):**
   - `datedate/domain/usecase/UseCaseSampleCalendar` 순수 도메인 모델에 5개 슬러그 각각의 `sample.body` 시나리오와 일치하는 고정 예시 데이터(월·참여자 4~8명·선택 날짜·최다 겹침 요약)를 정의한다.
   - 공용 Thymeleaf fragment `templates/fragments/sample-calendar.html` 이 DateDate 실제 달력 CSS(`.participant-legend`, `.calendar`, `.calendar-day`, `.solo` + `--solo-color`, `.heat-2..5plus`, `.participant-dots`, `.cell-count-badge`, `.cell-tooltip`)와 `ParticipantColor` 팔레트를 그대로 재사용해 서버에서 읽기 전용 HTML 로 렌더링한다.
   - DB 조회 0건, JS 쓰기 액션(`selections.save`, `participant.openModal` 등) 0건으로 봇·사용자의 오작동이나 스팸 데이터를 원천 차단한다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 채택/기각 |
|---|---|---|
| 활용 사례에 실제 DB 데모 일정 링크/쓰기 가능 임베드 | 인터랙티브 | 공개 데모 DB 스팸·오염, 쓰기 API 노출, 크롤러 렌더 불안정 → 기각 |
| 정적 PNG/WebP 이미지 10장 추가 | 구현 단순 | 로케일별 10장 유지비·재촬영 비용, 텍스트/툴팁 접근성 부재 → 기각 |
| **(선택) 서버 렌더 읽기 전용 HTML fragment (`UseCaseSampleCalendar`)** | 실제 제품 CSS·색상 100% 일치, 한/영 즉시 반영, 호버·키보드 툴팁 지원, DB/API 0건 | 채택 |
| 도구 화면 상단에 배너/팝업 삽입 | 클릭률 상승 가능 | 핵심 일정 조율 UX 방해(ux/0006 액션 위계 위배) → 기각, 하단 1줄 컴팩트 `.tool-context-links` 채택 |

## Consequences — 영향

- **긍정:** `/use-cases/{slug}` 5페이지 각각이 슬러그별 고유 데이터로 시각적 차별화를 갖추며, 도구 이용자가 일정 확정·리캡 직후 가이드·계산기·인사이트로 자연스럽게 이동할 수 있다.
- **부정:** 예시 달력의 시나리오 수치·참여자 수는 `messages*.properties` 의 `seo.useCase.<slug>.sample.body` 문구와 수동으로 일관성을 유지해야 한다(`UseCaseSampleCalendarTest` 가 슬러그별 최다 겹침 불변식을 고정).
- **회귀 가드:** `ToolToContentLinkingTest`(일정·대시보드 ko/en 맥락 링크), `RecapControllerTest`(리캡 하단 탐색 링크), `UseCaseSampleCalendarTest`(5슬러그 그리드·최다 겹침), `UseCaseContentSectionsRenderingTest`(5슬러그×2로케일 예시 달력 HTML·히트 스케일·쓰기 액션 부재).

## References

- `src/main/java/me/singingsandhill/calendar/datedate/domain/usecase/UseCaseSampleCalendar.java`
- `src/main/java/me/singingsandhill/calendar/datedate/presentation/controller/UseCaseController.java`
- `src/main/resources/templates/fragments/sample-calendar.html`
- `src/main/resources/templates/use-cases/detail.html`
- `src/main/resources/templates/schedule/view.html`, `owner/dashboard.html`, `recap/recap.html`
- `src/main/resources/static/css/style.css`
