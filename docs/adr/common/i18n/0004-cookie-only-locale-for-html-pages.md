# ADR-0004: HTML 페이지 `Accept-Language` 자동 전환 중단(쿠키·명시 `?lang=` 전용) 및 `/api/**` 한정 유지

| 항목 | 값 |
|---|---|
| 상태 | Accepted (ADR-0001 의 HTML `Accept-Language` 폴백 부분 대체) |
| 날짜 | 2026-11-30 |
| 도메인 | common |
| 관심사 | i18n |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 230 |
| 관련 이슈 | AdSense 4차 기각("가치가 별로 없는 콘텐츠") 재심사 전 사전 감사 |

## Context — 무엇이 문제였나

[ADR common/i18n/0001](0001-cookie-then-accept-language-resolver.md) 도입 당시 `CookieThenAcceptLanguageLocaleResolver` 는 쿠키 `lang` 이 없는 모든 요청에서 `Accept-Language` 헤더를 읽어 `en` 을 자동 선택했다.

이후 [ADR common/seo/0016](../seo/0016-ko-only-indexing-for-content-pages.md) 에서 콘텐츠·도구 페이지(`/guides*`, `/use-cases*`, `/tools/date-diff`, `/insights/trends`)를 한국어 단독 색인 정책으로 전환하면서, `SeoService` 가 `isEnglish()` 일 때:

- `<meta name="robots" content="noindex, follow">`
- `<link rel="canonical" href="https://datedate.site/...?lang=en">`
- `adsEnabled = false`

를 반환하도록 변경됐다. 이 두 정책이 결합되면서 치명적인 부작용이 드러났다:

1. **미국/영문 로케일 브라우저·AdSense 심사자·크롤러가 `Accept-Language: en-US` 로 베어 한국어 canonical URL(`/guides/how-to-pick-a-date`, `/tools/date-diff`, `/use-cases/friend-meetup` 등)을 방문할 때** 쿠키가 없으면 서버가 자동으로 영문으로 전환해 `noindex, follow` 와 `?lang=en` canonical 을 반환한다.
2. 코어 양방향 페이지(`/`, `/about` 등)에서도 `Accept-Language: en-US` 로 베어 `/` 에 접속하면 URL 은 `/` 인데 canonical 이 `https://datedate.site/?lang=en` 으로 엇갈리는 신호 충돌이 발생한다.
3. 한국 방문자 중 영문 OS/브라우저를 쓰는 사용자도 의도치 않게 영문 화면과 `noindex` 변형을 보게 된다.

반면 앱인토스(Apps-in-Toss) 미니앱 등 REST API 클라이언트는 쿠키 없이 `Accept-Language: ko|en` 헤더로 `/api/**` 검증 오류 문구를 로케일화하고 있어(`ScheduleApiControllerTest`, `ValidationMessageKeysTest`), `/api/**` 의 `Accept-Language` 지원은 유지해야 한다.

## Decision — 무엇을 골랐나

1. **`CookieThenAcceptLanguageLocaleResolver.resolveLocale` 분기:**
   - HTML 페이지 및 비-API 경로(`!uri.startsWith("/api/")`): `CURRENT_LOCALE_ATTR`(같은 요청의 `?lang=`) → 쿠키 `lang` (`ko|en`) → 기본값 **`Locale.KOREAN`**. `Accept-Language` 헤더를 무시한다.
   - `/api/**` 경로: 기존과 동일하게 `CURRENT_LOCALE_ATTR` → 쿠키 `lang` → `Accept-Language` → `Locale.KOREAN`.
2. **명시적 영문 전환 경로 보존:**
   - 사용자가 헤더 토글(`?lang=en`)을 누르거나 `lang=en` 쿠키를 보유한 경우, 또는 크롤러가 `sitemap.xml` 에 등재된 코어 6페이지의 `?lang=en` URL 을 직접 요청한 경우는 기존과 동일하게 영문으로 렌더링된다.
3. **`Vary` 캐시 헤더 축소:**
   - HTML 페이지와 `/manifest.json` 은 더 이상 `Accept-Language` 에 따라 본문이 달라지지 않으므로 `WebConfig.cacheControlInterceptor` 와 `StaticResourceController.manifestJson` 의 `Vary` 헤더를 `Cookie, Accept-Language` 에서 **`Cookie`** 로 축소한다.
4. **개인정보처리방침 쿠키 고지 동기화:**
   - `lang` 쿠키(1년, `SameSite=Lax`, 필수 설정 쿠키)를 `/privacy` 섹션 3(쿠키 및 추적 기술, 한/영)에 명시한다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 기각 이유 |
|---|---|---|
| `Accept-Language` 전면 유지 | 첫 방문 영문 OS 사용자 자동 영문 | `en-US` 크롤러/심사자가 한국어 canonical URL 에서 `noindex`·`?lang=en` canonical 수신 — 색인·심사 치명 결함 |
| `Accept-Language` 전면 제거 (`/api/**` 포함) | 구현 단순 | 앱인토스 미니앱의 `/api/**` `Accept-Language: en` 검증 메시지 계약(`ScheduleApiControllerTest`) 파괴 |
| **(선택) HTML 은 쿠키·`?lang=` 전용, `/api/**` 만 `Accept-Language` 유지** | 베어 한국어 URL 의 언어·robots·canonical 결정론 보장 + 미니앱 API 계약 무변경 + CDN 캐시 키 단순화(`Vary: Cookie`) | — |

## Consequences — 영향

- **긍정:**
  - `Accept-Language: en-US` 로 베어 한국어 URL(`/`, `/guides/*`, `/use-cases/*`, `/tools/date-diff`, `/insights/trends`)에 접속해도 항상 `Content-Language: ko`, `lang="ko"`, `robots="index, follow"`, 한국어 자기 canonical 이 반환된다.
  - `Vary: Cookie` 로 축소되어 공유 캐시 히트율이 개선된다.
  - `/api/**` 검증 메시지 로케일화 계약은 100% 보존된다.
- **부정:**
  - 영문 브라우저 첫 방문자가 베어 `/` 에 들어오면 기본적으로 한국어 화면을 보게 되며, 상단 헤더의 `EN` 토글을 한 번 눌러야 영문으로 전환된다(전환 후 1년간 쿠키로 유지). 단, GA4 90일 기준선에서 한국 유입이 97% 이므로 실질 불편은 극소수다.
- **회귀 가드:**
  - `CookieThenAcceptLanguageLocaleResolverTest` (HTML vs `/api/**` 분리 단위 검증)
  - `HeadSeoSmokeTest.bareKoreanUrlsIgnoreEnAcceptLanguageHeader` (통합 HTTP 검증)
  - `PublicSeoCacheHeadersTest` (`Vary: Cookie` 검증)
  - `ScheduleApiControllerTest.updateSchedule_descriptionTooLong_messageFollowsLocale` (`/api/**` 유지 검증)

## References

- 부분 대체 대상: [ADR common/i18n/0001](0001-cookie-then-accept-language-resolver.md)
- 관련 결정: [ADR common/i18n/0002](0002-immediate-locale-application.md), [ADR common/seo/0016](../seo/0016-ko-only-indexing-for-content-pages.md)
- 관련 코드:
  - `src/main/java/me/singingsandhill/calendar/common/infrastructure/config/CookieThenAcceptLanguageLocaleResolver.java`
  - `src/main/java/me/singingsandhill/calendar/common/infrastructure/config/WebConfig.java`
  - `src/main/java/me/singingsandhill/calendar/common/presentation/controller/StaticResourceController.java`
  - `src/main/resources/templates/privacy.html`
