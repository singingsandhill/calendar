# Schedule Application Layer

> 결정 근거: [`docs/adr/datedate/`](../../../../../../../../docs/adr/datedate/) —
> Schedule 애그리거트 불변식, Selection JSON 컨버터, 자동 생성 제거 등.

## Services

- **OwnerService** - 멱등 owner 생성 (`getOrCreateOwner`). 단, GET `/{ownerId}` 는
  owner 를 생성하지 않음 — 미존재 owner 는 dashboard 빈 상태 + HTTP 404
  ([ADR](../../../../../../../../docs/adr/datedate/domain/0004-no-owner-auto-create-on-get-dashboard.md)).
  생성 경로는 POST /start 와 schedule 생성뿐.
  랜덤 생성 경로는 예외 — `generateAvailableOwnerId()` 가 `OwnerIdGenerator`(40×40 단어 ×
  1000~9999 = 14,400,000 조합) 후보 중 `existsById` 를 통과한 것만 내고, `createOwner()` 는
  이미 존재하면 `OwnerIdTakenException`(409). 재진입이 정상인 직접 입력과 달리 랜덤 ID 의
  중복은 충돌이라 남의 페이지로 흘려보내지 않는다
  ([ADR](../../../../../../../../docs/adr/datedate/domain/0007-collision-free-random-owner-id.md)).
- **ScheduleService** - (ownerId, year, month) 기준 CRUD. 일정 미존재 시 자동 생성 X →
  create 페이지 분기 ([ADR](../../../../../../../../docs/adr/datedate/domain/0003-no-auto-create-on-missing-schedule.md)).
  `updateSchedule(…, weeks, description)` 은 null 인 값은 그대로 두고, 바뀐 것이 있을 때만 저장한다(설명 `""` = 지우기,
  최대 500자 — `Schedule.changeDescription`, [ADR](../../../../../../../../docs/adr/datedate/domain/0011-schedule-description.md)).
  삭제는 소프트 삭제다 — `deletedAt`·`deletedOwnerId` 를 남기고 `owner` 를 비워 같은 달을 다시 만들 수 있게 한다. 30일 안에 `restoreSchedule`,
  지나면 `purgeExpiredSchedules`. 일정을 건너뛰어 하위 테이블을 직접 집계하는 쿼리는 삭제분을 빼야 한다 (ADR datedate/domain/0018)
- **ParticipantService** - 스케줄당 최대 10명 / 중복 이름 검증. 한도 값은 `Schedule.MAX_PARTICIPANTS` 하나 — 웹 템플릿과 일정 상세 API(미니앱)는 `ScheduleDetailResponse.maxParticipants` 로 받는다 ([ADR](../../../../../../../../docs/adr/datedate/domain/0010-participant-cap-10.md)).
  `renameParticipant`·`deleteParticipant` 는 이름 문자열로 저장된 시간·장소·메뉴 표까지 함께 바꾸거나 지운다. 새 참여자 색은
  아무도 안 쓰는 첫 색(`Schedule.nextColorIndex`) ([ADR 0017](../../../../../../../../docs/adr/datedate/domain/0017-edit-mode-rename-delete.md)).
- **LocationService** - 장소 투표 (add/delete/vote/unvote).
- **MenuService** - 메뉴 투표 (URL 포함, add/delete/vote/unvote).
- **TimeSlotService** - 시간 투표 (add/delete/vote/unvote). 후보 날짜는 참여자 누군가 저장한 날만
  (`Schedule.hasAvailabilityOn`, 아니면 `InvalidTimeSlotException` 400), 같은 날짜·시간대 중복 409.
  30분 단위·자정 넘김 없음은 `TimeSlot` 생성자가 검증
  ([ADR](../../../../../../../../docs/adr/datedate/domain/0009-time-slot-vote.md)).
- **PopularityService** - 표수순(동점은 최근 등록 우선) 장소/메뉴 인기 순위
  ([ADR 0012](../../../../../../../../docs/adr/datedate/domain/0012-popularity-order-votes-first.md)). 노출 기준: 집계 후
  서로 다른 일정 2개 이상 + 합산 최소 2표 + 비속어 블록리스트 + 공개 순위 외부 URL 비노출(영문 뷰는 한글 UGC 인기 블록 숨김), 홈·트렌드·top 전역 적용
  ([ADR 0006](../../../../../../../../docs/adr/datedate/domain/0006-popularity-exposure-criteria.md), [ADR 0014](../../../../../../../../docs/adr/datedate/domain/0014-popularity-multi-schedule-and-ugc-hygiene.md)).
- **SeoService** - 페이지 타입별 SEO 메타데이터 (i18n + JSON-LD 포함). BreadcrumbList 는
  `breadcrumbJsonLd()` 한 곳에서만 생성 — 기본 홈 → 현재 페이지 2단계, 허브가 있는 use-case·guides·tools
  상세는 홈 → 허브 → 페이지 3단계(가시 breadcrumb 도 같은 계층), **모든 `ListItem` 에 `item` 필수**
  ([ADR 0008](../../../../../../../../docs/adr/common/seo/0008-breadcrumb-item-on-every-listitem.md),
  [ADR 0012](../../../../../../../../docs/adr/common/seo/0012-breadcrumb-hub-hierarchy.md),
  [ADR 0020](../../../../../../../../docs/adr/common/seo/0020-tools-suite-and-staged-guide-rollout.md)).
  guides 계열: `getGuidesIndexSeo()`(CollectionPage, 광고 없음) + `getGuideArticleSeo(slug)`
  (Article JSON-LD — datePublished/dateModified 는 `GuideSlugs` SSOT 정선 7편[기존 5편 + 1주차 황금연휴 + 2주차 회비·정산], 저자 Organization,
  [ADR 0011](../../../../../../../../docs/adr/common/seo/0011-guides-editorial-hub.md),
  [ADR 0017](../../../../../../../../docs/adr/common/seo/0017-guides-consolidation-and-301-redirects.md),
  [ADR 0020](../../../../../../../../docs/adr/common/seo/0020-tools-suite-and-staged-guide-rollout.md)).
  tools 계열: `getToolsIndexSeo()`(CollectionPage, 광고 없음) + `getDateDiffSeo()`·`getKoreanHolidaysSeo()`·
  `getDDaySeo()`·`getSplitBillSeo()`(WebApplication + 3단계 BreadcrumbList, KO 단독 광고,
  [ADR 0020](../../../../../../../../docs/adr/common/seo/0020-tools-suite-and-staged-guide-rollout.md)).
  코어 7페이지(`/`, `/guide`, `/about`, `/contact`, `/privacy`, `/terms`, `/faq`)만 한/영 양방향 색인(`hreflangEnabled=true`)이고,
  콘텐츠·도구 페이지(`/guides*`, `/use-cases*`, `/tools*`, `/insights/trends`)는 한국어 단독 색인
  (EN `?lang=en` 은 `noindex, follow` + `adsEnabled=false`, 양 로케일 `hreflangEnabled=false`,
  [ADR 0016](../../../../../../../../docs/adr/common/seo/0016-ko-only-indexing-for-content-pages.md),
  [ADR 0019](../../../../../../../../docs/adr/common/seo/0019-contact-page-brand-email-and-adsense-client-placeholder.md),
  [ADR 0020](../../../../../../../../docs/adr/common/seo/0020-tools-suite-and-staged-guide-rollout.md)).
  홈·about·contact 의 Organization JSON-LD 에 공식 이메일 `contact@datedate.site` + `sameAs`(운영자 GitHub — About·Contact 화면에도 링크,
  [ADR 0013](../../../../../../../../docs/adr/common/seo/0013-publisher-identity-contact-and-sameas.md),
  [ADR 0015](../../../../../../../../docs/adr/common/seo/0015-operator-github-link-on-about.md),
  [ADR 0019](../../../../../../../../docs/adr/common/seo/0019-contact-page-brand-email-and-adsense-client-placeholder.md)).
  기사 `<title>`·og:title 은 `metaTitle` 키 우선(h1·headline 은 긴 `title`) — 제목 예산 ko 35/en 60
  ([ADR 0014](../../../../../../../../docs/adr/common/seo/0014-serp-title-budget-and-meta-title.md)). `/faq` FAQPage 는
  화면과 같은 `faq.q1~q14/a1~a14` 키로 빌드. use-case 의 FAQPage·HowTo 도 화면의 FAQ·진행 순서와 같은 키다 —
  마크업한 질문·답·단계 이름이 화면 텍스트에 없으면 `StructuredDataVisibilityTest`(사이트맵 전 URL 렌더)가 실패한다.
  가이드 기사도 화면 FAQ 3문항(`guides.article.<slug>.faq.q1~q3`)으로 FAQPage 를 JSON-LD 끝에 붙인다(`GUIDE_FAQ_COUNT` = 템플릿 반복 수).
  도구 3종(date-diff·d-day·split-bill)도 화면 FAQ 키로 FAQPage 를 붙인다 — 문항 수 상수(`DATE_DIFF_FAQ_COUNT`·`D_DAY_FAQ_COUNT`·`SPLIT_BILL_FAQ_COUNT`)
  = 템플릿 `#numbers.sequence` 상한, 계산 예시 숫자는 `ToolExamplesAndFaqTest` 가 재계산해 대조
  ([ADR 0023](../../../../../../../../docs/adr/common/seo/0023-tool-worked-examples-and-faqpage.md)).
  `getUpdatesSeo()` — `/updates` 업데이트 소식(WebPage `dateModified` = `ReleaseNotes.latestDate()`, KO 단독 색인, 광고 없음).
  소식 SSOT 는 `datedate/domain/release/ReleaseNotes`(최신순, 배포된 사용자 체감 변경만)
  ([ADR 0022](../../../../../../../../docs/adr/common/seo/0022-updates-page-and-guide-faqpage.md)).
- **InsightsService** - 집계 인기 통계 (`/insights/trends`) + 모임 데이터 리포트 `getMeetupReport(today)` — 참여자+일정 `JOIN FETCH` 1회·일정 생성 시각 1회를
  `MeetupReportCalculator`(순수 계산, 표본 하한 요일 300/월별 30/리드타임 30/합의 30, 최근 12개월)에 넘긴다
  ([ADR 0013](../../../../../../../../docs/adr/datedate/domain/0013-meetup-data-report.md)). 합의 블록 = 최다 겹침일에 빠진 인원
  (전원/1명/2명 이상)·1명이 고른 날짜 중앙값, 요일 비율 차 ≤ 3%p 면 화면은 막대 대신 한 문장
  ([ADR 0016](../../../../../../../../docs/adr/datedate/domain/0016-meetup-report-consensus-and-flat-weekday.md)).
- **AppUserService** - 카카오 프로필 upsert (`kakaoId` unique, 재로그인 시 닉네임·프로필·lastLoginAt 갱신).
- **UserActivityService** - 로그인 사용자 활동 이벤트(참여·투표·일정생성) append-only 기록,
  (userId, type, targetId) 중복 방지, REQUIRES_NEW + 예외 삼킴으로 본 동작 무영향
  ([ADR](../../../../../../../../docs/adr/datedate/domain/0005-user-activity-event-recap.md)).
- **RecapService** - 연간 recap on-the-fly 집계 (오너 계열 + 활동 계열), 스냅샷 없음.
- **RecapShareService** - (userId, year) 멱등 공유 토큰 발급, 연도 범위 검증(2024~현재).

## 도메인 불변식 위치

`Schedule` 애그리거트가 직접 담당 (참가자 한도, 중복, 주차 변경) —
[ADR](../../../../../../../../docs/adr/datedate/domain/0001-schedule-aggregate-invariants.md).
서비스는 트랜잭션·리포지토리 호출만, 비즈니스 규칙은 도메인 메서드.

`Participant.selections` (`List<Integer>`) 는 `SelectionListConverter` (JPA
`AttributeConverter`, `infrastructure/persistence/converter/`) 로 JSON 직렬화 —
[ADR](../../../../../../../../docs/adr/datedate/domain/0002-selections-json-converter.md).

## Transaction Pattern

Class-level `@Transactional(readOnly = true)`, write methods override with `@Transactional`.
