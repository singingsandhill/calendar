# Common Package

> 결정 근거: [`docs/adr/common/`](../../../../../../../docs/adr/common/) — SEO 20개,
> i18n 4개, error-handling 1개, security 8개, infrastructure 5개, analytics 3개 ADR.

## BusinessException Pattern

Abstract base: subclasses implement `getStatus()` (HttpStatus) and `getCode()` (String).

## Exception Handlers (Two-Layer)

**GlobalExceptionHandler** (`presentation/api/`) — applies to `@RestController` only → returns JSON `ErrorResponse`:

| Exception Type | HTTP Status |
|----------------|-------------|
| BusinessException | From exception's getStatus() |
| MethodArgumentNotValidException | 400 |
| IllegalArgumentException | 400 |
| MethodArgumentTypeMismatchException | 400 |
| NoResourceFoundException | 404 |
| Exception | 500 |

**MvcExceptionHandler** (`presentation/controller/`) — applies to `@Controller` only → renders Thymeleaf error templates:

| Exception Type | View |
|----------------|------|
| BusinessException (4xx status) | `error/4xx` |
| BusinessException (5xx status) | `error/5xx` |
| Exception | `error/5xx` |

## Host Routing (HostRoutingFilter)

보안 필터보다 먼저 Host 로 영역을 가른다. 경로는 호스트가 바뀌어도 그대로다 ([ADR seo/0021](../../../../../../../docs/adr/common/seo/0021-runners-and-admin-subdomain-split.md)).

| Host | 허용 | 그 외 |
|---|---|---|
| `datedate.site`, `www.` | 일정 조율 전 경로 | `/runners/**` → `runners.` 301, `/stock`·`/trading`·`/api/stock`·`/api/trading`(하위 포함) → 404 |
| `runners.datedate.site` | `/runners/**`, 정적 리소스 | `/` → `/runners`, 관리 경로 → `admin.` 301, 나머지 → 메인 301 |
| `admin.datedate.site` | 관리 경로, `/runners/admin/**`(폼 로그인), 정적 리소스 | `/` → `/stock`, 러너 공개 경로 → `runners.` 301, 나머지 → 메인 301 |
| 그 외 (localhost·배포 게이트·테스트) | 전부 통과 | — |

서브도메인 응답은 `X-Robots-Tag: noindex, nofollow`, `/robots.txt` 는 `Disallow: /`. 회귀 가드: `HostRoutingFilterTest`.

## SecurityConfig Access Rules

`SecurityConfig.java` 의 `requestMatchers` 순서가 중요. 더 구체적인 ADMIN 규칙을
포괄 permitAll 규칙 뒤에 두면 ADMIN 보호가 무력화된다.

| Path Pattern | Access |
|--------------|--------|
| `/runners/admin/**` | ROLE_ADMIN (단, `/runners/admin/login` 은 permitAll) |
| `/api/trading/**`, `/trading`, `/trading/**` | ROLE_ADMIN (봇 제어·실주문·제어 대시보드, [ADR 0003](../../../../../../../docs/adr/common/security/0003-admin-only-trading-control-api.md)) |
| `/api/stock/**`, `/stock`, `/stock/**` | ROLE_ADMIN (주식 봇 대시보드·조회·제어 전면 관리자 전용, [ADR 0007](../../../../../../../docs/adr/common/security/0007-admin-only-stock-dashboard-and-read-api.md)) |
| `/me`, `/me/**`, `/recap`, `/recap/**`, `/api/me/**` | ROLE_USER (카카오 로그인, [ADR 0004](../../../../../../../docs/adr/common/security/0004-kakao-oauth2-login.md)) — 단 `/recap/share/**` 는 permitAll |
| `/login`, `/oauth2/**`, `/login/oauth2/**` | permitAll |
| `/`, `/start`, `/index.html`, `/privacy-policy`, `/about`, `/api/**`, `/h2-console/**`, static assets, `/insights`, `/insights/**`, `/use-cases`, `/use-cases/**`, `/guides`, `/guides/**`, `/tools`, `/tools/**` | permitAll |
| 러너 공개 경로 — `/runners`, `/runners/announce`, `/runners/runs(/**)`, `/runners/members(/**)`, `/runners/{css,js,images}/**` | permitAll (`/runners/**` 와일드카드가 아니라 개별 매처 6줄 — `/runners/admin/**` 를 삼키지 않도록) |
| `/actuator/health`, `/actuator/health/deploy` | permitAll — 배포 헬스 게이트. 직후 `/actuator/**` 는 **denyAll** 이며 반드시 공개 `GET`/`HEAD /**` 보다 먼저 선언. 외부는 nginx 404, [ADR 0006](../../../../../../../docs/adr/common/security/0006-actuator-health-and-h2-console-lockdown.md). 회귀 가드 `ActuatorHealthSecurityTest` |
| `GET /**`, `HEAD /**` | permitAll — 미지 2·4+세그먼트 공개 경로가 `/login` 302 대신 HTTP 404 를 반환하도록 허용 ([ADR 0008](../../../../../../../docs/adr/common/security/0008-public-get-404-for-unknown-paths.md)) |
| 그 외 (비읽기 메서드 등) | authenticated (fail-closed) |

트레이딩 ROLE_ADMIN·카카오 ROLE_USER 규칙은 포괄 `permitAll`(`/api/**`, `/*`)보다 **먼저** 선언해야 함(첫 매칭 우선).
회귀 가드: `TradingApiSecurityTest`, `StockBotApiSecurityTest`, `DatedateAuthSecurityTest`.

**진입점 분리:** 어드민 경로(`/runners/admin/**`, `/trading`, `/trading/**`, `/api/trading/**`,
`/stock`, `/stock/**`, `/api/stock/**`) 7개를 `defaultAuthenticationEntryPointFor` 로 먼저 매핑하고, 그 외 전체는 마지막
`AnyRequestMatcher.INSTANCE` 매핑(카카오 `/login`)으로 처리한다.
`ExceptionHandlingConfigurer#authenticationEntryPoint(...)` 를 별도로 호출하면 앞서 등록한 매핑이 통째로
무시되므로 사용하지 않는다.

**로그아웃 2계열:** `POST /runners/admin/logout` → `/runners`, `POST /logout`(카카오 세션) → `/`.

CSRF: `/h2-console/**`, `/api/**`, runner admin 변경 엔드포인트 비활성. `/api/trading/**`·`/api/me/**` 는
`ROLE_ADMIN`/`ROLE_USER` + 무자격증명 CORS 로 무인증/교차출처 노출을 차단(CSRF 토큰화는 후속 과제). 폼 로그인 페이지:
`/runners/admin/login` → 로그아웃 후 `/runners`.

CORS: `CorsConfig` 가 `/api/**` 한정 `CorsConfigurationSource` 빈을 제공하고 `SecurityConfig` 가
`.cors()` 로 활성화. 앱인토스 미니앱(다른 origin)의 공개 API 호출 허용 (무자격증명, allowedOriginPatterns `*`).

관련 ADR: [`common/security/0001`](../../../../../../../docs/adr/common/security/0001-runner-admin-only-form-login.md),
[`common/security/0002`](../../../../../../../docs/adr/common/security/0002-cors-for-apps-in-toss-miniapp.md),
[`common/security/0004`](../../../../../../../docs/adr/common/security/0004-kakao-oauth2-login.md).

## i18n / SEO 메모

- `CookieThenAcceptLanguageLocaleResolver` — HTML 페이지는 `?lang=` → 쿠키 `lang` → `ko` 폴백(`Accept-Language` 무시 — 영문 크롤러·심사자의 베어 한국어 URL `noindex`/`?lang=en` canonical 방지, [ADR 0004](../../../../../../../docs/adr/common/i18n/0004-cookie-only-locale-for-html-pages.md)); `/api/**` 만 `Accept-Language` 폴백 유지(앱인토스 미니앱 검증 메시지). 1년 쿠키, `SameSite=Lax`. `setLocale` 에서 request attribute 캐시로 같은 요청 안에서 즉시 반영 ([ADR 0002](../../../../../../../docs/adr/common/i18n/0002-immediate-locale-application.md)).
- `SeoMetadata` 가 SSOT — 모든 페이지 메타·hreflang·JSON-LD 가 한 곳에서 결정 ([ADR](../../../../../../../docs/adr/common/seo/0001-seo-metadata-as-ssot.md)). AdSense 소유권 확인 메타(`seo.google-adsense-account`)는 광고 스크립트(`adsense.client: ${ADSENSE_CLIENT:}` — 기본 빈 값, 승인 후 `.env` 로 활성화, [ADR 0019](../../../../../../../docs/adr/common/seo/0019-contact-page-brand-email-and-adsense-client-placeholder.md))와 분리돼 심사 전에도 `adsbygoogle.js` 없이 출력되며, `robots.txt` 는 `/contact`·`/tools`·`/tools/` 를 공개 허용하고, 러너·관리 영역은 별도 호스트라 Disallow 로 나열하지 않는다 ([ADR 0018](../../../../../../../docs/adr/common/seo/0018-adsense-meta-runners-disallow-and-home-guide-links.md), [ADR 0020](../../../../../../../docs/adr/common/seo/0020-tools-suite-and-staged-guide-rollout.md), [ADR 0021](../../../../../../../docs/adr/common/seo/0021-runners-and-admin-subdomain-split.md)).
- `SitemapService` — lastmod 는 `BuildProperties` (정적) 또는 `findLatestActivity()` (인사이트), ISO 8601 KST, XML escape 필수 ([ADR](../../../../../../../docs/adr/common/seo/0003-trustworthy-sitemap-lastmod.md)).
- `IndexNowService` — `indexnow.enabled=true` 일 때만 매일 03:30 KST `SitemapService` URL 들을 `api.indexnow.org` 에 POST. 4xx/5xx/네트워크 예외는 모두 fail-soft (WARN 만). 키 파일은 `static/1dfcb4404e1d4f6fae3423fd163f97b8.txt`, 같은 호스트로 서빙되어야 함 ([ADR](../../../../../../../docs/adr/common/seo/0009-indexnow-active-submission.md)).
