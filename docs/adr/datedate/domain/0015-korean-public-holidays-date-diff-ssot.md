# ADR-0015: 날짜 계산기(/tools/date-diff) 2025~2027 한국 관공서 공휴일 SSOT · D-Day · SERP 강화

| 항목 | 값 |
|---|---|
| 상태 | Accepted — [ADR common/seo/0020](../../common/seo/0020-tools-suite-and-staged-guide-rollout.md) 에서 `HolidayEntry` 한/영 메타데이터·`goldenBreaksForYear()` 연휴/연차 산출을 추가해 `/tools/korean-holidays` 와 공유하고 라우팅을 `ToolsController` 로 이전 (2026-12-13). 노동절을 관공서 공휴일로 반영해 46일 → 48일 (2026-12-27, 아래 "개정") |
| 날짜 | 2026-11-27 |
| 도메인 | datedate |
| 관심사 | 도메인 모델 / 도구 실용성 |
| 관련 ADR | [common/seo/0014](../../common/seo/0014-serp-title-budget-and-meta-title.md) (SERP 제목 예산), [common/seo/0016](../../common/seo/0016-ko-only-indexing-for-content-pages.md) (KO 단독 색인) |
| 관련 문서 | [AdSense 기준선 2026-11-23](../../../audit/adsense-baseline-2026-11-23.md) |

## Context — 무엇이 문제였나

- 90일 GSC 기준선에서 `/tools/date-diff` 는 1,353회 노출 대비 0클릭(CTR 0%, 평균 순위 11.4위)에 머물렀다.
- 기존 날짜 계산기는 주말 제외(평일만 계산)만 지원하고 공휴일 FAQ 에 "향후 공휴일 자동 보정 기능을 검토 중입니다"라고 적어 두어, 한국 사용자가 "영업일 계산기·공휴일 제외·D-Day" 검색 의도로 유입되더라도 실사용 가치가 떨어졌다.
- 이미 `stock` 모듈(`application.yaml` 의 `stock.trading.holidays`)에 2026~2027 KRX 휴장일이 있으나, 거기에는 거래소 고유 휴장(노동절 5/1, 연말 휴장 12/31)이 섞여 있어 일반 관공서 공휴일 기준과 다르며 2025년분도 없다.

## Decision — 무엇을 골랐나

1. **`datedate/domain/tool/KoreanPublicHolidays` 단일 진실원 신설:**
   - 2025~2027년 대한민국 관공서 공휴일·대체공휴일 중 **평일(월~금) 46일**만 정적 불변 목록으로 관리한다(우주항공청 월력요항·천문연 데이터 및 2026년 제헌절 공휴일 재지정 반영).
   - `stock` 모듈의 KRX 휴장일(`application.yaml`)과 분리해 도메인 경계를 지키고, 거래소 고유 휴장(노동절·연말 휴장)은 제외한다.
   - `HomeController.dateDiff()` 가 `KoreanPublicHolidays.isoDates()` 를 모델로 주입해 `tools/date-diff.html` JS 가 외부 API 호출 없이 즉시 영업일을 계산한다.
2. **UI·실용 기능 및 SERP CTR 강화:**
   - `#excludeKrHolidays` 체크박스 추가(체크 시 `#workingDaysOnly` 자동 연동, 평일 토글 해제 시 공휴일 토글도 자동 해제) 및 제외된 공휴일 수 요약 표시.
   - `#diffDday` 배지(`D-Day` / `D-N` / `D+N`) 및 모임·연말 실전 프리셋(`오늘부터 30일`, `올해 남은 일수`) 추가.
   - SERP `<title>` 을 예산(ko 35자/en 60자) 안에서 `날짜·영업일 계산기 (공휴일·D-Day) | DateDate` (33자)로 개선하고, 공휴일 안내·FAQ 문구에서 구 문구("검토 중")를 실제 2025~2027 지원 범위 안내로 교체하며 `/guides/how-to-pick-a-date`·`/guides/wedding-invitation-gathering` 내부 링크를 보강한다.

## Rationale — 왜 이 선택인가

| 대안 | 장단점 | 채택/기각 |
|---|---|---|
| 공공데이터포털 특일 정보 API 런타임 호출 | 연도 자동 확장 | API 키·장애·지연 의존성 추가, 정적 도구 페이지 가용성 저하 → 기각 |
| `stock.trading.holidays` 직접 참조 | 리스트 1곳 관리 | `datedate`→`stock` 도메인 경계 침범 + KRX 고유 휴장(5/1·12/31) 혼입 + 2025년 부재 → 기각 |
| **(선택) `datedate/domain/tool/KoreanPublicHolidays` 정적 SSOT** | 0ms 지연, 외부 장애 무관, 도메인 경계 유지, 단위 테스트로 평일·정렬 불변식 고정 | 채택 |

## Consequences — 영향

- **긍정:** `/tools/date-diff` 가 외부 의존성 없이 2025~2027년 한국 공휴일·대체공휴일 제외 영업일과 D-Day 를 즉시 계산하고, SERP 제목·설명에 핵심 검색 의도(영업일·공휴일·D-Day)를 반영한다.
- **부정 / 유지보수:** 2028년 이후 공휴일은 2027년 말 우주항공청 월력요항 발표 후 `KoreanPublicHolidays` 에 연 1회 추가해야 한다(화면 안내·FAQ 에 2025~2027 지원 범위와 근로자의 날·사내 휴무 수동 보정 안내를 명시).
- **회귀 가드:** `KoreanPublicHolidaysTest`(46일·평일·정렬·설/추석 영업일 차감·KRX 휴장 미포함), `DateDiffPageRenderingTest`(체크박스·D-Day·공휴일 주입·프리셋·FAQ·관련 링크), `SerpTitleBudgetTest`, `SeoServiceI18nTest`.

## 개정 2026-12-27 — 노동절 반영 (46일 → 48일)

- **문제:** 이 결정은 노동절을 KRX 고유 휴장으로 보고 제외했다. 그러나 2026년 4월 「관공서의 공휴일에 관한 규정」 개정으로 노동절은 제헌절과 함께 2026년부터 관공서 공휴일이고 대체공휴일도 적용된다. 2027년 5월 1~5일 연차가 1일이 아닌 2일로 나왔고, 5월 영업일이 하루 많았다.
- **결정:** `2026-05-01`(노동절)과 `2027-05-03`(노동절 대체공휴일)을 추가한다. 2026년 16일, 2027년 15일, 합계 48일. 2025-05-01 은 지정 전이라 넣지 않는다. 연말 휴장(12/31)은 계속 제외한다. 위 본문의 "46일"과 "노동절 제외"는 이 개정이 대체한다.
- **문구:** 두 도구의 안내·FAQ·계산 예시와 황금연휴 가이드(ko/en)를 함께 고쳤다. 상시 5인 미만 사업장은 대체공휴일을 유급휴일로 줄 의무가 없다는 안내를 넣었다.
- **회귀 가드:** `KoreanPublicHolidaysTest` 가 두 날짜, 2025-05-01 제외, 2026·2027년 5월 1~5일 연차 1일, 5월 영업일 18일을 고정한다.
- **출처:** 우주항공청 「2027년 월력요항」(2026-06-29) https://www.kasa.go.kr/prog/plcyBrf/brief/kor/sub01_01_04/view.do?plcyBrfNo=431

## References

- `src/main/java/me/singingsandhill/calendar/datedate/domain/tool/KoreanPublicHolidays.java`
- `src/main/java/me/singingsandhill/calendar/datedate/presentation/controller/HomeController.java`
- `src/main/resources/templates/tools/date-diff.html`
- `src/test/java/me/singingsandhill/calendar/datedate/domain/tool/KoreanPublicHolidaysTest.java`
- `src/test/java/me/singingsandhill/calendar/datedate/presentation/controller/DateDiffPageRenderingTest.java`
