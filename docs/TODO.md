# 프로젝트 TODO — 전체 현황판

> 모듈·주제별 상세 백로그를 한 화면에 모은 **입구 문서**다. 항목은 짧게 쓰고, 이유·절차·검증은 링크한 상세 문서에 둔다.
> 커밋 대기 목록은 [`guides/git-commit.md`](guides/git-commit.md) 가 원천이다(완료 여부는 표시가 아니라 `git log` 로 확인).
> 마지막 갱신: 2026-12-20

## 상세 백로그

| 범위 | 문서 |
|---|---|
| 데이터 분석(GA4·GTM·BigQuery) | [`data-analysis/04-todo.md`](data-analysis/04-todo.md) |
| 주식 봇 재보정 | [`stock/todo.md`](stock/todo.md) |
| 코인 트레이딩 | [`trading/backlog.md`](trading/backlog.md) |
| AdSense 저가치 콘텐츠 대응 계획 | [`prompts/adsense-low-value-content-2026-11-23.md`](prompts/adsense-low-value-content-2026-11-23.md) |
| 주간 가이드 발행 절차 | [`seo/drafts/README.md`](seo/drafts/README.md) |

## 지금 할 일

### 분석 — 투표 후 만들기 카드 (Commit 257)
- [x] 2026-12-20 GTM 트리거 정규식에 `create_cta_shown`·`create_cta_clicked` 추가, 버전 5 게시.
- [ ] Commit 257 커밋·배포 (카드 → 홈 시작 폼, `schedule_created` 에 `entry_point=post_vote_cta`, [ADR datedate/ux/0009](adr/datedate/ux/0009-post-vote-create-cta-to-home-start-form.md)).
- [ ] 배포 후 GTM 에 `DLV - entry_point` 변수 + GA4 태그 매개변수 `entry_point` 추가·게시 (또는 `business-events-import.json` 병합 가져오기).
- [ ] GA4 관리 > 맞춤 정의 > 측정기준 `entry_point`(이벤트 범위) 등록. 상세: [04-todo P0-4](data-analysis/04-todo.md#p0-4-투표-후-만들기-카드-귀속-entry_point).
- [ ] 4주 뒤 측정: 일정당 참여자(기준 2.8), CTA 노출→클릭→`entry_point=post_vote_cta` 생성 ([ADR datedate/ux/0008](adr/datedate/ux/0008-schedule-kakao-share-summary-and-create-prompt.md) 판정 기준).

### 커밋 대기 (실행 순서: 254 → 255 → 256 → 257, 문서 258~262 순서 무관)
- [ ] Commit 254 트렌드 합의 블록·도구 3종 계산 예시·FAQ (가장 먼저 실행, 공유 파일은 `build/commit-257-shared.patch`, `SeoService.java` 는 `-p` 로 254 헝크만).
- [ ] Commit 255 P2 기술 위생(정적 텍스트 UTF-8·`robots.txt` `/updates` 미러·가이드 `Article` JSON-LD 기사별 이미지 + 잔여 `SeoService.java`).
- [ ] Commit 256 초기 렌더 가시성·헤더 1024px·메뉴 UGC URL 보강·P1 내부 동선·언어 토글.
- [ ] Commit 257 (위 분석 항목 + 이 현황판 갱신).
- [ ] Commit 258 외부 링크 전략·채널별 프롬프트, 259 네이버 연말 회고, 260 GitHub Pages 카드 교체안, 261 velog 원고, 262 Week 6 시즌 가이드 초안 (문서만, 순서 무관).
- [ ] Commit 263 일정 화면 편집 모드(참여자 이름 수정·삭제, 투표 항목 삭제) — 256·257 다음에 실행 ([ADR datedate/domain/0017](adr/datedate/domain/0017-edit-mode-rename-delete.md)). `/updates` 소식은 Commit 267 에 포함(263 이 같은 날 안 나가면 267 의 편집 모드 문장 삭제).
- [ ] Commit 269 UX 점검 신청 전 항목 + 일정 삭제 30일 보관·되돌리기 — 262~268 을 모두 커밋한 뒤 마지막에 실행 ([ADR datedate/domain/0018](adr/datedate/domain/0018-schedule-soft-delete-30-days.md)).
- [ ] 루트 `package-lock.json` 은 실수 산물로 보임 — 커밋하지 말고 정리 여부 결정.

### AdSense 재심사
- [ ] 2026-12-27(일) 새벽 Week 6 신년회 가이드 + `/updates` 소식 2건 배포 = Commit 267 (12-27 당일 커밋, 262 다음·263 앞. 공유 메시지는 `build/commit-267-shared.patch`).
- [ ] 배포 직후 새 가이드·도구 예시 버튼·트렌드 합의 블록 실측, GSC 새 가이드 색인 요청 → 1/2~3 재심사 신청.
- [ ] 2027-01-03 무렵 GSC 색인·GA4 콘텐츠 유입 확인.
- [ ] 2027-01-04 주 재심사 신청 (새 글 직전 배포 시 색인 안정화 후 1-11 주). 심사 중엔 가이드만 주 1편, 주말 새벽 배포.
- 신청 전 개선
  - [x] 2026-12-20 Cloudflare Scrape Shield Email Address Obfuscation OFF 라이브 확인 — 비-JS `curl` 기준 `/contact`(ko·en)·`/`·`/about`·`/privacy`·`/terms` 전 페이지 평문 `contact@datedate.site` 노출, `/cdn-cgi/l/email-protection`·`__cf_email__` 0건.
  - [x] `/insights/trends` 요일별 비율: 평평하면 한 문장, '모두 되는 날' 합의 블록 추가 — Commit 254 대기 ([ADR datedate/domain/0016](adr/datedate/domain/0016-meetup-report-consensus-and-flat-weekday.md)).
  - [x] 도구 3종(date-diff·d-day·split-bill) 계산 예시·FAQ 2문항씩·FAQPage — Commit 254 대기 ([ADR common/seo/0023](adr/common/seo/0023-tool-worked-examples-and-faqpage.md)).
  - [ ] 254 배포 후 `/insights/trends` 합의 블록 실제 분포 확인 (한쪽으로 쏠리면 다시 판단).
  - [x] 가이드 `Article` JSON-LD `image` 기사별 WebP 스크린샷 개별화 (`og:image` 는 1200×630 공용 카드 유지) — Commit 255 대기.
- [ ] 재심사 결과 뒤 '약속 시간 정하기' 가이드.

### 외부 링크·검색
- [ ] GitHub Pages datedate 카드 교체 + calendar 저장소 About 에 Website 입력 ([체크리스트](seo/external-posts/github-pages/CHECKLIST.md)).
- [ ] 네이버 블로그 연말 회고 게시, 티스토리 1편, 디스콰이엇 등록.
- [ ] GSC 주 1회 순위 확인 ('일정 조율 사이트', '약속잡기 사이트', date-diff 제목 변경 효과).

### 주식 봇
- [ ] MFE/MAE 30건 축적 대기 후 재보정 ([stock/todo.md](stock/todo.md) P0-1). `stock/todo.md` 자체도 아직 미커밋.

### 범위 밖으로 발견만 한 것
- [x] `ToolsRenderingTest` 의 `/tools/korean-holidays` 3건(기본 연도 탭, FAQPage ko·en) 실패 — 테스트만 있던 화면 구현을 추가 (2026-12-25, Commit 266 대기).
- [x] 일정 화면 헤더의 '일정 만들기' 가 주최자 ID 로 생성 모달을 열던 문제 — 내가 만든 일정이 아니면 홈 시작 폼으로 보낸다 (2026-12-25, Commit 269 대기).
- [ ] [`adr/README.md`](adr/README.md) 의 총 ADR 수 표기(128)가 실제 파일 수와 다름.
