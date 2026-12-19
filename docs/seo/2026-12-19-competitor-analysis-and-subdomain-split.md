# 2026-12-19 경쟁 서비스 분석 · 서브도메인 분리 · SEO/AdSense 감사 정리

> Claude와 나눈 대화에서 검토한 것, 결정한 것, 실제로 바꾼 것, 남은 일을 한곳에 모았다.
> 관련 문서: [ADR common/seo/0021](../adr/common/seo/0021-runners-and-admin-subdomain-split.md),
> [가이드 검색어 계획](drafts/keyword-plan.md), [`git-commit.md`](../guides/git-commit.md) Commit 242.

## 1. 질문: 비슷한 서비스는 왜 광고가 달려 있나

대상: modutime.site(모두의 시간), www.meetsync.co.kr/ko(언제볼까). 세 사이트의 원본 HTML·JS 번들·ads.txt 를 직접 받아 비교.

| | 광고 | 근거 | 시사점 |
|---|---|---|---|
| 모두의 시간 | **카카오 애드핏** (AdSense 아님) | JS 번들에 `kakao_ad_area` 광고 단위 3개(schedule·sideLeft·sideRight), ads.txt·ca-pub 없음 | 애드핏은 "가치 없는 콘텐츠" 류의 콘텐츠 심사가 AdSense 보다 가볍다. 같은 기준으로 비교하면 안 됨 |
| 언제볼까 | **AdSense 자동광고** | `adsbygoogle.js?client=ca-pub-4755…` 로드 + ads.txt, `<ins>` 슬롯 없음 | 사이트 전체가 일정 조율 한 주제. 가이드 12편(발행일 모두 2026-12-16)·템플릿 6개. 승인 시점과 콘텐츠 관계는 확인 불가 |
| DateDate | 미승인 (4회 기각) | 소유권 meta + ads.txt 만, 광고 스크립트 의도적 미로드 | 같은 도메인에 `/runners`(실명 러닝 크루)가 열려 있고 `/stock`·`/trading` 이 로그인 화면으로 이어짐 |

## 2. 질문: 왜 그쪽 SEO 순위가 더 높나 (추정)

한국 구글·네이버 순위는 직접 조회하지 못했다. 사이트 구조 비교로 추정:

- **언제볼까:** Next.js SSR, 7개 언어 hreflang, sitemap 126+ URL, 네이버·Bing 인증, WebSite·Organization 스키마. 브랜드명 자체가 검색어("언제 볼까"), 가이드·템플릿 제목이 검색어 그대로, 첫 화면 H1 에 시즌 키워드(송년회·크리스마스).
- **모두의 시간:** 기술 SEO 는 오히려 약함(HTML 본문 빈 SPA, sitemap.xml 요청 시 index.html 반환). 순위가 높다면 브랜드명=검색어, 앱 웹뷰·공유 링크 트래픽 등 사이트 밖 요인 가능성.
- **DateDate:** sitemap 33 URL, ko·en. 브랜드 "DateDate"가 한국어 검색어와 겹치지 않음. 가이드 분량은 경쟁사보다 많지만 제목이 방법론 중심. (네이버 서치어드바이저는 `static/naver*.html` 파일로 이미 인증돼 있음 — 처음 분석에서 "meta 없음"이라 한 것은 정정)

## 3. 결정과 실행

### 3-1. 러너·관리 영역 서브도메인 분리 (결정: 관리용 서브도메인 하나에 stock·trading 묶기)

- 고려한 대안: 별도 도메인(가장 확실 — AdSense 는 루트 도메인 등록 시 서브도메인까지 같은 사이트로 봄) vs 서브도메인(비용 낮음, 심사자 탐색 동선에서 비관련 화면 제거). → **서브도메인** 선택.
- stock·trading 을 각각 서브도메인으로 둘지 → 둘 다 본인 전용 대시보드라 **`admin.` 하나로 통합**. Cloudflare Zero Trust Access(무료)로 이메일 인증을 추가하는 안은 선택 사항으로 남김.
- **Cloudflare (완료, 2026-12-19):** DNS `runners` CNAME → `datedate.site`(Proxied), `admin` CNAME → `datedate.site`(Proxied). SSL/TLS 모드 Full(strict 아님) 확인 → 원본 인증서 확장 불필요.
- **코드 (Commit 242, `03d0d62` 커밋 완료·배포 대기):** `HostRoutingFilter`(보안 필터 앞, Host 기준 분기, 경로 유지), 메인 `robots.txt` 에서 `/runners`·`/stock`·`/trading` 제거, nginx ③ `server_name` 에 두 호스트 추가, ADR 0021·common CLAUDE.md·ADR 0018 상태 갱신, `HostRoutingFilterTest` 7건. 전체 테스트 193클래스 1,243건 통과.
- **로그인:** 관리자 로그인은 폼 로그인이라 카카오 설정 변경 없음. 세션 쿠키가 호스트 한정이라 새 호스트에서 한 번씩 다시 로그인(계정 동일). 그래서 `admin.` 에서도 `/runners/admin/**`(로그인·로그인 후 이동·로그아웃)를 허용.
- 남은 한계: nginx `/reading/` 프록시는 서브도메인에서도 열림(앱 필터 밖).

### 3-2. 배포 후 접속 주소

| 기존 | 변경 후 | 기존 주소 동작 |
|---|---|---|
| `datedate.site/runners/**` | `runners.datedate.site/runners/**` (루트 접속 시 `/runners`) | 301 자동 이동 |
| `datedate.site/stock/**`, `/trading/**` | `admin.datedate.site/stock/**`, `/trading/**` (루트 접속 시 `/stock`) | **404** — 북마크 변경 필요 |
| 관리자 로그인 | `admin.datedate.site/runners/admin/login` | — |
| 일정 조율·가이드·도구·카카오 로그인 | 변화 없음 | — |

서브도메인 두 곳: `X-Robots-Tag: noindex, nofollow`, `robots.txt` = `Disallow: /`.

### 3-3. 라이브 SEO·AdSense 감사 (2026-12-19)

sitemap 33 URL + 내부 링크 58개 전수 요청.

- **통과:** 전 URL 200(0.15~0.85초), ko 제목 ≤35자·description 120~160자, canonical 자기 참조, H1 1개, img alt 누락 0, JSON-LD 파싱 오류 0, 깨진 내부 링크 0, 미지 경로 404+noindex, ads.txt·소유권 meta pub ID 일치, 개인정보처리방침의 AdSense 필수 고지(제3자 광고 쿠키·맞춤 광고 해제·aboutads.info) 충족, 광고 스크립트 미로드(의도).
- **미비 = 미배포:** 라이브 `og:image`·로고가 아직 `og-image.png`(Commit 241 미반영), 정적 페이지 26개 lastmod 가 빌드 시각(Commit 240 미반영), `/runners` 라이브(Commit 242).
- **콘텐츠:** 가이드 6편 라이브 + 1편 대기. 편당 분량은 충분, 편수와 검색어 정렬이 과제.
- **선택 개선:** 가이드 Article JSON-LD `image` 가 전부 공통 OG 이미지 → 글별 첫 스크린샷으로. Cloudflare 이메일 난독화 때문에 JS 미실행 크롤러에는 연락처가 `[email protected]` 로 보임 → Scrape Shield 의 Email Address Obfuscation 끄기 검토.

### 3-4. 가이드를 검색어 1개당 1편으로 (실행: 초안 3편 조정 + 계획 문서)

- 3~5주차 초안의 ko `title`·`metaTitle`·`summary`·`lead.p1` 첫 문장·`navLabel` 을 검색어에 맞춤: "가족 모임 날짜 정하기", "단체 모임·회식 날짜 정하기", "중간 지점 약속 장소". 본문·슬러그·en 은 유지.
- 6주차 이후 후보(신년회 날짜, when2meet 한국어 대안, 동창회 날짜 잡기, 조별과제 회의 시간, 벚꽃 나들이 날짜)와 원칙은 [`drafts/keyword-plan.md`](drafts/keyword-plan.md). 검색량은 미확인 — 착수 전 네이버 데이터랩·키워드 도구로 확정.
- 라이브 6편: 사용자가 준 GSC 실적(검색어·페이지)을 보고 홈 title("일정 조율 사이트" 추가), `/tools/date-diff` title("날짜 계산기 — 일수·영업일"), 가이드 2편 metaTitle(당일 취소·파토 예의 / 청첩장 모임 예절·시기)만 조정 — Commit 244. 나머지 4편은 유지. 근거 수치는 keyword-plan.md "GSC 실적" 절.
- Search Console 의 영어판 "noindex 로 제외됨" 53건은 ADR seo/0016 의도대로라 조치 없음.

### 3-5. meetsync(언제볼까) 한국어 28페이지 전수 비교 — "통과 비결"

| 항목 | 언제볼까 | DateDate (Commit 242~244 반영 후) |
|---|---|---|
| 가이드 | 12편, 편당 2,600~3,300자, 이미지 0, **12편 모두 2026-12-16 같은 날 게시**, 동일 틀(H2 9개 + 단계 + FAQ + 이어서 보기), Article+FAQPage+Breadcrumb | 6편(+대기 4), 편당 4,300~5,400자, 실제 스크린샷, Article+Breadcrumb (FAQPage 없음) |
| 제목 | 검색어 그대로 + 한 줄 훅 ("회식 날짜 정하기, 눈치 보지 않고 끝내는 순서") | 244 로 4곳 검색어 맞춤, 초안 3편 243 |
| 얇은 페이지 | 템플릿 7개(230~356자)도 index | 없음 |
| 신뢰 페이지 | about·faq·contact·terms·privacy·**updates(릴리즈 노트 v0.1~0.12, 2025-11~2026-06)** | about·faq·contact·terms·privacy·guide, **릴리즈 노트 없음** |
| 사이트 주제 | 일정 조율 하나 | 242 배포 후 하나 (지금은 /runners 라이브) |
| 다국어 | 7개 언어 핵심 페이지 index | ko 중심(콘텐츠 en 은 noindex) |
| 광고 | 자동광고 스크립트를 홈·about·faq·약관·가이드 허브에 로드, 개별 가이드엔 없음 | 미로드(승인 후 env 로 활성화) |
| 도메인 | `.co.kr`, 2025-11 출시 | `.site`, AdSense 4회 기각 이력 |

결론: 콘텐츠 양·깊이는 DateDate 가 앞선다. 언제볼까가 "더 좋은 글"로 통과한 근거는 없다(얇은 템플릿 7개, 같은 날 12편 일괄 게시 — DateDate 가 위험 신호로 피한 것들을 그대로 함). 승인 시점은 알 수 없다.
차이로 남는 것은 ① 처음부터 단일 주제(DateDate 는 242 배포로 해소) ② 릴리즈 노트로 보이는 "계속 운영되는 제품" 신호 ③ 도메인(.co.kr vs .site)·기각 이력 — ③은 공식 근거가 없는 가설이고 바꿀 수도 없다.
후속 후보였던 두 가지는 같은 날 반영(Commit 246, ADR common/seo/0022): `/updates` 업데이트 소식(git 이력에서 배포된 사용자 체감 변경 12건, KO 단독 색인·광고 OFF)과 가이드 FAQPage(화면 FAQ 3문항과 같은 키). FAQ 화면 블록은 원래 있었다. FAQ 리치 결과는 2023-08 이후 권위 사이트 한정이라 SERP 변화는 기대하지 않는다. 일정 페이지(`/{id}/YYYY/MM`)는 임의 ID 로도 200(빈 달력, noindex) — 제품 특성이라 유지.

## 4. 남은 일 (순서대로)

1. Commit 242 는 커밋 완료(`03d0d62`). 남은 커밋: Commit 236(2주차 가이드, 배포 시점은 AdSense 게이트 따름), Commit 243(검색어 조정·정리 문서, 배포 불필요) → Commit 244(GSC 기반 제목 4곳, 다음 배포에 포함).
2. 주말 새벽에 배포 (240·241·236·242 한 번에 라이브 반영). 배포 후 `curl -sI https://datedate.site/runners`(301), `curl -sI https://datedate.site/stock`(404), `curl -s https://admin.datedate.site/robots.txt` 확인, 관리자 재로그인.
3. 관리 대시보드 북마크를 `admin.datedate.site` 로 변경.
4. 재심사 요청 시점은 기존 계획(배포 → 재심사 → 심사 중 가이드 주 1편)과 계획 문서의 "8주·심사 중 배포 금지" 규칙 차이를 감안해 결정.
5. (선택) Cloudflare 이메일 난독화 끄기, 가이드 Article image 개별화, Zero Trust Access.
6. 신년회 가이드는 시즌상 1월 중순 전이 아니면 내년으로.
