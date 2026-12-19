# ADR-0022: 업데이트 소식 페이지(`/updates`)와 가이드 FAQPage 구조화 데이터

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-19 |
| 도메인 | common (datedate 화면) |
| 관심사 | SEO, AdSense "가치가 별로 없는 콘텐츠" 대응 — 운영 신호 |
| 관련 커밋 | `docs/guides/git-commit.md` Commit 246 |
| 관련 이슈 | 경쟁 서비스(언제볼까) 비교 — `docs/seo/2026-12-19-competitor-analysis-and-subdomain-split.md` §3-5 |

## Context — 무엇이 문제였나

- AdSense 기각 사유는 4회 모두 "가치가 별로 없는 콘텐츠". 비교 대상 언제볼까(meetsync)는 `/updates` 변경 이력을 공개해
  "지금도 운영되는 서비스"라는 신호를 주고, 가이드마다 Article + FAQPage + BreadcrumbList JSON-LD 를 낸다.
- DateDate 는 1년 동안 기능을 꾸준히 추가했지만(git 이력) 사용자에게 보이는 기록이 없다.
- 가이드 7편은 이미 화면 하단에 FAQ 3문항을 보여 주지만 JSON-LD 는 Article + BreadcrumbList 뿐이었다.

## Decision — 무엇을 골랐나

1. **`/updates` 업데이트 소식 페이지**
   - SSOT `datedate/domain/release/ReleaseNotes`(record `ReleaseNote(key, date, itemCount)`, 최신순). 문구는
     `updates.note.<key>.title` / `.item1..N` (ko·en).
   - 싣는 기준: 배포돼 사용자가 체감하는 변경만, git 커밋 날짜 기준. 내부 리팩터링·SEO 설정·관리자/러너/주식 기능, 미배포 기능은 싣지 않는다.
   - SEO: WebPage(`dateModified` = 최신 소식 날짜) + BreadcrumbList, KO 단독 색인(`koOnlyRobots`, ADR-0016), 광고 OFF,
     sitemap `bilingual=false`·lastmod = `ReleaseNotes.latestDate()`. 푸터 도움말 영역에 링크. `updates` 는 오너 ID 예약어.
2. **가이드 FAQPage** — `SeoService.getGuideArticleSeo` 가 `guides.article.<slug>.faq.q1` 이 있으면 FAQPage(3문항)를
   JSON-LD 배열 끝에 붙인다. 화면 FAQ 와 같은 메시지 키를 써서 둘이 어긋나지 않는다(`GuideFaqStructuredDataTest`).
   문항 수 `GUIDE_FAQ_COUNT = 3` 은 템플릿의 `#numbers.sequence(1, 3)` 과 같아야 한다.

## Consequences — 결과

- 새 기능을 배포할 때 `ReleaseNotes` 맨 앞에 항목을 추가하고 ko·en 문구를 쓴다. 미래 날짜는 `ReleaseNotesTest` 가 막는다.
- Google 은 2023-08 부터 FAQ 리치 결과를 정부·보건 등 권위 사이트에만 보여 준다. FAQPage 는 검색 결과 모양을 바꾸지 못할 가능성이 크고,
  기대 효과는 "화면 내용을 기계가 읽기 쉽게" 정도다. 해가 없고 비용이 작아 넣는다.
- `/updates` 는 콘텐츠 분량이 작아 광고를 켜지 않는다. 승인 판단에 주는 효과도 직접적이지 않다(운영 신호 보강용).

## Alternatives — 버린 안

- 커밋 로그 자동 노출: 내부 용어·관리자 기능이 섞여 사용자에게 의미가 없다.
- 가이드 FAQ 문항 확장(5개 이상): 본문 내용 변경이라 가이드 `modified` 갱신과 검수가 필요해 이번 범위에서 제외.
