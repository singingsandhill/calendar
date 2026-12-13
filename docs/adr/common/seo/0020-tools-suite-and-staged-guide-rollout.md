# ADR-0020: `/tools` 모임 유틸리티 4종 허브 확장 · 공개 페이지 UI/용어 통일 · 신규 가이드 주간 순차 발행 분리

| 항목 | 값 |
|---|---|
| 상태 | Accepted (`GET /tools` 308 리다이렉트 대체 · ADR-0017 정선 5편 원칙 유지) |
| 날짜 | 2026-12-13 |
| 도메인 | common |
| 관심사 | SEO, AdSense 콘텐츠 인벤토리, 도메인 유틸리티, UI 일관성 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 235 (1주차 가이드 1편 포함 · 잔여 주간 발행 Commit 236~239) |
| 관련 이슈 | AdSense 5차 재심사 준비 — 도구 축 확장·일관성 정비 및 H2(일괄 대량 게시) 회피 |

## Context — 무엇이 문제였나

12편→5편 통합 개편(ADR-0017) 이후 실제 AdSense 승인 웹도구 사례 및 90일 GSC 기준선을 재검토한 결과 세 가지 과제가 드러났다:

1. **도구 축의 단일 URL 한계:**
   - GSC 90일 기준선에서 `/tools/date-diff` 1개 페이지가 사이트 전체 검색 노출의 **35.8%(10,828회 / 30,283회)**를 만들었지만, 도구가 1개뿐이라 `/tools`는 `308 Permanent Redirect`로만 동작하고 있었다.
   - 홈(`.hero-fullscreen`) 첫 화면에도 도구·가이드·활용 사례로의 탐색 신호가 부재했다.
2. **가이드 일괄 추가와 기존 H2 진단 충돌:**
   - 초안으로 신규 가이드 5편을 작성했으나, 기존 AdSense 진단([adsense-low-value-content-2026-11-23.md](../../../prompts/adsense-low-value-content-2026-11-23.md) H2·§4)은 과거 `09-19`(4편)·`10-04`(8편) 일괄 게시를 대량 생산형 신호로 지목하고 **기사 대량 추가 금지**를 명시했다.
   - 정선 5편(ADR-0017)의 GSC 색인 안정화 전에 하루 만에 5편을 추가하는 것은 H2 패턴을 그대로 재현할 위험이 컸다.
3. **공개 페이지 간 UI·브레드크럼·용어 불일치:**
   - `/about`·`/privacy`·`/terms`·`/guide`·`/guides`·`/use-cases`에 JSON-LD `BreadcrumbList`는 있으나 HTML `<nav class="breadcrumb">`가 빠져 있었고, 도구 4종 브레드크럼(`도구`)이 허브·JSON-LD(`모임 도구`)와 어긋났다.
   - 하단 CTA 박스가 평면 보더형과 그라데이션 카드형으로 이원화돼 있었고, `.btn-outline`/`.btn-secondary` 중복 정의, 미정의 CSS 변수(`--shadow-sm`), `/guide`의 5번째 활용 사례(`동호회 모임`) 누락, 신뢰 4종 날짜 라벨(`최종 업데이트` vs `최종 수정일`) 혼용이 확인됐다.

## Decision — 무엇을 골랐나

1. **전용 `ToolsController` 신설 — `/tools` 허브 + 무로그인 실용 도구 4종 (KO 단독 색인):**
   - 기존 `HomeController`의 `/tools` 308 리다이렉트와 `/tools/date-diff`를 `ToolsController`로 이전하고, 3개 도구를 신설해 총 4종 유틸리티 스위트로 확장한다:
     - `/tools` — 모임·날짜 실용 도구 허브 (`CollectionPage`, `adsEnabled=false`, KO-only)
     - `/tools/date-diff` — 날짜·영업일 계산기 (기존 도구, 3단계 브레드크럼 `홈 → 모임 도구 → 날짜 계산기` 승격)
     - `/tools/korean-holidays` — 2026·2027 한국 공휴일·황금연휴 연차 계산기 (`KoreanPublicHolidays` SSOT에 한/영 메타데이터 `HolidayEntry`와 결정적 연휴·징검다리 연차 계산 `goldenBreaksForYear(int)` 추가, 서버 렌더링 표로 비JS 크롤러 가독성 확보)
     - `/tools/d-day` — D-Day·기념일(1일 포함/만 일수)·모임 준비 역산 타임라인(D-60~D-1) 계산기
     - `/tools/split-bill` — 1차·2차·주류 분리 차수별 차등 더치페이 정산기 + 카톡 안내문 복사
   - 개별 도구 4종은 각각 1,400자 이상의 고유 설명·공식·사례·FAQ와 `WebApplication` + 3단계 `BreadcrumbList` JSON-LD를 제공하며, KO 단독 색인(`adsEnabled=!isEnglish()`, EN `noindex, follow`) 정책(ADR-0016)을 따른다.
   - 상단 헤더(`/tools`), 푸터(허브+4종, EN `rel="nofollow"`), 홈 히어로 하단 `.hero-quick-links` 1줄을 연결한다.
2. **`/guides` 주간 1편 순차 발행 전환 — 1주차 1편 편입 + 잔여 4편 `docs/seo/drafts/` 분리:**
   - 하루 5편 일괄 추가를 피하고 주 1편 순차 발행 리듬을 채택한다. 이번 배포(Commit 235, 1주차)에는 신규 공휴일 도구(`/tools/korean-holidays`)와 직결되고 기존 5편과 주제 중복이 없는 **1주차 1편(`golden-holidays-meetup-planning`, `2026-12-13`, `step2-description.webp` 적용)**만 편입해 정선 6편(+ 7편 301 리다이렉트, ADR-0017)으로 운영한다.
   - 잔여 4편(Week 2~5)은 교정(마크다운 기호 제거·조건부 수정일 바이라인)을 마친 뒤 [`docs/seo/drafts/`](../../../seo/drafts/README.md)에 주차별 패키지(`week-2-meetup-budget` ~ `week-5-midpoint-meeting`)로 보관하고, `docs/guides/git-commit.md`의 예약 슬롯(Commit 236~239)을 따라 주 1편씩 순차 배포한다(AdSense 심사 중 배포 금지).
3. **공개 페이지 UI·구조·용어 일관성 통일 (안 2):**
   - 누락된 6개 공개 페이지(`/about`, `/privacy`, `/terms`, `/guide`, `/guides`, `/use-cases`)에 공통 `<nav class="breadcrumb">`와 `<main id="main-content">`를 추가하고, 도구 4종 중간 크럼을 `seo.breadcrumb.tools`(`모임 도구`)로 통일해 전 페이지 화면·JSON-LD를 1:1 일치시킨다.
   - 하단 CTA 박스를 그라데이션 카드형 1종(`.guide-cta`, `.use-case-cta`, `.guides-cta`, `.tool-cta`, `.faq-cta`, `.insights-cta-section`)과 `/#start-form` · `btn-spring` · `일정 만들기`로 통일하고, `.btn-outline`/`.btn-secondary` 중복 정의 및 `--shadow-sm` → `--shadow`를 정리한다.
   - `/guide` 활용 사례 그리드에 누락된 5번째 카드(`동호회 모임`)를 추가하고, 가이드 5편의 조건부 `수정일` 바이라인, 신뢰 4종 날짜 라벨(`최종 수정일:`), 도구 제목 중점(`·`) 붙여쓰기, EN `Guides` 명칭, 미사용 구 폼 i18n 키 정리를 완료한다.

## Rationale — 왜 이 선택인가

| 항목 | 대안 | 기각 이유 |
|---|---|---|
| 신규 가이드 5편 | Commit 235에 하루 일괄 배포 | `11-23` 계획 §4("기사 대량 추가 금지")와 정면 충돌하고 과거 `10-04` 8편 일괄 발행 기각 패턴을 재현 |
| 순차 발행 방식 | 코드 내 `published` 날짜 게이트 자동 공개 | `GuideSlugs`·`SitemapService`·테스트에 시계 의존성과 미공개 초안 상주 부담 증가; `docs/seo/drafts/` 수동 주간 편입이 단순·투명 |
| 공휴일·연차 계산 | HTML 수동 하드코딩 | 요일·연휴 일수 오기재 위험; `KoreanPublicHolidays.goldenBreaksForYear(int)`로 Java SSOT 산출 + 단위 테스트 고정 |
| 도구 데이터 저장 | 서버 DB 저장 | 개인정보(이름·계좌 메모) 저장 부담과 공격면 증가; 순수 브라우저 계산으로 PII 0 유지 |

## Consequences — 영향

- **긍정:**
  - `sitemap.xml`이 26 → **33 URL**(양방향 코어 7종 14 URL + KO 도구 5종 + KO 활용 사례 6종 + KO 정선 가이드 7종 + 인사이트 1종, 한국어 비중 **78.8%**)로 확장되며, 일괄 대량 게시 신호 없이 도구 중심 고가치 페이지(18개)를 확보한다.
  - 전 공개 페이지의 브레드크럼·CTA·버튼·날짜 라벨·중점 표기가 일관된 단일 디자인 시스템으로 정리된다.
  - 추후 주 1편씩 4주(Week 2~5)에 걸쳐 자연스러운 운영 리듬으로 가이드를 확장할 수 있다.
- **부정:**
  - 주간 가이드 편입 시 모놀리스 특성상 배포당 5~6분 다운타임(주말·장외 윈도우 실행 필요).
- **회귀 가드:**
  - `KoreanPublicHolidaysTest` (2026·2027 연휴·징검다리 연차 수학 검증)
  - `ToolsRenderingTest` (`/tools` 허브 + 도구 4종 본문 분량·`모임 도구` 3단계 브레드크럼·SSR 공휴일 표·EN noindex)
  - `HeadSeoSmokeTest.allPublicSubPagesShareBreadcrumbAndMainContentLandmark` (전 공개 16경로 브레드크럼·`main-content`)
  - `GuidePageRenderingTest` (`/guide` 활용 사례 5종 전체 노출), `GuidesLocaleRenderingTest` (원문 마크다운 `**`/`` ` `` 누출 차단 포함)
  - `SerpTitleBudgetTest`, `SeoServiceI18nTest`, `SitemapServiceWhitelistTest`, `SitemapEndpointTest`

## References

- 확장·연계 대상: [ADR common/seo/0017](0017-guides-consolidation-and-301-redirects.md), [ADR datedate/domain/0015](../../datedate/domain/0015-korean-public-holidays-date-diff-ssot.md)
- 관련 결정: [ADR common/seo/0011](0011-guides-editorial-hub.md), [ADR common/seo/0012](0012-breadcrumb-hub-hierarchy.md), [ADR common/seo/0014](0014-serp-title-budget-and-meta-title.md), [ADR common/seo/0016](0016-ko-only-indexing-for-content-pages.md), [ADR common/seo/0019](0019-contact-page-brand-email-and-adsense-client-placeholder.md)
- 주간 순차 발행 런북: [`docs/seo/drafts/README.md`](../../../seo/drafts/README.md)
- 관련 코드:
  - `src/main/java/me/singingsandhill/calendar/datedate/domain/tool/KoreanPublicHolidays.java`
  - `src/main/java/me/singingsandhill/calendar/datedate/presentation/controller/ToolsController.java`
  - `src/main/java/me/singingsandhill/calendar/datedate/application/service/SeoService.java`
  - `src/main/java/me/singingsandhill/calendar/common/application/service/SitemapService.java`
  - `src/main/resources/static/css/style.css`
