# AdSense · GSC · GA4 90일 기준선 기록 (2026-11-23)

> 측정 시각: 2026-11-23 KST (브라우저 콘솔 직접 실측 + 라이브 HTTP/RDAP/TLS 확인).
> 목적: Phase 1~4 실행 전후의 색인·유입·체류 변화를 객관적으로 비교하고, AdSense 재검토 요청 게이트 판정에 사용한다.

---

## 1. AdSense 콘솔 (`pub-7334667748813914`)

| 항목 | 값 |
|---|---|
| 사이트 상태 | `datedate.site` — `주의 필요` (`광고 게재가 준비되지 않은 사이트`) |
| 기각 사유 | `가치가 별로 없는 콘텐츠` (최종 업데이트 `2026-11-11 04:50 KST`) |
| 검토 요청 제한 | `Reviews have been throttled` — `2026-11-24`부터 재요청 가능 |
| 정책 센터 | `현재 정책 위반 문제 없음` |
| 소유권 확인 | 완료 (`✓`) |
| Ads.txt 상태 | 콘솔 `찾을 수 없음` ↔ 라이브 `/ads.txt` `200 OK` (`59B`, `google.com, pub-7334667748813914, DIRECT, f08c47fec0942fa0`) |
| 라이브 광고 코드 | 사이트맵 54 URL 전체 `adsbygoogle.js`·`google-adsense-account` 0건 (`application.yaml` `adsense.client:` 빈 값) |
| 도메인 만료 (RDAP) | 등록 `2025-12-14` / **만료 `2026-12-14 23:59:59Z`** (연장 필수) |
| TLS 인증서 | `2026-10-11` ~ `2027-01-09` (SAN: `datedate.site`, `www.datedate.site`) |

---

## 2. Google Search Console (`https://datedate.site/`)

### 2-1. 색인 생성 (`2026-11-16` 갱신)
- **색인 생성됨:** `44` / **색인 생성되지 않음:** `81`
- 사이트맵 `/sitemap.xml`: `성공`, 마지막 읽은 날짜 `2026-11-21`, 발견된 페이지 **`54`**

| 제외 사유 | 페이지 수 | 주요 내역 |
|---|---:|---|
| ‘NOINDEX’ 태그에 의해 제외됨 | 38 | UGC 일정·오너·`/runners`·`/stock` 등 |
| 적절한 표준 태그가 포함된 대체 페이지 | 26 | `?lang=ko` 25건 + `/runners?lang=en` 1건 |
| 크롤링됨 - 현재 색인이 생성되지 않음 | 8 | **`?lang=en` 6건**(`/use-cases/*`, `/tools/date-diff`, `/terms`) + `/ads.txt`, `/runners/runs/7` |
| 발견됨 - 현재 색인이 생성되지 않음 | 4 | **`?lang=en` 기사 4건**(`annual-dinner-scheduling`, `meeting-place-and-budget`, `timezone-coordination`, `wedding-invitation-gathering`) |
| 찾을 수 없음 (404) | 3 | — |
| 다른 4xx 문제로 차단됨 | 1 | — |
| robots.txt에 의해 차단됨 | 1 | — |

> 구글이 색인을 보류한 `크롤링됨/발견됨 미색인` 12건 중 **10건이 `?lang=en` URL**이다.

### 2-2. 검색 실적 (최근 3개월: `2026-08-22` ~ `2026-11-21`, 웹)

| 구분 | 클릭수 | 클릭 비중 | 노출수 | 노출 비중 | 평균 CTR | 평균 순위 |
|---|---:|---:|---:|---:|---:|---:|
| **전체 (46 URL)** | **1,108** | 100.0% | **30,283** | 100.0% | **3.7%** | **7.3** |
| **한국어/기본 URL (27 URL)** | **1,085** | **97.9%** | **27,159** | **89.7%** | ~4.0% | — |
| **`?lang=en` URL (19 URL)** | **23** | **2.1%** | **3,124** | **10.3%** | **0.7%** | **13.4** |

- 국가별 클릭: **한국 1,076 (97.1%)**, 미국 10 (0.9%), 일본 5, 영국·캐나다·호주·인도·싱가포르 각 2.
- 상위 25개 검색어 전부 한국어 일정 조율 도구 검색어(`약속잡기 사이트` 47클릭/2.1위, `약속 잡기 사이트` 41/2.0위, `일정 조율 사이트` 35/5.1위 등).

### 2-3. 페이지별 검색 실적 (핵심 URL)

| 페이지 | 클릭수 | 노출수 | CTR | 평균 순위 |
|---|---:|---:|---:|---:|
| `/` | **993** (89.6%) | 11,994 | 8.3% | 4.7 |
| `/tools/date-diff` | **8** | **10,828** (35.8%) | **0.1%** | 8.3 |
| `/guides/wedding-invitation-gathering` | 15 | 591 | 2.5% | 10.8 |
| `/guides/scheduling-methods-compared` | 13 | 299 | 4.3% | 8.0 |
| `/guides/last-minute-cancellation-etiquette` (+en) | 11 (+10) | 993 (+861) | 1.1% | 6.6 |
| `/guides/calendar-vs-poll-comparison` | 9 | 104 | 8.7% | 6.2 |
| `/guide` | 5 | 141 | 3.5% | 9.1 |
| `/use-cases/travel-planning` | 5 | 166 | 3.0% | 7.3 |
| `/use-cases/friend-meetup` | 4 | 281 | 1.4% | 8.9 |
| `/use-cases/team-meeting` | 4 | 135 | 3.0% | 13.9 |
| `/guides/scheduling-etiquette` | 4 | 252 | 1.6% | 9.9 |
| `/guides/study-team-project-management` (+en) | 4 (+2) | 175 (+111) | 2.3% | 8.8 |
| `/guides/how-to-pick-a-date` (+en) | 2 (+1) | 247 (+244) | 0.8% | 6.7 |
| `/guides/weekend-vs-weekday-meetup` (+en) | 2 (+1) | 228 (+300) | 0.9% | 7.6 |
| `/guides` | 2 | 153 | 1.3% | 11.4 |
| `/guides/annual-dinner-scheduling` | 1 | 378 | 0.3% | 5.4 |
| `/guides/timezone-coordination` | 1 | 198 | 0.5% | 6.2 |
| `/guides/meeting-place-and-budget` | 1 | 109 | 0.9% | 8.4 |
| `/guides/group-poll-best-practices` (+en) | 1 (+1) | 31 (+94) | 3.2% | 9.4 |
| `/insights/trends` | 1 | 21 | 4.8% | 7.0 |
| `/use-cases/club-activity`, `/use-cases/study-group` | 0 | 189 / 45 | 0% | 8.3 / 7.2 |
| `/about`, `/faq`, `/terms`, `/privacy` | 0 | 74 / 13 / 8 / 8 | 0% | 5.0~7.3 |

---

## 3. Google Analytics 4 (`datedate` / `a378029662p516824378`, 최근 90일: `2026-08-25` ~ `2026-11-22`)

### 3-1. 전체 요약 및 표면별 비중

| 구분 | 조회수 | 전체 비중 | 활성 사용자 | 평균 참여 시간 |
|---|---:|---:|---:|---:|
| **전체 (2,800 경로)** | **24,053** | 100.0% | **5,121** | **1분 16초** |
| **동적 UGC (일정·오너, noindex)** | **~19,949** | **~82.9%** | ~3,970+ | **1분 24초** |
| **홈 (`/`)** | **2,866** | **11.9%** | 1,953 | 16초 |
| **그 외 색인 콘텐츠·도구 전체 (28 경로)** | **882** | **3.7%** | — | 1~46초 |
| 앱/부가 경로 (`/me`, `/recap*`, `/runners*`, `/stock/`) | 356 | 1.5% | — | — |

- 채널별 세션(총 9,091): Direct `5,782 (63.6%)`, Organic Search `2,165 (23.8%)`, Organic Social `932 (10.3%)`, Referral `64 (0.7%)`, AI Assistant `38 (0.4%)`.
- 국가/언어: **한국이 전체 참여 세션의 96.97%**(5,599/5,774), 한국어 브라우저 94.63%.
- `?lang=en` 유입(`방문 페이지 + 쿼리 문자열` 필터): **585회(전체의 2.43%)**, 대부분 공유된 UGC 일정 링크(`/pega/2026/9?lang=en` 등). 영문 콘텐츠 랜딩은 미미(`timezone-coordination?lang=en` 11회·0초 등).

### 3-2. 색인 콘텐츠·도구 페이지별 90일 조회수 (GA4)

| 페이지 | 조회수 | 활성 사용자 | 평균 참여 시간 |
|---|---:|---:|---:|
| `/guide` | 215 | 161 | 20초 |
| `/tools/date-diff` | 103 | 92 | 9초 |
| `/insights/trends` | 76 | 52 | 10초 |
| `/guides` (허브) | 46 | 34 | 3초 |
| `/guides/last-minute-cancellation-etiquette` | 38 | 38 | 24초 |
| `/guides/how-to-pick-a-date` | 33 | 24 | 6초 |
| `/guides/scheduling-methods-compared` | 28 | 27 | 46초 |
| `/guides/wedding-invitation-gathering` | 26 | 26 | 31초 |
| `/guides/timezone-coordination` | 16 | 16 | 1초 |
| `/guides/calendar-vs-poll-comparison` | 15 | 15 | 8초 |
| `/guides/study-team-project-management` | 15 | 15 | 9초 |
| `/guides/annual-dinner-scheduling` | 13 | 13 | 10초 |
| `/guides/group-poll-best-practices` | 12 | 11 | 36초 |
| `/guides/scheduling-etiquette` | 12 | 12 | 18초 |
| `/guides/weekend-vs-weekday-meetup` | 11 | 11 | 12초 |
| `/guides/meeting-place-and-budget` | 7 | 7 | 1초 |
| `/use-cases/*` 전체 (6 경로 합계) | 106 | 78 | **6초** |
| `/about` / `/privacy` / `/terms` / `/faq` | 36 / 27 / 24 / 23 | 28 / 23 / 23 / 15 | 1~5초 |
| `/stock/` (부가) | 1 | 1 | 3초 |
| `/runners*` (9 경로 합계) | 108 | 17 | 34초 |

---

## 4. 기준선에서 도출된 Phase 2·3 핵심 의사결정 근거

1. **영문 콘텐츠 색인 축소 근거 확정**: `?lang=en`은 전체 클릭의 **2.1%(23/1,108)**, 전체 조회의 **2.4%**에 불과하며, GSC 미색인(`크롤링됨/발견됨`) 12건 중 **10건이 `?lang=en`**이다. 콘텐츠 페이지(`/guides/*`, `/use-cases/*`, `/insights/trends`)의 `?lang=en` 색인 제외(UI 전환은 유지)가 저품질 색인 희석을 직접 줄인다.
2. **`/guides/*` 12편 데이터 기반 감량·집중 대상 확정**:
   - **유지·전면 개편 (5편, DateDate 데이터·도구·실제 검색 성과 중심)**:
     1. `scheduling-methods-compared` (13클릭, **46초** — DateDate 핵심 주제)
     2. `calendar-vs-poll-comparison` (9클릭, **8.7% CTR** — 도구 비교)
     3. `how-to-pick-a-date` (2클릭·33조회 — DateDate 핵심 기능·실측 리드타임/겹침률 데이터로 개편)
     4. `wedding-invitation-gathering` (15클릭, **31초** — 실제 검색 유입 1위 기사, DateDate 활용 흐름·스크린샷 보강)
     5. `last-minute-cancellation-etiquette` (ko 11 + en 10 = 21클릭, **24초** — 실제 검색 유입 상위, 일정 재조율 흐름과 결합)
   - **통합(`301`)·감량 후보 (7편, 저유입·저체류·일반론)**:
     - `meeting-place-and-budget` (1클릭, 7조회, **1초**) → `/guides/how-to-pick-a-date` 또는 `/insights/trends`로 통합
     - `timezone-coordination` (1클릭, 16조회, **1초**) → `/guides/scheduling-methods-compared`로 통합
     - `annual-dinner-scheduling` (1클릭, 13조회, 10초, 10명 한계 모순) → `/guides/how-to-pick-a-date`로 통합
     - `weekend-vs-weekday-meetup` (2클릭, 11조회, 12초) → `/insights/trends` 요일 데이터 리포트로 통합
     - `group-poll-best-practices` (1클릭, 31노출) → `/guides/how-to-pick-a-date`로 통합
     - `scheduling-etiquette` (4클릭, 12조회) → `/guides/last-minute-cancellation-etiquette`로 통합
     - `study-team-project-management` (4클릭, 15조회, 9초) → `/use-cases/study-group`으로 통합
3. **최대 미개척 성장 지렛대 — `/tools/date-diff`**:
   - **10,828 노출(전체 사이트 노출의 35.8%, 평균 8.3위)**을 이미 확보하고 있으나 클릭이 **8건(CTR 0.1%)**뿐이다. 한국 공휴일·영업일·D-Day 기능 및 SERP 제목/설명 개선만으로 색인 도구 페이지의 자연 검색 클릭을 크게 늘릴 수 있다.
4. **도구(82.9%) → 색인 페이지(3.7%) 전환 동선**:
   - 월 400~600건의 실제 일정(평균 체류 1분 24초)에서 `/insights/trends`, `/tools/date-diff`, 개편된 핵심 `/guides/*`로 이어지는 자연스러운 내부 동선이 AdSense 기준 ③("실제 사용자 관심 유도·유지")을 가장 직접적으로 끌어올린다.
