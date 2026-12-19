# ADR-0018: AdSense 소유권 메타 분리 · `/runners` robots 차단 · 홈 본문 `/guides`·`/use-cases` 연결

| 항목 | 값 |
|---|---|
| 상태 | Accepted — §2 `/runners` robots 차단은 [ADR-0021](0021-runners-and-admin-subdomain-split.md) 서브도메인 분리로 대체 (ADR-0005 의 `/runners` robots 처리 부분 정련 — 후속 확장: [ADR-0019](0019-contact-page-brand-email-and-adsense-client-placeholder.md) 이메일 `contact@datedate.site`·`${ADSENSE_CLIENT:}`·코어 7페이지, [ADR-0020](0020-tools-suite-and-staged-guide-rollout.md) `/tools` 4종·전 페이지 UI/브레드크럼 통일) |
| 날짜 | 2026-11-30 |
| 도메인 | common |
| 관심사 | SEO |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 230 |
| 관련 이슈 | AdSense 4차 기각("가치가 별로 없는 콘텐츠") 재심사 전 사전 감사 |

## Context — 무엇이 문제였나

Phase 1~3(Commit 225~229) 완료 후, 5차 AdSense 재심사 배포 전 라이브·코드베이스 전수 점검에서 세 가지 잔여 구조 공백이 확인됐다:

1. **AdSense 사이트 소유권 확인 신호 단일화:**
   - 심사 전 `adsense.client` 를 의도적으로 비워 `adsbygoogle.js` 로드를 차단(`adsense.enabled=false`)해 두었다.
   - 그 결과 `ads.txt` 만으로 소유권 확인을 수행하고 HTML `<head>` 에는 Google 공식 소유권 확인 메타 태그인 `<meta name="google-adsense-account" content="ca-pub-...">` 가 부재했다.
2. **비관련 러닝 크루 영역(`/runners`) 크롤 허용 상태:**
   - `/runners` 는 DateDate(그룹 일정 조율)와 무관한 개인 러닝 크루 출석·멤버 실명 페이지다.
   - 서브도메인 분리는 보류(사용자 결정)된 상태에서, `robots.txt` 가 `/runners/runs/new`·`/runners/admin/` 만 막고 `/runners`, `/runners/runs/{id}`, `/runners/members` 는 크롤을 허용해 두었다(`noindex` 메타 의존). 크롤러가 비관련 실명 페이지를 대량 탐색해 사이트 주제 일관성 신호를 희석할 여지가 남아 있었다.
3. **홈(`<main>`) → 정선 가이드·활용 사례 허브 동선 단절:**
   - GA4 90일 기준선에서 홈페이지(`/`)는 2,866뷰(11.9%)를 차지하는 핵심 랜딩이지만, `<main>` 안에 `/guides` 기사 카드나 `/use-cases` 허브 링크가 없어(푸터에만 존재) 방문자·크롤러가 DateDate 의 정선 에디토리얼 콘텐츠를 자연스럽게 발견하기 어려웠다.

## Decision — 무엇을 골랐나

1. **`google-adsense-account` 소유권 메타 태그를 `adsense.client` 와 분리:**
   - `application.yaml` 의 `seo.google-adsense-account` (`${GOOGLE_ADSENSE_ACCOUNT:ca-pub-7334667748813914}`) 를 추가하고 `fragments/head.html` 에서 조건부 `<meta name="google-adsense-account" ...>` 를 출력한다.
   - `adsense.client` 는 여전히 비워 두어 심사 통과 전까지 `adsbygoogle.js` 네트워크 요청·자동 광고·CLS 위험을 0으로 유지한다.
2. **`robots.txt` 에 `Disallow: /runners` 추가:**
   - `/runners` 및 모든 하위 경로(`/runners/runs/*`, `/runners/members`, `/runners/announce`, `/runners/admin/*`)를 크롤 차단한다.
   - 크루 멤버의 직접 URL 접근·기능은 100% 그대로 동작하며, 기존 `noindex, nofollow` 메타와 이중으로 색인·크롤을 차단한다.
3. **홈(`index.html` `<main>`) 내부 링크 보강:**
   - 시나리오 섹션 하단에 `/use-cases` 허브 링크(`.section-more`)를 추가한다.
   - `why-section` 직후에 `GuideNavAdvice` 가 주입하는 `guideSlugs` 를 순회하는 `.home-guides-section` 을 신설해 정선 가이드 5편(제목·요약)과 `/guides` 허브로 직접 연결한다.
   - 부수적으로 홈·사용 가이드·여행 활용 사례·러너 푸터에 남아 있던 구식 `2025` 예시 문자열(`japan-trip-2025`, `my-team-2025`, `trip-2025`, `© 2025`)을 `2026` 으로 갱신한다.
4. **배포 전 마감 정합 보강:**
   - 영문 코어 6페이지(`?lang=en`)의 헤더·푸터·홈에서 KO 단독 색인 경로(`/guides*`, `/use-cases*`, `/tools/date-diff`, `/insights/trends`, 영문 변형은 `noindex`)로 나가는 링크에 `rel="nofollow"` 를 붙여 크롤러가 `noindex` 영문 변형을 반복 수집하지 않도록 한다.
   - `/faq` 에 홈과 중복되지 않는 실사용 심화 6문항(`faq.q9~q14`: 시간 투표·일정 설명·카카오 로그인·연간 리캡·ICS 미제공·10명 상한/비공개)을 추가하고 `FAQPage` JSON-LD 를 14문항으로 동기화한다.
   - `/use-cases` 허브에 5개 유형 비교표(`use-case-compare-table`)와 `/guides` 링크를 추가해 얇은 목록 페이지를 해소한다.
   - `/terms` 에 운영자 이메일(`cheongyakplanet@gmail.com`)과 선택적 카카오 로그인·연간 리캡 이용 조건(`item4`)을 추가하고 수정일을 `2026-11-30` 으로 동기화한다.
   - 가이드 5편의 `2,877개` 누적 수치에 `(2026년 11월 기준)` 시점을 명시하고, 바이라인 저자(`guides-byline-author`)와 `Article` JSON-LD `author.url` 을 `/about` 으로 연결하며, `robots.txt` 에서 불필요한 `Crawl-delay: 1` 을 제거한다.

## Rationale — 왜 이 선택인가

| 항목 | 대안 | 기각 이유 |
|---|---|---|
| 소유권 확인 | `adsense.client` 를 심사 전에 켜서 `adsbygoogle.js` 로드 | 미승인 상태에서 광고 스크립트 로드 시 불필요한 외부 JS 요청·오류·CLS 우려. 메타 태그(`google-adsense-account`)는 JS 실행 없이 공식 소유권 확인 제공 |
| `/runners` 격리 | 별도 서브도메인 분리 | 운영·DNS·인증 복잡도 증가로 사용자 명시 보류. `robots.txt` `Disallow: /runners` 는 크루 사용성을 유지하면서 크롤러 노출을 즉시 차단 |
| 홈 콘텐츠 연결 | 푸터 링크만 유지 | 본문 `<main>` 대비 내부 링크 가중치와 실제 사용자 클릭률이 낮음. `GuideSlugs` SSOT 를 재사용해 유지보수 비용 0 |

## Consequences — 영향

- **긍정:**
  - `ads.txt` + `<meta name="google-adsense-account">` 이중 소유권 확인을 제공하면서도 심사 전 `adsbygoogle.js` 0건을 유지한다.
  - `/runners` 크롤 예산 낭비와 비관련 실명 페이지의 주제 희석을 차단한다.
  - 홈페이지 방문자가 본문에서 바로 `/use-cases` 허브와 정선 `/guides/*` 5편으로 진입할 수 있다.
- **부정:**
  - `/runners` 는 검색엔진에서 검색되지 않는다(의도된 동작 — 크루 내부 도구).
- **회귀 가드:**
  - `HeadSeoSmokeTest.adsenseOwnershipMetaRenderedWithoutLoadingAdsbygoogleScript`
  - `SitemapEndpointTest.robotsTxtBlocksRunnersPaths`
  - `HomeControllerTest.scenarioSectionLinksToUseCasesHub` / `homeGuidesSectionCoversAllCuratedGuides` / `homeUsesCurrent2026ExampleIds`

## References

- 부분 정련 대상: [ADR common/seo/0005](0005-robots-disallow-narrowing.md)
- 관련 결정: [ADR common/seo/0010](0010-home-ads-script-off-and-cls-diagnosis.md), [ADR common/seo/0017](0017-guides-consolidation-and-301-redirects.md), [ADR common/seo/0019](0019-contact-page-brand-email-and-adsense-client-placeholder.md), [ADR common/seo/0020](0020-tools-suite-and-staged-guide-rollout.md), [ADR common/security/0007](../security/0007-admin-only-stock-dashboard-and-read-api.md)
- 관련 코드:
  - `src/main/resources/application.yaml`
  - `src/main/resources/templates/fragments/head.html`
  - `src/main/resources/static/robots.txt`
  - `src/main/resources/templates/index.html`
  - `src/main/resources/static/css/style.css`
