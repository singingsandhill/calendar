# Stock Module

Gap & Pullback trading bot for Korean stocks via Korea Investment Securities API.

> 결정 근거 (UniverseBuilder, TP 비순차화, 동시성 3-레이어, PAPER/BACKTEST 모드 등)
> 는 [`docs/adr/stock/`](../../../../../../../docs/adr/stock/) 참고.

## Trading Flow

```
08:30  PreMarket    -> UniverseBuilder.refreshStaticOnly() (pinned ∪ fallback-codes — 거래량순위 미호출, ADR-0010)
09:20  Screening    -> rank 이 top-N 미달인 스냅샷이면 거래량순위 재시도(refreshIfDegraded, ADR-0006·0010)
                       미달 시 fallback-codes 를 합집합으로 보강 + UNIVERSE_DEGRADED 이벤트
                       -> Floor filter + composite score ranking (top N) + email alert (첨부는 09:20 시점 스냅샷)
09:20~ Trading loop -> Every 5s (polling-interval-seconds): risk check -> state update -> enter if ready
11:20  Final Exit   -> Force close all remaining positions (`exit.final-exit-time` 은 청산 cron 과 동일하게 11:20 유지)
```

휴일 차단: `stock.trading.holidays` (yyyy-MM-dd 리스트). 주말은 cron `MON-FRI` 으로 차단.

## State Machine

임계는 모두 `application.yaml` 의 `stock.entry.*` 운영값 (Java 기본값도 동일하게 정합 —
yaml 키 누락 시 구식 값 회귀 방지):

```
WATCHING      -> Price >= Open x (1 + high-threshold-percent: 1.5%)      -> HIGH_FORMED
HIGH_FORMED   -> Price <= High x (1 - pullback-min-percent:  1.5%)       -> PULLBACK
PULLBACK      -> Price >= PullbackLow x (1 + bounce-threshold-percent: 0.5%, ADR algorithm/0014) -> ENTRY_READY
                 (+ 진입 검증 2/3 통과 — 체결강도·호가 불균형·풀백 지속 3~15분,
                    풀백 시작시각 미기록은 FAIL — 데이터 부족 ≠ 통과)
                 단 눌림 지속시간 3~15분은 필수 — `entry.require-pullback-duration`, ADR algorithm/0013
ENTRY_READY   -> Buy order executed                                      -> ENTERED
ENTRY_READY   -> 주문 단계 실패 entry.max-open-attempts(3)회               -> ENTRY_FAILED (비활성·종결)
                 (실패 후 open-retry-interval-seconds 30초 안엔 재시도 안 함, ORDER_UNCONFIRMED 는
                  세지 않고 미확인 매수가 스윕에 판정될 때까지 재주문 보류 — ADR infrastructure/0009)
ENTERED       -> All exits completed                                     -> EXITED

PULLBACK      -> Price < High x (1 - pullback-max-percent: 5.0%)         -> FILTERED_OUT (too deep)
```

**기준 고점(High)** = `max(현재가, 시세 stck_hgpr 당일고가)` 이고 HIGH_FORMED 동안 매 틱 따라 올라간다. PULLBACK 중 신고가면
풀백 저점·시작 시각을 지우고 HIGH_FORMED 로 되돌린다. 형성 첫 틱 가격으로 고정하던 시절엔 09:20 이전 갭 고점을 몰라
당일고가 대비 5~11% 밀린 종목을 1.5% 눌림으로 오인했다 ([ADR algorithm/0012](../../../../../../../docs/adr/stock/algorithm/0012-pullback-high-tracks-intraday-high.md)).

풀백 하한 1.5% 근거: 1.0~1.3% 얕은 풀백은 TP2 기대 이득이 비용 게이트(실효 0.43% +
시간감쇠 최소수익)를 못 넘어 구조적으로 익절 불가 ([ADR 0009](../../../../../../../docs/adr/stock/algorithm/0009-entry-floor-and-trailing-cost-alignment.md)).

## Exit Rules (operating values from `application.yaml`)

| Type | Condition (yaml = Java default) | Action |
|------|----|----|
| Stop Loss | `max(PullbackLow × (1 - risk.pullback-stop-buffer-percent: 1.0%), Entry × (1 - risk.max-stop-loss-percent: 2.0%))` — 통상 진입가 대비 약 -1.2% | Sell 100% |
| TP1 | `entry.tp1-percent: 5.0` (Entry +5%) | Sell `tp1-ratio: 0.5` (진입수량의 50%, 잔여수량 캡) |
| TP2 | Price >= DayHigh | Sell `tp2-ratio: 0.6` (잔여의 60%, 설정값 사용) |
| TP3 | `entry.tp3-percent: 10.0` (**Entry** +10%) | Sell remaining |
| Trailing | `risk.trailing-stop-percent: 2.0` (-2.0% from high, 손익분기 하한 — 3.8% 는 본전 스탑으로 퇴화해 축소, [ADR 0009](../../../../../../../docs/adr/stock/algorithm/0009-entry-floor-and-trailing-cost-alignment.md)) | Sell remaining |
| Time Exit | Time >= 11:20 KST (종목당 3회 재시도, 실패 시 메일 알림) | Sell 100% |

**일일 손절 한도:** 당일 손절 `risk.max-daily-stop-losses`(1)건 후 신규 진입 중단 (ADR algorithm/0015).

매도 원장(`StockTrade.fee`)에도 매도 비용(수수료+거래세)이 기록된다 — ETF·ETN 은 거래세 면제라 세금 0 (ADR algorithm/0015) — 포지션 손익과 동일 비용 모델.

TP1·TP2·TP3 는 *독립 트리거* (선행 의존 제거). 강한 트리거 우선 발동.
**앵커는 모두 고정값** — 손절은 풀백저가(진입 근거), TP1·TP3 는 진입가, TP2 는 당일고가.
매 틱 갱신되는 당일고가를 TP3 앵커로 쓰면 도달 불가였다 ([ADR 0007](../../../../../../../docs/adr/stock/algorithm/0007-exit-structure-recalibration.md)).
트레일링은 부분익절(TP1·TP2·TP3 중 하나)이 발생하면 활성화되고, 활성화 시점에 스탑가가 즉시 설정된다.
레거시 `risk.stop-loss-percent` 는 손절 계산에 사용되지 않는다(키만 보존).

Time-decay take profit: minimum profit threshold decreases linearly from
`risk.min-profit-threshold` (0.5%) at `trading.trading-loop-start` (09:20) toward
`risk.min-profit-threshold-late` (0.1%) just before `exit.final-exit-time` (11:20), and is 0 from 11:20,
making TP triggers easier to hit later in the session (`StockRiskService.calculateTimeDecayThreshold`).
**종점은 설정에서 유도한다** — 상수 09:10/15:15 시절엔 봇 운영 창이 곡선의 약 36% 만
지나가 후반 구간이 도달 불가였다 (ADR algorithm/0001·0009·0010). `Clock` 빈으로 시간
의존 코드 결정성 테스트 가능.

**TP 순이익 게이트 (TP1·TP2·TP3 공통):** 위 표의 가격 조건이 충족돼도 그것만으로 익절되지
않는다. `tryFireTp` 가 `수수료차감 손익률 − 슬리피지 ≥ 시간감쇠 최소수익` 을 확인하고
미달이면 발동을 **건너뛴다** — **TP2(당일고가 도달)도 예외가 아니다**
(`StockRiskService:128-170`). 즉 가격 트리거는 필요조건일 뿐이고, 실제 발동 여부는 비용
차감 후 순이익이 결정한다.

**비용 모델** (`StockProperties.Risk`) — 위 "실효 0.43%" 의 구성:
수수료 `commission-rate` 0.015% × 2(왕복) + 매도 거래세 `sell-tax-rate` 0.20%
= 왕복 수수료 0.23%, 여기에 시장가 슬리피지 `slippage-buffer` 0.2% 를 더한
`getEffectiveExitCostRate()` = **0.43%**. 이 값이 트레일링 손익분기 하한이자 위 순이익
게이트의 비용 기준이다. (`StockCostModel` 이라는 클래스는 없다 — 테스트명만 그렇고 로직은
`StockProperties.Risk` 에 있다.)

## 운영 모드 / 동시성 / 관측성

- **`Bot.Mode {LIVE, PAPER, BACKTEST}`** — 모든 주문 진입부 모드 가드 (분기점은 주문 4개 메서드뿐 —
  시세·호가·잔고는 모드 무관 실 API, 따라서 PAPER 도 스크리닝·상태머신·리스크·손익 기록이 전부 동작).
  `BACKTEST` 는 현재 PAPER 와 동일(히스토리 fixture 미구현). **기본값 PAPER**,
  LIVE 는 `STOCK_BOT_MODE=LIVE` 로만 opt-in (ADR stock/modes/0002). 주문 POST 는 비멱등이라
  무재시도(`executePostNoRetry`, ADR stock/infrastructure/0005), 대시보드(`/stock*`)와 조회·제어 API
  (`/api/stock/**`) 전체는 `ROLE_ADMIN` 전용 (ADR common/security/0007).
- **PAPER 가상 예수금·체결** ([ADR stock/modes/0004](../../../../../../../docs/adr/stock/modes/0004-paper-cash-ledger.md)) —
  PAPER/BACKTEST 사이징은 실계좌가 아니라 `PaperCashLedger` 를 쓴다: 거래일마다 `bot.paper-cash`(기본 1,000만원,
  env `STOCK_BOT_PAPER_CASH`)에서 시작해 당일 `SIM-` 체결(매수 금액+수수료 차감, 매도 금액−수수료·세금 가산)을
  **DB 에서 매번 재계산**(재시작 정합). `getAvailableCash()`·`getBuyableQuantity()` 는 LIVE 에서만 호출.
  시뮬레이션 체결가 = 요청가 ± `paper.slippage-percent`(0.2%) 를 `KrxTickSize`(주식 7단계 / ETF·ETN 2,000원
  미만 1원·이상 5원)로 매수 올림·매도 내림. `GET /api/stock/bot/status` 의 `mode`·`paperAvailableCash`(LIVE 면 null).
- **`Semaphore(8, fair)` (KisRestClient)** + **`StockCodeLocks` (per-symbol ReentrantLock)** + **`ThreadPoolTaskScheduler(pool=4)`** 동시성 3-레이어.
- **체결강도 데이터 소스** — 시세 TR(FHKST01010100, inquire-price)에는 체결강도 필드가 없다.
  스크리닝 Floor 3·진입 검증의 체결강도는 주식현재가 체결(FHKST01010300, inquire-ccnl)의
  `tday_rltv`(최신 행)를 `KisRestClient.getTradeStrength()` 로 조회하며, 실패/부재 시 null →
  데이터 부족 처리 ([ADR stock/infrastructure/0007](../../../../../../../docs/adr/stock/infrastructure/0007-trade-strength-source-inquire-ccnl.md)).
- **종목명 데이터 소스** — 스크리닝이 쓰는 시세·체결·호가 TR 3종에는 종목명 필드가 없다.
  `Stock.stockName` 은 Floor 통과 종목에 한해 주식기본조회(CTPF1002R, `search-stock-info`, 실전 전용)의
  `prdt_abrv_name`(없으면 `prdt_name`)을 `KisRestClient.getStockInfo()` 로 조회해 채우고, 실패/필드 부재 시
  null → 종목코드로 대체(종전 동작) + `ScreeningStats.nameUnresolved` 요약 WARN·`SCREENING_SUMMARY` 키
  ([ADR stock/infrastructure/0008](../../../../../../../docs/adr/stock/infrastructure/0008-stock-name-source-search-stock-info.md)).
  같은 응답의 `scty_grp_id_cd` 로 **`Stock.productType`**(ST·KN → STOCK, EF·FE → ETF, EN → ETN, 그 밖·부재 =
  null 모름)을 채운다 — PAPER 호가단위·일일 리포트 "상품 유형별" 분해에 쓰고, `universe.excluded-product-types`(기본 `[]`)에 든 유형은
  스크리닝에서 뺀다(모르는 유형은 안 뺌). ETF·ETN 제외는 데이터가 반대 방향이라 보류
  ([ADR stock/algorithm/0011](../../../../../../../docs/adr/stock/algorithm/0011-product-type-and-deferred-etf-etn-exclusion.md)).
- **주문 신뢰성** ([ADR stock/infrastructure/0006](../../../../../../../docs/adr/stock/infrastructure/0006-order-pre-persistence-and-fill-backfill.md)) —
  매수는 주문 *전* `PENDING` 거래 선영속화 → 응답 성공 시 ODNO 부착 + 당일주문체결조회로
  **실체결가·수수료 backfill**(포지션 진입가도 실체결 기준). 응답 유실분은 트레이딩 루프
  시작부 `reconcileUnconfirmedOrders()` 가 원장과 대조해 고아 체결이면 포지션을 생성(무보호 제거),
  12틱 내 미발견이면 CANCELLED.
- **재시작 복구** ([ADR stock/modes/0003](../../../../../../../docs/adr/stock/modes/0003-protection-only-recovery-on-restart.md)) —
  기동 시 오픈 포지션이 있으면 `recoveryMode` 로 자동 재개: 리스크 루프·시간청산은 동작하되
  **신규 진입은 차단**. 관리자 `start()` 시 해제. `BotStatus.recoveryMode` 로 노출.
  오픈 포지션이 없으면 `bot.auto-start`(기본 false, env `STOCK_BOT_AUTO_START`)일 때만 기동 시 `start()`
  (`BOT_AUTO_STARTED`, [ADR stock/modes/0005](../../../../../../../docs/adr/stock/modes/0005-auto-start-on-boot.md)).
- **보유 중 가격 경로(MFE/MAE)** ([ADR stock/observability/0004](../../../../../../../docs/adr/stock/observability/0004-position-price-excursion.md)) —
  리스크 루프가 손절·익절 판정 전에 `recordPriceExcursion` → `stock_positions.max/min_price_since_entry`, API `mfePercent`·`maePercent`.
  손절·TP 폭 재보정은 이 데이터로만 한다.
- **분봉 수집·리플레이** ([ADR stock/observability/0005](../../../../../../../docs/adr/stock/observability/0005-minute-bar-collection-and-replay.md)) —
  `stock_minute_bar`(09:00~11:30 1분봉, PK 일·종목·분)·`stock_universe_day`·`stock_bar_fetch_log`(장부: COMPLETE/NO_DATA 확정, PARTIAL/FAILED 3회까지 재시도 → 중복 호출·저장 없음).
  매 거래일 15:40 `MinuteBarScheduler`(직전 5거래일 따라잡기, 730일 보관), 백필은 `POST /api/stock/bars/backfill?from&to`(장중 08:00~15:35 거부)·`GET /status`·`GET /coverage`.
  판정은 순수 함수 `PullbackStateMachine`·`EntryGate`·`ExitRules` 에 있고 서비스와 리플레이(엔진 `stock/application/replay`, 러너 `src/test/.../stock/replay`, `./gradlew replay --tests '*StockReplayRunnerTest*' -Dreplay.db=<H2 사본>`, 화면 겹쳐 보기 `GET /api/stock/replay`)가 같이 쓴다 — 진입·청산 규칙은 이 함수에서 바꾼다.
- **`TradeEvents` 로거** + **KST 자정 회전** + **`BotStatus.{recoveryMode, lastTradingTickAt, lastScreeningResult, apiCallsLast5min}`** 메트릭.
- **`StockBotConfigValidator`** — 기동 시(`ApplicationReadyEvent`) 유효 설정 1줄 요약 + 위험/부정합(LIVE 모드, 빈 유니버스, floor>entry, 메일 미설정) WARN. 진단 전용, 동작 불변.
- **스크리닝 침묵 실패 가드** — 유니버스가 있는데 `Selected: 0` 이면 탈락 버킷을 WARN.
  버킷은 **원인별로 분리**돼 있다: `openPriceMissing`/`zeroTradeStrength` (구 `dataInsufficient`),
  `gapBelowFloor`/`gapAboveCeiling` (구 `gapFiltered`) — 합산 카운터로는 2026-07-20~23 의
  4일 연속 0건에서 근본 원인을 특정할 수 없었다. 합계는 `ScreeningSnapshot` 의 파생 접근자로 유지.
- **09:20 스크리닝 메일** — 본문 최상단에 유니버스 크기(`rank`/`fallback`/`pinned` 내역)를
  인쇄하고, 보장 하한 `min(rank-api-top, fallback-codes 수)`(rank 비활성이면 fallback 수)보다
  작으면 경고 문구를 붙인다 — rank 가 top-N 을 채우면 폴백을 대체하므로 30/30 이 정상. "스크리닝 조건" 블록은
  `scoring.enabled` 분기로 **실제 적용되는 임계**를 출력 (score 모드에서 legacy 키를
  인쇄하던 문제 — 08-03 에 실효 갭 상한 15% 를 10% 로 표시).
- **거래정지·VI 가드** ([ADR algorithm/0008](../../../../../../../docs/adr/stock/algorithm/0008-screening-selection-and-cost-model.md)) —
  시세 응답의 `iscd_stat_cls_code`/`temp_stop_yn`/`mrkt_warn_cls_code`/`sltr_yn` 로
  `KisQuoteResponse.isTradable()` 판정. 스크리닝 Floor 0번 + **진입 직전 재확인**.
  필드 부재는 거래 가능으로 간주(무회귀)하되 전 종목 부재 시 WARN.
- **일일 실적 리포트** ([ADR observability/0002](../../../../../../../docs/adr/stock/observability/0002-daily-performance-report.md)) —
  11:40 cron 으로 승률·실현손익·청산 사유·진입 거절 사유·상품 유형별 분해를 집계해 메일 + `DAILY_REPORT` 이벤트.
  PAPER 실측(LIVE 전환 전제조건)의 데이터원.
- **영속성/외부호출 효율** ([ADR stock/infrastructure/0004](../../../../../../../docs/adr/stock/infrastructure/0004-n-plus-one-and-batch-candle.md)) —
  N+1 조회 제거 + `CandleService` 배치 처리 + KIS 조회 재시도.
- **복원·운영 모드** ([ADR stock/observability/0003](../../../../../../../docs/adr/stock/observability/0003-signal-restore-and-mode.md)) —
  어댑터는 저장된 값을 그대로 되돌린다(`StockSignal.restore`·`StockTrade.restore`·`StockCandle.restore`·
  `Stock.restoreAuditTimestamps`, `StockPosition.reconstitute` 의 createdAt·누적 청산 total_exit_*). 생성자·팩토리로 복원하면
  시각이 조회 시각이 되고 CANCELLED 가 PENDING 으로 되살아났다. `stock_trades.mode`·`stock_positions.mode` 는 처음 저장할 때
  어댑터가 현재 `stock.bot.mode` 를 찍고, `StockPositionService` 의 표시·집계 조회(open/closed/all/range)와 11:40 리포트는
  **현재 봇 모드** 행만 본다(NULL = 백필 전 레거시 → LIVE 취급). 리스크 루프·최종청산·`countOpenPositions` 는 필터하지 않는다.

## Presentation (`/api/stock/**` · `/stock*`)

`/stock`, `/stock/**`, `/api/stock/**` 전체가 `ROLE_ADMIN` 전용이며, 미인증 요청은 `/runners/admin/login` 으로 리다이렉트된다
([ADR common/security/0007](../../../../../../../docs/adr/common/security/0007-admin-only-stock-dashboard-and-read-api.md)).

| 컨트롤러 | 경로 |
|---|---|
| `StockBotApiController` | `/api/stock/bot` — GET status + POST start·stop·pause·resume·emergency-close (전부 ADMIN) |
| `StockPositionApiController` | `/api/stock/positions` — open·closed·pnl/summary |
| `StockMonitoringApiController` | `/api/stock/monitoring` — active·state/{state} |
| `StockEventApiController` | `/api/stock/events` — 진입/청산 + 풀백·고점형성 시그널을 시각순으로 병합한 이벤트 스트림 |
| `StockSignalApiController` | `/api/stock/signals/{stockCode}` |
| `StockTradeApiController` | `/api/stock/trades/{stockCode}` |
| `StockEntryAttemptApiController` | `/api/stock/entry-attempts?date=` — 검증 단계(EntryAttempt) + 주문 단계 실패(Stock 사유·횟수·시각) (ADR infrastructure/0009) |
| `StockDashboardController` | `/stock`, `/stock/history`, `/stock/settings` (Thymeleaf, ADMIN) |

> `domain/candle` (`StockCandle`, `CandleInterval`, `StockCandleRepository`) 는 현재
> application·presentation 에서 **호출처가 없는 비활성 스캐폴딩**이다. 캔들 기반 로직을
> 새로 붙일 때 여기서 출발하되, 지금 동작에는 관여하지 않는다.

- **화면 판단 카드** ([ADR stock/observability/0006](../../../../../../../docs/adr/stock/observability/0006-trading-screens-decision-cards.md)) — 화면·API 시각은 `ServerTime`/`@kst` 로 한국 시각(DB 는 JVM 시간대 그대로). 성과는 `StockPerformanceService`(`/api/stock/performance`), 새 매매 규칙을 배포하면 `RULE_VERSIONS` 에 적용일을 한 줄 추가.
