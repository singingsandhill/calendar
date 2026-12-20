# `/guides` 주간 순차 발행 초안 (Week 1 ~ Week 5)

AdSense 4차 기각 진단 H2("하루에 여러 편을 일괄 게시해 대량 생산형으로 읽히는 위험", [`docs/prompts/adsense-low-value-content-2026-11-23.md`](../../prompts/adsense-low-value-content-2026-11-23.md))와 [ADR common/seo/0017](../../adr/common/seo/0017-guides-consolidation-and-301-redirects.md)(12편 → 정선 5편 통합)의 취지를 지키기 위해, 작성·교정이 끝난 신규 가이드 5편을 이번 배포(Commit 235)에서 분리해 보관한다.

각 초안은 아래 교정까지 완료된 상태다:
- 한국어 본문 마크다운 기호(`**`, `` ` ``) 24곳 전면 제거
- `golden-holidays-meetup-planning` 스크린샷을 설명란 실제 화면(`step2-description.webp`, `ko=800 / en=903`)으로 정합화
- 조건부 수정일 바이라인(`th:if="${article.modified().isAfter(article.published())}"`) 및 `<main id="main-content">` 적용
- 품질 하한 충족(KO ≥ 3,800자, EN ≥ 1,100단어, 메타 설명 120~160자, SERP 제목 예산 KO ≤ 35자 / EN ≤ 60자)

---

## 1. 발행 순서 및 우선순위 (주 1편)

| 주차 | 상태 | 폴더 | 슬러그 | 연계 도구·주제 | 커밋 슬롯 (`git-commit.md`) |
|---|---|---|---|---|---|
| **Week 1** | ✅ 반영 완료 (`2026-12-13`) | *(라이브 편입 완료)* | `golden-holidays-meetup-planning` | `/tools/korean-holidays`, `/tools/d-day` 직결 (중복 0) | Commit 235 통합 |
| **Week 2** | ✅ 편입 완료 (`2026-12-20`, 초안 폴더는 배포 후 삭제) | [`week-2-meetup-budget/`](week-2-meetup-budget/) | `meetup-budget-and-noshow-rules` | `/tools/split-bill` 직결 (차수별 차등 정산·노쇼 기준) | Commit 236 |
| **Week 3** | ⏳ 대기 (12-19 검색어 맞춤) | [`week-3-family-gathering/`](week-3-family-gathering/) | `family-gathering-scheduling` | 검색어 "가족 모임 날짜 정하기" · 부모님 세대 링크 공유·단톡방 문구 3종 | Commit 237 |
| **Week 4** | ⏳ 대기 (12-19 검색어 맞춤) | [`week-4-large-group/`](week-4-large-group/) | `large-group-scheduling-guide` | 검색어 "단체 모임·회식 날짜 정하기" · 10인 이상 단체 모임 (DateDate 10인 한계 솔직 안내 + 조별 분할) | Commit 238 |
| **Week 5** | ⏳ 대기 (선택, 12-19 검색어 맞춤) | [`week-5-midpoint-meeting/`](week-5-midpoint-meeting/) | `midpoint-meeting-planning` | 검색어 "중간 지점 약속 장소" · 타지역·장거리 중간 지점·교통 거점 표 (선택 발행) | Commit 239 |

> 6주차 이후 후보와 "가이드 1편 = 검색어 1개" 원칙은 [`keyword-plan.md`](keyword-plan.md) 참고.

---

## 2. 발행 전 운영 게이트 (필수)

1. **AdSense 심사 중 배포 금지:** 5차 재심사를 요청한 상태라면 판정이 나올 때까지 새 URL을 배포하지 않는다.
   - **트랙 A (권장):** Commit 235(`/contact` + `/tools` 4종 + 정선 가이드 6편[기존 5편 + 1주차 황금연휴] = 33 URL)로 먼저 5차 재심사 진행 → 결과 이후 Week 2부터 주 1편씩 발행.
   - **트랙 B:** 재심사를 미루고 4주간 주 1편씩(Week 2~5) 모두 발행한 뒤, 마지막 편 색인 안정화 후 재심사 요청.
2. **직전 글 색인 확인:** 가능하면 직전 주차 글이 GSC에서 `색인 생성됨`으로 전환된 것을 확인한 뒤 다음 주차를 발행한다(최소 7일 간격).
3. **주말·장외 배포 윈도우:** 단일 컨테이너 모놀리스 특성상 배포마다 5~6분 503 및 봇 재시작이 발생한다([`docs/operations/deployment.md`](../../operations/deployment.md)). 반드시 평일 주식장(08:30~11:40) 외 시간·포지션 정리 후 실행한다.
4. **정직한 게시일:** `GuideSlugs.ALL`에 추가할 때 `published`와 `modified` 모두 **실제 배포일**로 기록한다.

---

## 3. 주간 1편 편입 절차 (약 3분)

예시로 **Week N (`<slug>`)** 편입 시:

1. **템플릿 복사:**
   `docs/seo/drafts/<week-folder>/<slug>.html` → `src/main/resources/templates/guides/<slug>.html`
2. **메시지 블록 추가:**
   - `docs/seo/drafts/<week-folder>/messages.ko.properties` 내용을 `src/main/resources/messages.properties` 끝에 추가
   - `docs/seo/drafts/<week-folder>/messages.en.properties` 내용을 `src/main/resources/messages_en.properties` 끝에 추가
3. **SSOT 등록 (`GuideSlugs.java`):**
   `GuideSlugs.ALL`에 1줄 추가 (`LocalDate.of(YYYY, M, D)` 실제 배포일 기입):
   ```java
   new GuideSlug("<slug>", LocalDate.of(2026, 12, 20), LocalDate.of(2026, 12, 20))
   ```
4. **도구 교차 링크 추가 (해당 주차만 선택):**
   - **Week 2:** `templates/tools/split-bill.html` 및 `templates/tools/index.html` 관련 가이드 목록에 `/guides/meetup-budget-and-noshow-rules` 추가
   - **Week 4:** `templates/tools/split-bill.html` 관련 가이드 목록에 `/guides/large-group-scheduling-guide` 추가
5. **허브 편수 문구 동기화:**
   `messages*.properties`의 `seo.guides.description`, `guides.index.subtitle`, `guides.index.intro.p2` 편수(`6편` → `7편` ... → `10편`) 갱신.
6. **테스트 3종 동기화 & 전체 스위트 검증:**
   - `GuideSlugsTest` (기대 슬러그 목록 + 개수)
   - `GuidesLocaleRenderingTest` (`MARKERS` 고유 KO/EN 마커 추가 — `slugs()` 및 `SerpTitleBudgetTest` 는 `GuideSlugs.ALL` 동적 순회)
   - `SitemapServiceWhitelistTest` (기대 URL 집합 + 개수 `+1`)
   - 실행: `.\gradlew.bat cleanTest test --no-daemon` → 0 failures 확인
7. **커밋·배포:**
   [`docs/guides/git-commit.md`](../../guides/git-commit.md)의 해당 주차 커밋 블록(`Commit 236`~`239`)으로 커밋 후 배포하고, 편입 완료된 초안 폴더는 삭제하고 이 표에 완료일 표기.
