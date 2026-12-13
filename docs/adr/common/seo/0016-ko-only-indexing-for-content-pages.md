# ADR-0016: 콘텐츠·도구 페이지 영문(?lang=en) 색인 제외 (코어 6페이지 양방향 유지)

| 항목 | 값 |
|---|---|
| 상태 | Accepted — [ADR 0004](0004-hreflang-canonical-locale-toggle.md) 의 "EN 토글 상시 `rel="alternate" hreflang="en"`" 을 콘텐츠·도구 페이지에서 부분 대체 — 코어 양방향 집합은 [ADR 0019](0019-contact-page-brand-email-and-adsense-client-placeholder.md)(`/contact` 포함 7페이지)로, KO 단독 도구 집합은 [ADR 0020](0020-tools-suite-and-staged-guide-rollout.md)(`/tools` 허브 + 4종)로 확장 (2026-12-13) |
| 날짜 | 2026-11-27 |
| 도메인 | common (SEO) / datedate |
| 관심사 | SEO / i18n / AdSense 색인 표면 정제 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 227 |
| 관련 문서 | [90일 GSC·GA4 기준선](../../../audit/adsense-baseline-2026-11-23.md) |

## Context — 무엇이 문제였나

2026-11-23 직접 수집한 GSC·GA4 90일 기준선(`docs/audit/adsense-baseline-2026-11-23.md`)에서
영문(`?lang=en`) 콘텐츠 표면의 비용 대비 효율이 극단적으로 낮다는 사실이 확인됐다.

1. **수요 편중:** 한국 유입이 GSC 클릭의 **97.1%**, GA4 참여 세션의 **96.97%** 를 차지한다.
   `?lang=en` URL 전체는 GSC 클릭의 **2.08%**(23/1,108), GA4 조회수의 **2.43%**(585/24,053,
   그마저 다수가 공유 UGC 일정 방)에 불과했다.
2. **미색인 집중:** GSC `크롤링됨/발견됨 - 현재 색인 생성되지 않음` 12건 중 **10건이 `?lang=en` URL**
   이었다.
3. **AdSense 심사 표면 희석:** 모든 콘텐츠·도구 페이지를 한/영 양방향으로 사이트맵에 광고하면
   실제 수요가 거의 없는 영문 번역 페이지가 전체 색인 표면의 절반을 차지해 "가치가 별로 없는
   콘텐츠" 평가 부담을 키운다.

## Decision — 무엇을 골랐나

사이트의 공개 색인 표면을 **양방향 코어 6페이지**와 **한국어 단독 색인 콘텐츠·도구 페이지**로
명확히 분리한다. 단, **사용자용 UI 언어 전환(`?lang=en`) 기능은 전 페이지에서 그대로 유지**한다.

1. **양방향 코어 6페이지 유지 (`bilingual=true`, `hreflangEnabled=true`, KO/EN 모두 `index, follow`):**
   - `/`, `/guide`, `/about`, `/privacy`, `/terms`, `/faq`
2. **한국어 단독 색인 콘텐츠·도구 페이지 (`bilingual=false`, `hreflangEnabled=false`):**
   - `/guides`, `/guides/{slug}` (`last-minute-cancellation-etiquette` 포함 전편)
   - `/use-cases`, `/use-cases/{slug}`
   - `/tools/date-diff`, `/insights/trends`
   - `SitemapService`: `bilingual=false` 로 한국어 URL 만 발행 (`IndexNowService` 자동 연동).
   - `SeoService`: 한국어 요청은 `index, follow` (인사이트는 `hasData` 조건 병행), 영문(`?lang=en`)
     요청은 `robots="noindex, follow"`, `canonical=currentCanonical(path)`(자기 참조 `?lang=en`),
     `adsEnabled=false`. 양 로케일 모두 `hreflangEnabled(false)` — `noindex` URL 을
     `hreflang="en"` 으로 가리키는 신호 모순을 원천 차단한다.
3. **`fragments/header.html` EN 토글 조건부 속성:**
   - `${seo != null and seo.hreflangEnabled()}` 일 때만 `rel="alternate" hreflang="en"` 출력.
   - 그 외(KO 단독 페이지 및 기존 `noindex` 페이지)는 `rel="nofollow"`, `hreflang` 미출력.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 판정 |
|---|---|---|
| 전 페이지 영문 UI 자체 제거 | 구조 단순 | 해외 방문자·공유 링크 영문 UI 회귀, 기존 i18n 투자 손실 — 기각 |
| 전 페이지 양방향 색인 유지 | 기존 상태 | 미색인 10/12건이 `?lang=en`, AdSense 심사 표면 2배 팽창 — 기각 |
| EN `?lang=en` 에 KO canonical + noindex 동시 부여 | 중복 제거 시도 | Google 권장 위반(`noindex` 와 cross-canonical 충돌로 KO 정규 URL 오염 위험) — 기각 |
| **(선택) 코어 6페이지 양방향 + 콘텐츠·도구 KO 단독 + EN self-canonical `noindex, follow`** | UI 유지·신호 무모순·사이트맵 절반 축소 | **채택** |

## Consequences — 영향

- **긍정:**
  - 사이트맵에서 저수요 영문 콘텐츠 URL 이 제거되고 `xhtml:link` 가 코어 6페이지(36개)로 정리된다.
  - `last-minute-cancellation-etiquette?lang=en` 을 포함한 모든 영문 콘텐츠·도구 URL 이
    `noindex, follow` 로 자연 탈색인되며, `hreflang`·`og:locale:alternate`·헤더 토글 `rel` 이
    전부 일관된 신호를 낸다.
  - 영문 UI 토글·공유 링크 사용성은 전혀 깨지지 않는다.
- **부정/트레이드오프:**
  - 영문 검색을 통한 콘텐츠 유입(기존 90일 기준 GSC 전체 클릭의 ~2%)은 코어 6페이지로 수렴한다.
- **회귀 가드:**
  - `SitemapServiceWhitelistTest`, `SitemapServiceHreflangTest`, `SeoServiceI18nTest`,
    `HeadSeoSmokeTest`, `GuidesLocaleRenderingTest`, `UseCaseLocaleRenderingTest`,
    `InternalLinkingTest`, `StructuredDataVisibilityTest`.
