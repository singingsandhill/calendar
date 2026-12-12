# ADR-0008: 미지 공개 경로(GET/HEAD) 404 응답 및 비읽기 요청 fail-closed 유지

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-02 |
| 도메인 | common |
| 관심사 | 보안 (Security) |
| 관련 ADR | [common/security/0004](0004-kakao-oauth2-login.md) (카카오 로그인·진입점 분리), [common/security/0006](0006-actuator-health-and-h2-console-lockdown.md) (Actuator denyAll), [common/security/0007](0007-admin-only-stock-dashboard-and-read-api.md) (주식 전면 ADMIN) |
| 관련 커밋 | — |

## Context — 무엇이 문제였나

- 기존 `SecurityConfig` 의 공개 catch-all 규칙이 `/*`(1세그먼트) 와 `/*/*/*`(3세그먼트) 만 `permitAll()` 하고, 나머지 모든 요청을 `.anyRequest().authenticated()` 로 넘겼다.
- 그 결과 존재하지 않는 2세그먼트·4세그먼트 이상 공개 GET 경로(`/blog/post`, `/.well-known/security.txt`, `/en/guide`, `/a/b/c/d` 등)에 크롤러·브라우저가 요청하면 HTTP 404 가 아니라 **`302 Found → /login`**(카카오 로그인 페이지)으로 리다이렉트되었다.
- 검색엔진 크롤러·AdSense 심사 봇 입장에서 존재하지 않는 URL 이 로그인 페이지로 302 리다이렉트되는 패턴은 소프트 404·인증 벽(login wall) 신호로 읽힐 수 있다.
- 또한 `/me` 는 명시돼 있었으나 `/me/**` 하위 매처가 없어, 공개 GET catch-all 을 넓힐 경우 미래 하위 경로까지 선제적으로 보호할 필요가 있었다.

## Decision — 무엇을 골랐나

- **보호 네임스페이스 명시 선선언 보강:** `/me` 에 더해 `/me/**` 도 `hasRole("USER")` 로 명시 선언한다. 기존 모든 보호 네임스페이스(`/api/trading/**`, `/trading`, `/trading/**`, `/api/stock/**`, `/stock`, `/stock/**`, `/me`, `/me/**`, `/recap`, `/recap/**`, `/api/me/**`, `/runners/admin`, `/runners/admin/**`, `/actuator/**`)는 공개 catch-all 보다 앞선 선언 순서를 유지한다.
- **공개 읽기(GET/HEAD) 전용 catch-all:** `/*`·`/*/*/*` 대신 `HttpMethod.GET, "/**"` 와 `HttpMethod.HEAD, "/**"` 를 `permitAll()` 로 둔다. 핸들러가 없는 미지 경로는 Spring MVC(`NoResourceFoundException` → `BasicErrorController` → `error/4xx.html`)가 정상 HTTP 404(`noindex`)를 반환한다.
- **비읽기 메서드 fail-closed 유지:** `POST`/`PUT`/`PATCH`/`DELETE` 등은 여전히 마지막 `.anyRequest().authenticated()` 에 걸리므로 명시적으로 허용되지 않은 쓰기 엔드포인트는 무인증 접근이 차단된다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 채택/기각 |
|---|---|---|
| `.anyRequest().permitAll()` | 구현 1줄 | 미등록 쓰기(`POST`/`DELETE`) 엔드포인트까지 무인증 노출 위험 → 기각 |
| 2세그먼트 경로만 수동 화이트리스트 유지 | 기존 패턴 유지 | 크롤러가 임의의 2·4+세그먼트 URL(`/blog/post`, `/.well-known/*`)을 조회할 때마다 여전히 `/login` 302 발생 → 기각 |
| **(선택) 보호 네임스페이스 선선언 + `GET`/`HEAD /**` `permitAll()` + `.anyRequest().authenticated()`** | 미지 GET/HEAD 전부 진짜 404, 기존 모든 ADMIN/USER/Actuator 보호 불변, 비읽기 메서드 fail-closed 유지 | 채택 |

## Consequences — 영향

- **긍정:** 존재하지 않는 모든 2세그먼트·4세그먼트 이상 GET/HEAD 요청이 `/login` 리다이렉트 대신 진짜 HTTP 404(`error/4xx.html`, `noindex`)를 반환한다.
- **주의:** 향후 새로운 비공개 GET 엔드포인트(예: 새 어드민·마이페이지 네임스페이스)를 추가할 때는 반드시 `SecurityConfig` 의 `HttpMethod.GET, "/**"` **앞에** 권한 규칙을 선언해야 한다(기존 `/*`·`/*/*/*` 시절과 동일한 불변식).
- **회귀 가드:** `DatedateAuthSecurityTest` (`unknownPublicGetPathsReturn404InsteadOfLoginRedirect`, `unknownMutatingPathRemainsFailClosed`, `unauthenticatedMeSubpathRedirectsToUserLogin`), `StockBotApiSecurityTest`, `TradingApiSecurityTest`, `ActuatorHealthSecurityTest`.

## References

- 관련 코드: `src/main/java/me/singingsandhill/calendar/common/infrastructure/config/SecurityConfig.java`
- 관련 테스트: `src/test/java/me/singingsandhill/calendar/datedate/presentation/DatedateAuthSecurityTest.java`
