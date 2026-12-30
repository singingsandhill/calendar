# Trading Module

Crypto algorithmic trading bot for Bithumb. Uses MA/RSI/Stochastic with divergence detection.

> 결정 근거: [`docs/adr/trading/strategy/`](../../../../../../../docs/adr/trading/strategy/) —
> 8지표 컨센서스(±128, P2-7 모멘텀 가중 하향 후; 원 ±135), MA 수렴 억제, 적자 매매 방지 가드.

## 매매 전략 선택 `trading.bot.strategy` ([ADR strategy/0012](../../../../../../../docs/adr/trading/strategy/0012-btc-daily-trend.md))

- **`DAILY_TREND` (yaml 운영값, KRW-BTC)** — `TrendStrategyService` 가 `RegimeCalculator` 로 MA 20/30/40/50/60 판정(±1%),
  `TradingBotService.executeTrendStep` 이 몫별 보유와의 차이를 메운다. 포지션은 `entrySource=TREND` + `trendMaDays`, 출구는 `TREND_EXIT` 뿐.
  LIVE 매수는 `trading.trend.live-approved=true` 일 때만.
- **`MINUTE_SIGNAL` (Java 기본값)** — 아래 8지표 신호·출구 규칙. `DAILY_TREND` 에서는 신호를 기록만 하고 매매하지 않는다.

## Trading Flow

```
Bithumb API -> Candles -> Indicators -> Divergences -> Signals -> Trade Execution
                                                           |
                                      Risk Management <- Position Tracking
```

## Risk Levels

- Stop-loss: -1.5% (P1-1: TP +3% 와 1:2 R:R)
- Take-profit: +3% (P1-2)
- Trailing stop: activates at +1.5%, trails -0.8%, floor = 진입가+왕복수수료 (P1-2)
- **틱 하한 (기본 ON, [ADR strategy/0011](../../../../../../../docs/adr/trading/strategy/0011-tick-aware-exits-and-time-exit-modes.md))** —
  `risk.min-stop-ticks`·`min-trailing-ticks`(5, 0 = 끔): 유효 손절 = min(손절, -5틱/진입가), 트레일링 스탑 = HWM - max(HWM × 0.8%, 5틱).
  ADA 290원(1틱 = 0.34%)이면 손절 -1.72%·트레일링 고점 - 5원. 호가단위 `BithumbTickSize`, 계산 `ExitThresholds`(리플레이 공용),
  스탑·손절가는 격자 내림, 손익분기는 격자 올림. 표시용 `stopLossPrice` 도 유효 손절.
- 손절 방식 `risk.stop-mode` **기본 PERCENT** / ATR(-`atr-multiplier` 2.0 × `atr-bar-minutes` 15분 집계봉 ATR%(`atr-period` 14),
  계산 불가면 PERCENT). 시간청산 `bot.time-exit-mode` **기본 BREAKEVEN_CLOSE** / TIGHTEN_TRAIL(청산 대신 트레일링 즉시 활성화) /
  SIGNAL_GATED(최신 신호 점수 ≤ 0 일 때만), 손실 시간청산 `bot.time-exit-loss-threshold` 기본 null. 값은 리플레이(작업 6-A)로 정한다.
- Fee rate: 0.25% (taker = maker; 0.04% 쿠폰 보유 시 `taker-fee-rate: 0.0004`)
- Min profit threshold: 0.1% (순수 net 마진 — 왕복 수수료/슬리피지는 PnL 계산에서 이미 차감, P1-8 이중계상 제거)

## Anti-Whipsaw (휩소 방지)

- Signal cooldown: 30 minutes between trades (P2-9: 10→30, 1분봉 과회전 억제)
- Min holding: 30 minutes before sell allowed (P2-9: 15→30)
- MA convergence suppression: |MA5-MA20|/MA20 < 0.2% → MA cross score = 0
- Min agreeing indicators: 3 (out of 8 score components)

## 일봉 레짐 · Rebalancing ([ADR risk/0007](../../../../../../../docs/adr/trading/risk/0007-daily-regime-filter-and-rebalance-guards.md))

- **일봉 레짐 `DailyRegimeService`** — 빗썸 `/v1/candles/days`(KST 자정 경계, 첫 원소 = 형성 중 당일봉 제외) 확정 종가 vs
  SMA(`trading.regime.ma-days` 20), MA±`hysteresis-pct`(2%) 밴드를 벗어나야 전환, 전환 후 `min-days`(3) 유지 → BULL/BEAR/UNKNOWN.
  판정은 도메인 순수 함수 `RegimeCalculator`(리플레이 공용). KST 00:05 `RegimeScheduler` + 조회 시 지연 갱신, 실패 시 직전 판정 유지·
  10분 뒤 재시도, 조회 실패면 보관 1분봉 일별 종가로 대체. 전환 시 `REGIME_CHANGED` 이벤트, 상태 API `regime`.
- **신호 매수 필터** `trading.regime.filter-mode` **기본 OFF** — BLOCK_BEAR(BEAR 면 `executeBuy` 차단) / SCALE_BEAR(비중 ×
  `bear-size-multiplier` 0.5). 필터가 켜져 있는데 UNKNOWN 이면 `unknown-policy`(기본 BLOCK). 진입에만 적용, 이벤트는 사유당 1시간 1회.
- **리밸런싱 엔진 기본 OFF** (`rebalancing.enabled: false`, 엔진 코드는 비교 대상으로 남김). 켜면:
  - 목표: BULL 70% / BEAR 30% (`regime-source: DAILY`; `MINUTE_MA60` = 레거시 현재가 vs 1분봉 MA60), 편차 10%, 쿨다운 8시간.
  - `entrySource=REBALANCE` 포지션은 장중 SL/TP/트레일링/시간청산 대신 비상 손절 `catastrophic-stop-pct`(-15%)만
    (`CATASTROPHIC_STOP`). 엔진이 꺼져 있으면 일반 출구.
  - 매도는 REBALANCE 포지션부터 FIFO, 다른 레짐에서 산 REBALANCE 포지션(레짐 전환 매도)은 `min-sell-pnl-pct` 가드 무시.
    같은 레짐 편차 매도·신호 포지션은 가드 유지.
  - 마지막 비상 손절 이후 일봉 레짐이 바뀌기 전까지 리밸런싱 매수 차단(DB + 레짐 이력으로 재시작 후 복원).
  - 같은 사유 `REBALANCE_SKIPPED` 는 60분 1회. ⚠️ 단일 알트에 자산 최대 70% 노출.
- **회계 정합 (P1-3):** 리밸런스 매수는 추적 `Position`(SL/TP 포함, `entrySource=REBALANCE`) 생성, 매도는 위 규칙으로
  FIFO 청산 → 추적 Position ↔ 실잔고 정합. [ADR risk/0002].
- Safety details: see `application/CLAUDE.md`

## ATR-based Dynamic Order Ratio

- High volatility (ATR >= 3%): 15% order
- Low volatility (ATR <= 1%): 35% order
- Mid: linear interpolation

## 운영 모드 & 안전장치 (P0)

> 근거: [`docs/adr/trading/modes/0001`](../../../../../../../docs/adr/trading/modes/0001-paper-mode-default-and-order-gate.md),
> [`docs/adr/trading/risk/0001`](../../../../../../../docs/adr/trading/risk/0001-circuit-breaker-daily-and-consecutive-loss.md).
> 전체 진단·로드맵: [`docs/audit/coin-trading-profit-audit-2026-05-30.md`](../../../../../../../docs/audit/coin-trading-profit-audit-2026-05-30.md).
> 수익성 비판 검사(2026-09-15, 리플레이 결과 = 리밸런싱 손절 루프가 손실 주범·신호 엔진 휴면·캔들 동결 확정):
> [`docs/audit/coin-trading-strategy-review-2026-09-15.md`](../../../../../../../docs/audit/coin-trading-strategy-review-2026-09-15.md).
> 운영 30일 실적 대조(2026-09-27, 청산 69건 중 66건 = 리밸런싱 기원·수수료 0 기록·리밸런싱은 꺼진 게 아니라 막힌 상태):
> [`docs/audit/coin-trading-live-record-review-2026-09-27.md`](../../../../../../../docs/audit/coin-trading-live-record-review-2026-09-27.md).

- **`Bot.Mode {LIVE, PAPER, BACKTEST}`** — **기본 PAPER**, 실주문은 서버 환경변수
  `TRADING_BOT_MODE=LIVE` 로만 opt-in ([ADR modes/0002](../../../../../../../docs/adr/trading/modes/0002-paper-default-mode.md)).
  LIVE 가 아니면 `BithumbApiClient` 의 시장가 주문이 실주문 대신 현재가 기반 인메모리
  체결(`simulateBuy`/`simulateSell`)을 반환. `TradingProperties` 의 Risk/Bot/Rebalancing
  Java 기본값은 yaml 운영값과 정합 (P1-9 — 키 누락 시 구식 고위험 파라미터 회귀 방지).
- **서킷브레이커 (`TradingCircuitBreaker`)** — 연속 손실 `maxConsecutiveLosses`(기본 3)
  또는 당일 실현손익 ≤ `maxDailyLossPct`(기본 -5%) 시 신규 BUY 차단(리스크 청산은 허용).
  `circuitBreakerEnabled` 로 on/off.
- **재시작 복구 (보호 전용 자동재개)** ([ADR modes/0003](../../../../../../../docs/adr/trading/modes/0003-protection-only-recovery-on-restart.md), stock/modes/0003 미러) —
  기동 시 오픈 포지션이 있으면 `recoveryMode` 로 자동 재개: 스윕·캔들 동기화·리스크 체크·
  신호 기록은 돌고 **신규 매매(강신호·리밸런싱·일반 신호)는 차단**. `manualBuy`/`manualSell`/
  `emergencyClose` 는 불변. 대시보드 **Start 1회**로 완전 재개(stop 불요 — `start()` 가 CAS 앞
  해제 분기를 가진다). `BotStatusDto.recoveryMode` → 대시보드 `PROTECTION-ONLY` 표시.
  기동 시 서킷브레이커 연속손실(인메모리)을 당일 청산 이력(현재 모드, 청산 순)으로 **복원**한다 — `RECOVERY_RESUMED`
  문구 "연속손실 N회 복원". 오픈 포지션이 없으면 `bot.auto-start`(기본 false, env `TRADING_BOT_AUTO_START`)일 때만
  완전 시작(`BOT_AUTO_STARTED`) ([ADR stock/modes/0005](../../../../../../../docs/adr/stock/modes/0005-auto-start-on-boot.md)).
  회귀 가드: `TradingBotRecoveryTest`(7), `TradingBotAutoStartTest`(5).
- **스케줄러 풀** — `spring.task.scheduling.pool.size=4` 로 트레이딩 루프와 캔들 동기화/
  요약 잡 병렬화(느린 루프가 다른 잡을 굶기지 않도록).
  ⚠️ `trading.bot.enabled=false` 는 `executeTradeLoop`·`syncCandles`·계좌 스냅샷·일일 요약만
  막는다. **`CandleScheduler.cleanupOldCandles()`(자정 캔들 정리)는 가드가 없어 항상 실행**된다.
- **트랜잭션 경계 (P0-3)** — `TradingBotService` 는 `@Transactional` 을 제거하고 주문
  HTTP/sleep 을 트랜잭션 밖에서 수행, `Trade`+`Position` 영속화만 `TransactionTemplate`
  로 원자적 저장. P0-3b 로 `RiskManagementService`/`RebalanceService` 청산·매수 경로에도
  동일 패턴 적용 → **모든 주문 경로에서 HTTP-in-tx 제거** [ADR infrastructure/0001].
- **주문 선영속화 + 틱 스윕 (§8-B)** — cid 부착 구성(`supportsClientOrderId()` = v2 또는
  v1+`clientOrderIdEnabled`)이면 `executeBuy`/`executeSell`(신호 경로)이 주문 전송 **전에**
  `Trade(SUBMITTED, client_order_id)` 선영속화(매도는 positionId 연결). 응답 null/`UNKNOWN`/
  예외 시 SUBMITTED 유지 → 스윕(`reconcileSubmittedOrders`, 루프 시작부 + `start()` 기동
  직후 1회 §8-G)이 grace(10초) 경과분을 cid 재조회로 정합화: 매수 체결 → DONE +
  **Position(SL/TP) 생성**, 매도 체결 → DONE + **연결 포지션 청산**(이미 닫혔으면 Trade 만),
  취소 → CANCEL, 만료(2분) 미발견 → FAILED. 미해결 SUBMITTED 존재 시 신규 매수 차단,
  같은 포지션 미해결 매도 존재 시 재매도 차단. 기본 구성(V1+OFF)은 선영속화 꺼짐 — 운영
  동작 불변 [ADR infrastructure/0002].
- **Bithumb v2 주문 API (Phase 1)** — `trading.bithumb.order-api-version` enum(`V1`|`V2`,
  기본 V1, fail-fast). v2 는 생성 `POST /v2/orders`·취소 `DELETE /v2/order` 만이고 조회는
  영구 v1 — `BithumbV2OrderApi` 가 `GET /v1/order` 재조회(최대 3회 선형 백오프, 기본
  300ms)로 v1 형태(`BithumbOrderResponse`, trades 포함)로 정규화해 application 계층은
  버전 무관. 생성 에러/응답유실은 재전송 금지, cid 재조회로 복구(중복 cid 에러 포함 §8-E).
  취소 422(처리 중)는 1회 재시도. 재조회 전부 실패 시 `state=UNKNOWN` 부분 응답 →
  §8-B 스윕이 수습. cid 는 `t1-`/`t2-` 버전 프리픽스로 추적. 지정가는 미사용 경로라 v1
  유지 + cid 부착만 [ADR infrastructure/0003].
  **V1 시장가도 같은 형태로 정규화** — `POST /v1/orders` 응답은 접수 시점이라 trades 없음·`paid_fee` 0
  이므로 `BithumbApiClient.withFills` 가 `GET /v1/order` 를 최대 3회(300ms 선형 백오프) 재조회해 trades 가
  채워진 상세를 반환(못 찾으면 원 응답). 조회만 반복, 주문 재전송 없음. 이전에는 모든 경로의 수수료가 0 으로,
  리밸런싱 진입가가 호가 mid 로 기록됐다 (2026-09-27 실적 대조 L2·L3).
- **포지션 리스크 가드 (P2)** — (리밸런싱 엔진이 켜져 있을 때의 REBALANCE 포지션 제외, 위 일봉 레짐 절)
  `maxHoldMinutes`(360) 정체 포지션 손익분기 이상이면
  `TIME_EXIT` 청산(`time-exit-mode` 기본 BREAKEVEN_CLOSE, ADR strategy/0011) / `blockAveragingDown`(true) 손실 포지션 보유 중 추가 매수 차단 /
  `maxCoinExposurePct`(0.8) 코인 비중 상한 초과 시 신규 매수 스킵 [ADR risk/0003].
  현재가 조회 실패 시 가드 평가 불가 → 신규 매수(자동·수동 공통) 차단 — fail-open 아님
  ([ADR risk/0005](../../../../../../../docs/adr/trading/risk/0005-fail-safe-entry-guard-on-price-unavailable.md)).
- **수동매매 정합 + 엔진 핑퐁 방지** ([ADR risk/0004](../../../../../../../docs/adr/trading/risk/0004-manual-trade-position-consistency-and-engine-coordination.md)) —
  `manualBuy` 는 `Trade` 만 저장하고 Position 을 만들지 않아 그 코인이 SL/TP 무보호 +
  리스크 루프에 비가시였고, `manualSell` 은 OPEN Position 을 닫지 않아 추적 Position ↔
  실잔고가 드리프트(이미 판 코인을 유령 포지션으로 재매도 시도)했다 → 양쪽 모두 정합 처리.
  신호 매매가 `lastRebalanceTime` 을 갱신하지 않아 직후 틱에 리밸런스가 발화하던
  **엔진 핑퐁**(레그마다 taker 수수료)도 함께 차단. 위 P2-9 쿨다운 상향도 같은 ADR.
- **지표 계산 세부** — `excludeFormingCandle`(**기본 OFF**, `TradingProperties:142`)은 형성 중
  (index 0) 봉을 모든 지표·다이버전스 입력에서 제외할지 결정 → 켜면 룩어헤드/리페인트가
  사라지지만 신호 타이밍이 한 봉 늦는다 ([ADR strategy/0009](../../../../../../../docs/adr/trading/strategy/0009-exclude-forming-candle.md)).
  그 외 지표 정련: Wilder RSI ([0006](../../../../../../../docs/adr/trading/strategy/0006-wilder-rsi.md)),
  다이버전스 피벗 강화 ([0007](../../../../../../../docs/adr/trading/strategy/0007-divergence-pivot-strengthening.md)),
  Slow Stoch·RSI 추세 잡음 감소 ([0008](../../../../../../../docs/adr/trading/strategy/0008-indicator-noise-reduction.md)).

## 데이터 기록 & 분석 (ADR observability/0001·0002·0003, infrastructure/0005)

- **캔들 보관 `trading.bot.candle-retention-days`(기본 90일)** — `CandleService.cleanupOldCandles()`
  가 읽는다. 이 값이 곧 지표 재계산·파라미터 리플레이 지평이며, 삭제 구간은 복구 불가
  ([ADR infrastructure/0005](../../../../../../../docs/adr/trading/infrastructure/0005-candle-retention-for-analysis.md)).
  ⚠️ `CandleScheduler.cleanupOldCandles()` 는 여전히 `bot.enabled` 가드가 없다.
- **`trading_trades.signal_id`** — 신호 기반 매수·매도에서만 채워진다. 리스크 청산·리밸런싱·
  수동 매매·`test-order` 는 **의도적으로 null** 이며, null 자체가 "신호로 난 체결이 아니다" 라는
  정보다. 청산 틱의 동시각 신호를 여기에 붙이지 않는다 — 인과가 거짓이 된다.
  `trading_trades.order_ratio` 는 그 매수에 실제 적용된 ATR 기반 비중(매수에만, 4자리 반올림).
- **`trading_signals` 의 `atr`·`atr_percent`·`volume_ma`·`current_volume`** — 결정 시점 입력.
  ATR 은 `IndicatorService.calculate()` 가 이미 로드한 80봉으로 계산한다(캔들 재조회 없음).
  주문 사이징이 쓰는 `calculateATRPercent(market)` 는 **변경하지 않았다** — 자체 재조회 +
  `excludeFormingCandle` 미적용이라 값이 갈릴 수 있어, 재유도 대신 적용 비중을 기록한다.
- **청산 틱 신호 기록** — `executeTradeLoop` 은 리스크 체크를 **먼저** 하고, 청산이 일어나도
  신호를 기록한 뒤 return 한다(단계 4~6 억제는 그대로). 신호 생성은 try/catch 로 감싸 없던
  `LOOP_ERROR` 경보를 만들지 않는다. **순서 역전 금지** — 가드는
  `TradingBotServiceLoopSignalRecordingTest.riskCheckRunsBeforeSignalGeneration` (`InOrder`).
- **캔들 실패 틱** — 1단계 `fetchAndSaveCandles()` 도 try/catch 다. 실패하면 `candlesFresh=false`
  로 내리고 **리스크 체크(2)·신호 기록(3)은 그대로 실행**한 뒤 4~6 을 억제한다 —
  리스크 판정은 캔들이 아니라 실시간 현재가를 쓰므로 안전하고, stale 캔들로 신규 진입을
  태우는 것은 막아야 한다 (ADR `trading/risk/0006`). 경보는 `lastError` + `CANDLE_SYNC_FAILED`
  이벤트(`LOOP_ERROR` 아님 — 루프는 계속 돌았다). 가드는 `TradingBotServiceCandleFailureGuardTest`.
- **인덱스** (`ddl-auto: update` 가 생성): `trading_signals(market, signal_time)`,
  `trading_positions(market, status, closed_at)`·`(market, opened_at)`,
  `trading_trades(position_id)`·`(market, created_at)`. `trading_signals` 는 매 분 insert 가
  들어오므로 인덱스 1개만큼 쓰기 비용이 늘지만, 무인덱스 범위 스캔이 더 나쁘다.
- **`TradingAnalyticsService`** — 신호 품질 분석. 상세는 `application/CLAUDE.md`.
- **오프라인 리플레이** ([ADR observability/0005](../../../../../../../docs/adr/trading/observability/0005-offline-replay-harness.md)) —
  `src/test/.../trading/replay`, `./gradlew replay -Dreplay.db=<DB 사본>`(기본 test 제외). A 출구(보정 게이트 통과 모델만 144 그리드)·
  B 레짐 필터·C 리밸런싱 일봉. 판정 부품은 운영과 공용(`ExitThresholds`·`BithumbTickSize`·`RegimeCalculator`·
  `Position.calculateUnrealizedPnlPctWithFee`) — **출구 판정을 바꾸면 `ExitReplayParityTest` 가 깨진다, 엔진도 같이 고친다.**
- **운영 모드·진입 출처·MFE/MAE** ([ADR observability/0004](../../../../../../../docs/adr/trading/observability/0004-mode-entry-source-excursion.md)) —
  `trading_trades.mode`·`trading_positions.mode` 는 **처음 저장할 때 어댑터가 현재 `trading.bot.mode` 를 찍는다**(이미 있으면
  유지). 손익 요약·오늘 요약·일별 요약 생성·신호 품질 분석은 **LIVE 만** 집계(NULL = 백필 전 레거시 → LIVE 취급,
  `/api/trading/profit/summary`·`/today` 는 `?mode=` 로 변경). `trading_positions.entry_source` 는 생성 지점에서 설정 —
  `executeBuy`=SIGNAL, 리밸런싱=REBALANCE, 수동·test-order=MANUAL, §8-B 스윕 생성=RECOVERY, 과거분 null(추정 백필 금지).
  `low_water_mark` 는 리스크 루프가 **손절 판정 전에** 갱신, `/api/trading/positions` 에 `mfePct`·`maePct`.
  백필 SQL 은 ADR 에(코인 거래의 주문 식별자 컬럼은 `uuid`).

## Presentation (`/api/trading/**` · `/trading*`)

전부 `ROLE_ADMIN` (ADR common/security/0003) 이지만 표면이 넓다 — 봇을 정지시켜도 막히지
않는 주문 경로가 있으므로 주의.

| 컨트롤러 | 경로 | 비고 |
|---|---|---|
| `BotControlApiController` | `/api/trading/bot` — status·start·stop·pause·resume·**manual/buy**·**manual/sell**·emergency-close | 수동매매는 ADR risk/0004 정합 경로 |
| `TradingVerificationApiController` | `/api/trading/verify` — config·price·balance·**`POST /test-order`**·trades/recent·positions/recent·full | ⚠️ 아래 경고 |
| `ChartApiController` | `/api/trading` — candles·ticker·chart/trades | |
| `TradeApiController` | `/api/trading` — trades·profit/summary·today·profit/daily·positions | |
| `RebalanceApiController` | `/api/trading/rebalance` — status·execute | |
| `TradingEventApiController` | `/api/trading/events` | |
| `TradingDashboardController` | `/trading`, `/trades`, `/settings`, `/portfolio`, `/verify`, **`/analytics`** (Thymeleaf) | `/analytics?days=` 는 온디맨드 계산 (스케줄러·JSON 엔드포인트 없음) |

⚠️ **`POST /api/trading/verify/test-order`** — API 검증용으로 시장가 매수를 1회 전송한다
(기본 5,500원, 최소 5,000원, `immediatelySell=true` 면 즉시 반대매매로 원상복구).
주문 자체는 `placeMarketBuyOrder` 를 타므로 **모드 가드는 적용**되지만(PAPER 면 가상체결),
**`bot.enabled` 와 서킷브레이커는 우회**한다 — 즉 봇을 정지·비활성화한 상태에서도 LIVE
모드면 실주문이 나간다. 차단 조건은 API 키 설정 여부와 잔고뿐
(`TradingVerificationApiController:197-266`).

- **추세 판단 카드·알림** ([ADR stock/observability/0006](../../../../../../../docs/adr/stock/observability/0006-trading-screens-decision-cards.md)) — 읽기 전용 `TrendDashboardService`(`/api/trading/trend/*`): 다섯 몫 판정표, 봇 자본(PAPER=KRW)과 장기 보유 BTC 분리, 8주 검증(`trading.trend.paper-start-date`·`paper-weeks`). `TradingEventService` 기록 후 `TradingAlertSignal` → `TradingAlertMailer` 가 정지·재시작(보호 모드)·CRITICAL 을 메일로(30분 1회). 화면 시각은 `ServerTime` 으로 한국 시각.
