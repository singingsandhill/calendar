# ADR-0019: 전용 `/contact` 페이지 신설 · 브랜드 이메일 통일(`contact@datedate.site`) · `adsense.client` 환경변수 플레이스홀더

| 항목 | 값 |
|---|---|
| 상태 | Accepted (ADR-0013 의 외부 피드백 폼·타서비스 이메일 부분 대체) |
| 날짜 | 2026-12-13 |
| 도메인 | common |
| 관심사 | SEO, 퍼블리셔 신뢰(E-E-A-T), AdSense 운영 준비 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 235 |
| 관련 이슈 | AdSense 5차 재심사 준비 — 통과 사례 대조 원점 재검토 |

## Context — 무엇이 문제였나

4차 AdSense 기각("가치가 별로 없는 콘텐츠") 이후 통과 사례와 라이브 응답을 원점에서 대조 점검한 결과, 퍼블리셔 신뢰(E-E-A-T) 및 승인 후 운영 경로에 3가지 공백이 남아 있었다:

1. **전역 피드백 Google Forms 링크의 익명 `HTTP 401` 반환:**
   - 푸터, `/about`, `/privacy`, `/terms`, `AboutPage` JSON-LD `ContactPoint.url` 에 걸려 있던 Google Forms URL 이 비로그인 크롤러·방문자 요청에 `HTTP 401 (ServiceLogin)` 을 반환했다.
2. **타 서비스명 이메일(`cheongyakplanet@gmail.com`) 노출 및 전용 `/contact` 페이지 부재:**
   - 연락처 이메일의 로컬파트가 DateDate 와 무관한 타 서비스명이어서 사람 리뷰어 관점에서 브랜드 진정성을 저해할 소지가 있었고, 실제 라이브 `/contact` 경로는 예약어 미등록 시절 선점된 빈 오너 대시보드를 `200 OK` 로 응답하고 있었다.
3. **`application.yaml` 의 `adsense.client:` 하드코딩 빈 값(G1):**
   - `adsense.client:` 에 `${ADSENSE_CLIENT:}` 플레이스홀더가 없어, AdSense 승인 직후 서버 `.env` 설정만으로 광고를 활성화할 수 없고 별도 코드 배포가 필요한 구조였다([adsense-readiness-audit-2026-09-26.md](../../../audit/adsense-readiness-audit-2026-09-26.md) G1).

## Decision — 무엇을 골랐나

1. **전용 `/contact` 페이지 신설 (코어 양방향 7번째 페이지):**
   - `HomeController.contact()` + `templates/contact.html` + `SeoService.getContactSeo()` (`ContactPage` + `Organization` + `BreadcrumbList`, `adsEnabled=false`, `hreflangEnabled=true`).
   - `ReservedOwnerIds.RESERVED` 에 `"contact"` 를 추가해 오너 ID 와의 충돌을 차단하고, `WebConfig.PUBLIC_SEO_PATHS`·`SitemapService`(양방향 7페이지)·`robots.txt`(`Allow: /contact`)에 등재한다.
   - `error/5xx.html` 에도 `/contact` 바로가기 버튼을 추가해 장애 시 이탈 경로를 제공한다.
2. **공식 브랜드 이메일 `contact@datedate.site` 전면 통일 & 401 Google Forms 링크 제거:**
   - `footer.html`, `about.html`, `privacy.html`, `terms.html`, `SeoService.java` JSON-LD 의 이메일을 `contact@datedate.site` 로 교체하고, 깨진 외부 Google Forms URL 을 내부 `/contact` 링크로 교체한다.
   - 이메일 수신은 Gabia 도메인 네임서버를 Cloudflare(`DNS 전용 / 회색 구름` 유지)로 이전하고 Cloudflare Email Routing(`contact@datedate.site` → 운영자 Gmail 포워딩)으로 구성했다 (**2026-12-13 설정 완료**, 운영 불변식은 [`docs/operations/deployment.md`](../../../operations/deployment.md) §DNS·이메일 라우팅 참고).
3. **`application.yaml` `adsense.client: ${ADSENSE_CLIENT:}` 플레이스홀더 복원 (G1 해소):**
   - 기본값은 빈 문자열(`adsense.enabled=false`)을 유지해 심사 전 `adsbygoogle.js` 미로드 원칙(ADR-0018)과 홈 `adsEnabled=false` 원칙(ADR-0010)을 그대로 지키면서, 승인 후 `.env` 의 `ADSENSE_CLIENT` 주입만으로 즉시 전환 가능하게 한다.
   - **배포 전 주의:** 서버 `~/apps/calendar/.env` 에 과거 `ADSENSE_CLIENT` 값이 남아 있으면 배포 즉시 `adsbygoogle.js` 가 활성화되므로, 심사 통과 전 배포 시 서버 `.env` 에 `ADSENSE_CLIENT` 가 미설정임을 먼저 확인한다.

## Rationale — 왜 이 선택인가

| 항목 | 대안 | 기각 이유 |
|---|---|---|
| 문의 채널 | Google Forms 권한만 수정해 유지 | 외부 도메인 권한 정책 변경 시 재발 위험이 있고, 별도 `/contact` 신뢰 페이지(About/Contact/Privacy/Terms 4종)를 갖추지 못함 |
| 자체 문의 저장 폼 | DB·SMTP 기반 익명 폼 신설 | 봇 스팸·SMTP 발송 남용·개인정보(이메일) 서버 저장 부담 증가. 공식 이메일 복사 + 메일 앱 열기 + 문의 유형별 가이드는 스팸·PII 부담 0 |
| `adsense.client` | 승인 후 코드 수정·재배포 | 승인 직후 불필요한 배포 윈도우(5~6분 503)를 유발. `${ADSENSE_CLIENT:}` 는 기본 OFF 를 보존하면서 운영 유연성 확보 |

## Consequences — 영향

- **긍정:**
  - Google AdSense 필수 신뢰 페이지 4종(`/about`, `/contact`, `/privacy`, `/terms`)이 모두 익명 `200 OK`·브랜드 이메일(`contact@datedate.site`)·`Organization.sameAs`(GitHub)로 일관되게 완성된다.
  - 전 페이지에서 익명 `HTTP 401` 외부 링크가 완전히 사라진다.
  - 승인 후 `.env` 설정만으로 `adsbygoogle.js` 를 켤 수 있다.
- **부정:**
  - `SitemapService` 양방향 코어 페이지가 6개 → 7개(12 → 14 URL)로 증가한다.
- **회귀 가드:**
  - `ContactPageRenderingTest` (전 공개 페이지에 `cheongyakplanet@gmail.com`·`docs.google.com/forms` 0건, `/contact`·`contact@datedate.site` 존재, `ReservedOwnerIds.isReserved("contact")`)
  - `ProductionConfigDefaultsTest` (`adsense.client` 기본 빈 값 + `ADSENSE_CLIENT` 오버라이드 바인딩)

## References

- 부분 대체: [ADR common/seo/0013](0013-publisher-identity-contact-and-sameas.md)
- 관련 결정: [ADR common/seo/0010](0010-home-ads-script-off-and-cls-diagnosis.md), [ADR common/seo/0016](0016-ko-only-indexing-for-content-pages.md), [ADR common/seo/0018](0018-adsense-meta-runners-disallow-and-home-guide-links.md)
- 관련 코드:
  - `src/main/resources/application.yaml`
  - `src/main/resources/templates/contact.html`
  - `src/main/java/me/singingsandhill/calendar/datedate/presentation/controller/HomeController.java`
  - `src/main/java/me/singingsandhill/calendar/datedate/application/service/SeoService.java`
  - `src/main/java/me/singingsandhill/calendar/datedate/domain/owner/ReservedOwnerIds.java`
