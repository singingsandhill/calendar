# ADR-0017: /guides 기사 12편 → 정선 5편 통합·개편 및 7편 HTTP 301 영구 리다이렉트

| 항목 | 값 |
|---|---|
| 상태 | Accepted — [ADR 0011](0011-guides-editorial-hub.md) 의 `/guides` 허브 운영을 정선 5편 + 제품·데이터 근거 구조로 정련 (후속: [ADR 0020](0020-tools-suite-and-staged-guide-rollout.md) 에서도 정선 5편·7편 301 유지, 신규 5편은 `docs/seo/drafts/` 주간 순차 발행으로 분리) |
| 날짜 | 2026-11-27 |
| 도메인 | common (SEO) / datedate |
| 관심사 | SEO / 콘텐츠 품질 / AdSense 심사 대응 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 228 |
| 관련 문서 | [90일 GSC·GA4 기준선](../../../audit/adsense-baseline-2026-11-23.md) |

## Context — 무엇이 문제였나

AdSense "가치가 별로 없는 콘텐츠"(2026-11-11) 기각 후 라이브·코드·GSC·GA4 90일 기준선을 대조한 결과,
`/guides` 에 확장된 12편(09-19 4편 + 10-04 8편)에 세 가지 구조적 약점이 드러났다.

1. **제품과 분리된 일반론 비중 과다:** 허브 소개부터 "특정 서비스에 매이지 않고..."로 출발해,
   12편 전부 제품 스크린샷이 0장이었고 DateDate 실제 집계 데이터나 구체적 화면 흐름과의 연결이
   약했다.
2. **주제 중복 및 롱테일 희석:** 날짜 정하기·투표 운영·연말 회식·장소/예산, 약속 에티켓·당일 취소,
   조모임/스터디(`/use-cases/study-group` 와 중복), 주중/주말(`/insights/trends` 와 중복) 등
   유사 주제가 분산되어 다수 기사가 90일 GSC 클릭 0~수 건에 머물렀다.
3. **실제 제품 사양과 문구 불일치:** 일부 기사가 DateDate 에 없는 ICS 내보내기 기능을 안내하거나
   실제 참여자 상한(`Schedule.MAX_PARTICIPANTS = 10`)과 어긋나는 표현을 포함하고 있었다.

## Decision — 무엇을 골랐나

`/guides` 를 **정선 5편으로 통합·개편**하고, 제거된 **7개 슬러그는 주제별 대표 문서로 HTTP 301 영구
리다이렉트**한다.

1. **정선 5편 유지 (`GuideSlugs.ALL`, `modified = 2026-11-28`, `published` 원본 보존, `/guides` 허브 카드·기사 바이라인 모두 수정일 표기):**
   - `how-to-pick-a-date` (`2026-09-19`)
   - `scheduling-methods-compared` (`2026-09-19`)
   - `wedding-invitation-gathering` (`2026-10-04`)
   - `calendar-vs-poll-comparison` (`2026-10-04`)
   - `last-minute-cancellation-etiquette` (`2026-10-04`)
2. **제거 7편 HTTP 301 영구 리다이렉트 (`GuideSlugs.REDIRECTS` + `GuidesController.article()`):**
   - `meeting-place-and-budget`, `annual-dinner-scheduling`, `group-poll-best-practices` → `/guides/how-to-pick-a-date`
   - `timezone-coordination` → `/guides/scheduling-methods-compared`
   - `weekend-vs-weekday-meetup` → `/insights/trends`
   - `scheduling-etiquette` → `/guides/last-minute-cancellation-etiquette`
   - `study-team-project-management` → `/use-cases/study-group`
   - `RedirectView` 에 `HttpStatus.MOVED_PERMANENTLY` 와 `setExposeModelAttributes(false)` 를 적용해
     `@ControllerAdvice` 모델 속성(`guideSlugs`, `useCaseSlugs`)이 쿼리 파라미터로 새지 않도록 한다.
     bare 요청과 `?lang=en` 요청 모두 한국어 정규 대표 경로로 301 응답한다.
   - `ALL`·`REDIRECTS` 어디에도 없는 미지 슬러그는 기존대로 HTTP 404 (`GuideNotFoundException`,
     [ADR datedate/domain/0008](../../datedate/domain/0008-unknown-content-slug-404.md)).
3. **5편 전면 개편 기준:**
   - 모든 기사에 실제 DateDate WebP 스크린샷(`/image/guide/{ko,en}/step*.webp`) 1~2장 임베드.
   - 2026-11 실측 DateDate 집계 수치(누적 2,877개 일정·7,939명 참여·평균 2.8명·2명+ 1,135건 리드타임
     중앙값 20일·2주 이상 전 68%·요일별 14~15%·장소 544/메뉴 176)와 실제 제품 기능(10명 상한·10색·
     7주 확장 달력·30분 시간 투표 및 겹침 차트·500자 일정 설명·드롭다운 이름 재선택·ICS 미제공)에
     맞춰 본문·비교표·FAQ 를 정합화하고, 통합된 7편의 실용 핵심을 자연스럽게 흡수.
   - 제거된 7편의 템플릿 HTML 과 `messages[_en].properties` 키 블록 일괄 삭제.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 판정 |
|---|---|---|
| 12편 전부 유지한 채 보강 | URL 유지 | 주제 중복·저효율 롱테일이 남아 심사 표면 희석 지속 — 기각 |
| 7편을 404/410 으로 즉시 삭제 | 구현 단순 | 기존 검색 색인·외부 링크 자산 소실 및 크롤러 404 노이즈 — 기각 |
| **(선택) 5편 정선 개편 + 7편 301 통합** | 색인 신호 승계 + 페이지당 밀도·고유성 대폭 향상 + 사양 정합 | **채택** |

## Consequences — 영향

- **긍정:**
  - ADR 0016 과 결합해 `sitemap.xml` 이 기존 54 URL 에서 **25~26 URL** (코어 6×2 + 콘텐츠·도구 13~14×1)로
    정제되어, 색인 페이지 1건당 제품 근거·시각 자료·데이터 밀도가 뚜렷하게 높아진다.
  - 기존 7편 URL 로 들어오는 사용자·크롤러가 끊김 없이 주제별 대표 문서로 연결된다.
  - 메시지 카탈로그의 죽은 키 ~420쌍이 제거돼 유지보수 부담이 줄어든다.
- **부정/트레이드오프:**
  - 301 리다이렉트 맵은 외부 링크·GSC 색인 전환이 끝날 때까지 장기 유지해야 한다.
- **회귀 가드:**
  - `GuideSlugsTest`(5편 + 7편 리다이렉트 정합), `GuidesLocaleRenderingTest`(5편 ko/en 분량·마커·
    스크린샷 200 WebP 서빙·DateDate 언급 + 7편 ko/en 301 Location + 미지 슬러그 404),
    `SitemapServiceWhitelistTest`, `SitemapServiceHreflangTest`, `SerpTitleBudgetTest`,
    `SeoServiceI18nTest`, `MessageCatalogParityTest`.
