# ADR-0021: 러너 크루·주식/트레이딩 관리 영역을 서브도메인으로 분리 (`runners.`·`admin.datedate.site`)

| 항목 | 값 |
|---|---|
| 상태 | Accepted (ADR-0018 의 `/runners` robots 차단 결정을 대체 — "서브도메인 분리 보류"를 해제) |
| 날짜 | 2026-12-19 |
| 도메인 | common |
| 관심사 | SEO, AdSense 사이트 주제 일관성, 인증 경계 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 242 |
| 관련 이슈 | AdSense 5차 재심사 준비 — 경쟁 서비스(언제볼까) 대비 사이트 주제 일관성 점검 |

## Context — 무엇이 문제였나

- 2026-12-19 라이브 점검에서 `datedate.site/runners`(97 Runners, 실명 포함)가 `noindex` 로 여전히 같은 호스트에서 열렸고, `/stock`·`/trading` 은 `/runners/admin/login` 으로 302 됐다. 심사자가 사이트를 돌아다니면 일정 조율과 무관한 러닝 크루·로그인 화면을 만난다.
- AdSense 승인으로 자동광고를 쓰는 경쟁 서비스(meetsync.co.kr)는 전 경로가 일정 조율 한 주제였다.
- `robots.txt` 의 `Disallow: /runners`·`/stock`·`/trading` 은 크롤만 막을 뿐 사람(심사자)의 탐색은 막지 못하고, 비공개 경로 이름을 공개 파일에 나열한다.

## Decision — 무엇을 골랐나

1. Cloudflare DNS 에 `runners`·`admin` CNAME → `datedate.site`(Proxied) 추가. nginx ③ 서버 블록 `server_name` 에 두 호스트 추가 (SSL 모드 Full 이라 원본 인증서 확장 불필요).
2. 앱 하나는 그대로 두고 `HostRoutingFilter`(보안 필터보다 먼저)가 Host 로 영역을 가른다. **경로는 바꾸지 않는다.**
   - `datedate.site`/`www`: `/runners/**` → 러너 호스트 301(경로·쿼리 유지). `/stock`·`/trading`·`/api/stock`·`/api/trading`(하위 포함) → 404 (로그인 302 아님).
   - `runners.datedate.site`: `/runners/**`·정적 리소스만. `/` → `/runners` 301, 관리 경로 → 관리 호스트 301, 그 외 → 메인 301.
   - `admin.datedate.site`: 관리 경로 + `/runners/admin/**`(폼 로그인·로그인 후 기본 이동·로그아웃)·정적 리소스만. `/` → `/stock` 301, 러너 공개 경로 → 러너 호스트 301, 그 외 → 메인 301.
   - 두 서브도메인은 `X-Robots-Tag: noindex, nofollow` + `robots.txt` 전체 차단(`Disallow: /`).
   - 세 호스트가 아닌 요청(localhost, 배포 게이트 `localhost:8081`, 테스트)은 통과.
3. 메인 `robots.txt` 에서 `/runners`·`/stock`·`/trading` Disallow 를 뺀다.

## Rationale — 왜 이 선택인가

| 항목 | 대안 | 기각 이유 |
|---|---|---|
| 분리 방식 | 별도 도메인 | AdSense 는 루트 도메인 등록 시 서브도메인을 같은 사이트로 본다 — 완전 단절은 별도 도메인이 확실하지만 도메인·인증서·카카오 설정 비용이 크다. 심사자의 탐색 동선에서 비관련 화면을 없애는 것이 이번 목표 |
| 경로 | 서브도메인에서 `/runners` 접두사 제거(내부 forward) | 템플릿 링크 37곳·폼 로그인 URL·`SecurityConfig` 매처·CSRF 예외를 모두 바꿔야 한다. 경로 유지로 변경 0 |
| 관리자 로그인 | 관리 호스트에서 러너 호스트 로그인으로 보냄 | 세션 쿠키는 호스트 한정 — 호스트를 건너면 로그인이 풀린다. 로그인·이동·로그아웃이 한 호스트에서 끝나야 함 |
| 메인의 관리 경로 | 관리 호스트로 301 | 메인 호스트에 관리 영역의 존재와 위치를 알리지 않기 위해 404 |

## Consequences — 영향

- **긍정:** 메인 호스트에서 일정 조율 외 화면이 사라진다. `robots.txt` 가 비공개 경로 목록을 노출하지 않는다.
- **부정:**
  - 관리자는 새 호스트에서 한 번 다시 로그인해야 한다(계정 동일). 러너 관리와 주식·트레이딩 관리는 호스트가 달라 로그인도 각각이다.
  - 기존 북마크(`datedate.site/stock` 등)는 404 — `admin.datedate.site/stock` 으로 바꿔야 한다.
  - nginx 의 `/reading/` 프록시는 ③ 블록 공유라 서브도메인에서도 열린다(앱 필터 밖).
  - AdSense 관점에서 서브도메인은 여전히 같은 사이트로 묶인다.
- **회귀 가드:** `HostRoutingFilterTest`, `SitemapEndpointTest.robotsTxtDoesNotNamePrivateAreas`

## References

- 대체 대상: [ADR common/seo/0018](0018-adsense-meta-runners-disallow-and-home-guide-links.md) §2
- 관련: [ADR common/security/0001](../security/0001-runner-admin-only-form-login.md), [0007](../security/0007-admin-only-stock-dashboard-and-read-api.md), [ADR common/infrastructure/0002](../infrastructure/0002-nginx-in-compose-and-certbot-webroot.md)
- 관련 코드: `common/infrastructure/config/HostRoutingFilter.java`, `src/main/resources/static/robots.txt`, `deploy/nginx/datedate.conf`
