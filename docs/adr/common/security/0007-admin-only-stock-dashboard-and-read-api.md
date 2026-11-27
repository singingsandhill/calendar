# ADR-0007: 주식 봇 대시보드·조회 API 전면 관리자 전용

| 항목 | 값 |
|---|---|
| 상태 | Accepted — [ADR 0005](0005-admin-only-stock-bot-control-api.md) 의 후속(P1: 조회 API·대시보드 공개 범위 재검토) 해소 및 대체 |
| 날짜 | 2026-11-23 |
| 도메인 | common / stock |
| 관심사 | 보안 |
| 관련 ADR | [common/security/0003](0003-admin-only-trading-control-api.md) (크립토 전면 ADMIN 선례), [common/security/0005](0005-admin-only-stock-bot-control-api.md) (제어 POST 한정 보호) |
| 관련 문서 | [AdSense 기준선 2026-11-23](../../../audit/adsense-baseline-2026-11-23.md) |

## Context — 무엇이 문제였나

- [ADR 0005](0005-admin-only-stock-bot-control-api.md) 는 `POST /api/stock/bot/**` 만 `ROLE_ADMIN` 으로 막고 `/stock`, `/stock/**`, `GET /api/stock/**` 는 공개 대시보드 위젯 호환을 이유로 `permitAll` 로 남겨 두었다.
- 결과적으로 비로그인 인터넷 사용자가 `/stock` 대시보드와 `/api/stock/positions/**`, `/api/stock/monitoring/**`, `/api/stock/events`, `/api/stock/entry-attempts` 를 통해 봇의 실현·평가 손익, 오픈 포지션, 워치리스트, 실시간 이벤트를 그대로 조회할 수 있었다.
- `robots.txt` 도 `Disallow: /stock/`(후행 슬래시 포함)만 선언해 슬래시 없는 `https://datedate.site/stock` 요청은 크롤 차단 대상에서 빠져 있었다.
- 보안 1순위(계좌·포지션 정보 비노출)뿐 아니라, 일정 조율 서비스 도메인(`datedate.site`)에 주식 자동매매 대시보드가 공개돼 있는 것은 AdSense 사이트 주제 일관성 측면에서도 불필요한 노출이었다.
- 코드 전수 조사 결과 `/api/stock/**` 와 `/stock` 은 `templates/stock/` 외 어떤 공개 페이지에서도 호출·링크되지 않는다.

## Decision — 무엇을 골랐나

`/stock`, `/stock/**`, `/api/stock/**` 전체를 `ROLE_ADMIN` 전용으로 전환해 크립토 모듈([ADR 0003](0003-admin-only-trading-control-api.md))과 동일한 보안 경계를 적용한다.

- `SecurityConfig` 의 포괄 `permitAll`(` /api/**`, `/*`)보다 먼저 `.requestMatchers("/api/stock/**").hasRole("ADMIN")` 과 `.requestMatchers("/stock", "/stock/**").hasRole("ADMIN")` 를 선언하고, 하단의 기존 `/stock`·`/api/stock/**` `permitAll` 규칙을 제거한다.
- 미인증 진입점(`defaultAuthenticationEntryPointFor`)의 `/api/stock/bot/**` 매처를 `/stock`, `/stock/**`, `/api/stock/**` 전체로 확장해 미인증 요청이 카카오 `/login` 이 아니라 러너 어드민 로그인(`/runners/admin/login`)으로 이동하게 한다.
- `robots.txt` 의 `Disallow: /trading/`, `Disallow: /stock/` 을 후행 슬래시 없는 `Disallow: /trading`, `Disallow: /stock` 으로 바꿔 루트 경로와 하위 경로를 모두 차단한다.
- `/api/**` 의 무자격증명 CORS(`allowCredentials=false`)·CSRF 면제는 ADR 0003·0005 와 동일한 논리로 유지한다(`ROLE_ADMIN` 세션 쿠키는 교차출처 스크립트가 전송 불가).

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 채택/기각 |
|---|---|---|
| **(선택) `/stock`·`/api/stock/**` 전면 `ROLE_ADMIN`** | 최소 변경, ADR 0003 크립토와 완전 동형, 대시보드 JS 무변경(동일 출처 세션 쿠키) | 채택 |
| 별도 서브도메인/호스트 분리 | 도메인 격리는 강하지만 DNS·TLS·nginx·세션 쿠키 작업 부담이 크고, 여전히 인증이 필요함 | 기각(현 시점 과설계) |
| 현행 유지(`noindex` 만) | 계좌·포지션 정보 무인증 노출 지속(보안 1순위 위반) | 기각 |

## Consequences — 영향

- **긍정:** 비로그인 사용자·검색 크롤러·카카오 `ROLE_USER` 세션 모두 `/stock` 과 `GET/POST /api/stock/**` 에 접근할 수 없다(미인증 302 → `/runners/admin/login`, `ROLE_USER` 403).
- **부정:** 운영자가 `/stock` 을 확인할 때도 `/runners/admin/login` 로그인 세션이 필요하다(`/trading` 과 동일).
- **회귀 가드:** `StockBotApiSecurityTest`(대시보드·조회·제어 전 경로 미인증 302 `/runners/admin/login`, 카카오 `ROLE_USER` 403, `ROLE_ADMIN` 200), `StockDashboardPageTest`, `StockEntryAttemptApiControllerTest`, `SitemapEndpointTest`(bare `/stock`·`/trading` robots 차단).

## References

- `src/main/java/me/singingsandhill/calendar/common/infrastructure/config/SecurityConfig.java`
- `src/main/resources/static/robots.txt`
- `src/test/java/me/singingsandhill/calendar/stock/presentation/api/StockBotApiSecurityTest.java`
