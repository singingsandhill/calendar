# 트레이딩 봇 (코인 + 주식) — 통합 진입점

이 문서는 두 봇(코인/주식) 의 *현재 코드 사실* 만 짧게 요약한다. 알고리즘 설명이나
결정 근거는 다른 문서에 있다.

| 알고 싶은 것 | 가야 할 곳 |
|---|---|
| 코인 봇 8지표 컨센서스 / 리스크 / 리밸런싱 상세 | [`docs/trading/bot.md`](docs/trading/bot.md), [`src/main/java/me/singingsandhill/calendar/trading/CLAUDE.md`](src/main/java/me/singingsandhill/calendar/trading/CLAUDE.md) |
| 주식 봇 갭&풀백 / TP 비순차화 / 시간 감소 임계 | [`docs/stock/bot.md`](docs/stock/bot.md), [`src/main/java/me/singingsandhill/calendar/stock/CLAUDE.md`](src/main/java/me/singingsandhill/calendar/stock/CLAUDE.md) |
| 결정 _왜_ (MA 수렴 억제, 적자 매매 가드, UniverseBuilder, KIS Semaphore 등) | [`docs/adr/trading/`](docs/adr/trading/), [`docs/adr/stock/`](docs/adr/stock/) |
| 빌드·실행 / 환경변수 / 포트 | [`CLAUDE.md`](CLAUDE.md) |

---

## 코인 봇 (Bithumb)

> **2026-12-25 부터 기본 전략은 BTC 일봉 추세(`trading.bot.strategy=DAILY_TREND`)다** — [ADR strategy/0012](docs/adr/trading/strategy/0012-btc-daily-trend.md).
> 전날 종가가 20·30·40·50·60일 이동평균 +1% 위면 해당 몫(총자본 × 0.8 ÷ 5)을 사고, -1% 아래면 판다. 장중 손절·익절은 없다.
> 아래의 8지표 신호·출구 규칙은 `strategy=MINUTE_SIGNAL` 일 때만 적용된다.

### 점수 시스템 (`SignalService`)

총 점수 범위 **±128** = 다음 8개 구성요소 합산 (모멘텀 가중 하향 — [ADR strategy/0010](docs/adr/trading/strategy/0010-momentum-weight-reduction.md)):

| 구성요소 | 매수 점수 | 매도 점수 |
|---|---|---|
| MA Cross 이벤트 또는 State (둘 중 하나만) | +25 (cross) / +5 (state) | -25 / -5 |
| MA Trend (가격 vs MA60) | +8 | -8 |
| RSI Divergence | +20 | -20 |
| RSI Level (<35 / >65) | +15 | -15 |
| Stoch Divergence | +15 | -15 |
| Stoch Level (<25 / >75) | +15 | -15 |
| Volume Divergence | +20 | -20 |
| RSI Trend | +10 | -10 |

매수 임계: score ≥ +40 AND RSI < 70 AND StochK < 85 AND 동의 지표 ≥ 3.
매도 임계: score ≤ -40 AND RSI > 30 AND StochK > 15 AND 동의 지표 ≥ 3.

MA 수렴 시 (|MA5−MA20|/MA20 < 0.2%) MA 크로스 점수는 0 으로 억제 ([ADR](docs/adr/trading/strategy/0002-ma-convergence-suppression.md)).

### 리스크 (`application.yaml` 운영값)

| 항목 | 값 | 비고 |
|---|---|---|
| stop-loss | -1.5% (수수료차감 손익률) | yaml `trading.risk.stop-loss: -0.015` |
| take-profit | +3% | yaml `trading.risk.take-profit: 0.03` |
| trailing-activation | +1.5% 도달 시 활성화 | yaml `trailing-activation: 0.015` |
| trailing-stop | High Water Mark 대비 0.8% (손익분기 floor) | yaml `trailing-stop: 0.008` |
| 틱 하한 (기본 ON) | 손절 ≥ 5틱/진입가, 트레일링 폭 ≥ 5틱 — ADA 290원이면 손절 -1.72%·트레일링 고점 - 5원 | `min-stop-ticks`·`min-trailing-ticks: 5` ([ADR strategy/0011](docs/adr/trading/strategy/0011-tick-aware-exits-and-time-exit-modes.md)) |
| 시간청산 | 보유 360분 + 손익 ≥ 0 이면 청산 | `bot.max-hold-minutes: 360`, `time-exit-mode: BREAKEVEN_CLOSE` |
| taker fee | 0.25% (판정용 추정) | `taker-fee-rate: 0.0025` |
| min profit threshold | 0.1% (순수 net 마진 — 수수료는 손익률에서 이미 차감) | `min-profit-threshold: 0.001` |
| 적자 매매 가드 | 평가손익 ≥ -2% 일 때만 강신호 매도, 리밸런싱 매도는 P/L ≥ 0%(같은 레짐), 트레일링 ≥ 손익분기점 | [ADR](docs/adr/trading/strategy/0003-loss-prevention-guards.md) |
| 서킷브레이커 | 연속손실 3회 또는 당일 -5% 면 신규 매수 차단 (재시작 시 당일 이력으로 연속손실 복원) | [ADR risk/0001](docs/adr/trading/risk/0001-circuit-breaker-daily-and-consecutive-loss.md) |

### 일봉 레짐 · 리밸런싱 ([ADR risk/0007](docs/adr/trading/risk/0007-daily-regime-filter-and-rebalance-guards.md))

- 레짐 = 일봉 종가 vs SMA20 ± 2% 밴드, 전환 후 3일 유지 (`trading.regime.*`). `GET /api/trading/bot/status` 의 `regime`.
- 신호 매수 필터 `trading.regime.filter-mode` **기본 OFF** (BLOCK_BEAR / SCALE_BEAR).
- 리밸런싱 엔진 **기본 OFF** (`rebalancing.enabled: false`). 켜면 BULL 70% / BEAR 30%, 편차 10%, 쿨다운 8시간,
  REBALANCE 포지션은 비상 손절 -15% 만.
- 값 결정 수단: 오프라인 리플레이 `./gradlew replay -Dreplay.db=<DB 사본>` ([ADR observability/0005](docs/adr/trading/observability/0005-offline-replay-harness.md)).

### REST API

| Endpoint | 동작 |
|---|---|
| `GET /api/trading/bot/status` | 상태 조회 |
| `POST /api/trading/bot/{start,stop,pause,resume}` | 제어 |
| `POST /api/trading/bot/manual/{buy,sell}` | 수동 주문 |
| `POST /api/trading/bot/emergency-close` | 긴급 청산 |
| `GET /api/trading/{candles,ticker,trades,positions}` | 데이터 조회 |
| `GET /api/trading/profit/{summary,daily}`, `GET /api/trading/today` | 손익 (summary·today 는 `?mode=`, 기본 LIVE) |

대시보드: <http://localhost:8081/trading>.
신호 품질 분석: <http://localhost:8081/trading/analytics> (`?days=7|14|30|60|90`, 온디맨드 계산 —
스케줄러·JSON 엔드포인트 없음. [ADR observability/0001](docs/adr/trading/observability/0001-signal-quality-analytics-page.md)).

### 환경변수

```
BITHUMB_ACCESS_KEY=...
BITHUMB_SECRET_KEY=...
TRADING_BOT_ENABLED=false            # true 여야 스케줄러가 돈다 (시작은 대시보드 Start)
TRADING_BOT_MODE=PAPER               # LIVE 는 명시적 opt-in
# TRADING_REGIME_FILTER_MODE=OFF     # (선택) OFF / BLOCK_BEAR / SCALE_BEAR
# TRADING_BOT_STRATEGY=DAILY_TREND   # (선택) DAILY_TREND / MINUTE_SIGNAL
# TRADING_TREND_LIVE_APPROVED=false  # (선택) LIVE 에서 추세 매수를 허용하려면 true
# TRADING_BOT_AUTO_START=false       # (선택) 오픈 포지션이 없으면 재시작 후 자동 시작
```

---

## 주식 봇 (한국투자증권 KIS)

### 전략: Gap & Pullback

평일 09:20 갭 스크리닝 → 9:20~11:20 사이 갭 종목의 *눌림목 후 반등* 진입 → TP1/TP2/TP3
독립 트리거로 부분 익절.

### 스케줄 (KST, 평일만)

| 시각 | 잡 |
|---|---|
| 08:30 | 프리마켓 — `UniverseBuilder.refreshStaticOnly()` (pinned ∪ fallback-codes, 거래량순위 미호출 — [ADR algorithm/0010](docs/adr/stock/algorithm/0010-universe-degradation-threshold.md)) |
| 09:20 | 스크리닝 — 거래량순위 top-30 이 미달인 스냅샷이면 재시도(`refreshIfDegraded`, 미달분은 fallback 합집합) → floor filter + 5요인 score + 신호 게이트 → 메일 |
| 09:20~11:20 | 5초 polling 트레이딩 루프 (시작부에 미확인 주문 스윕) |
| 11:20 | 모든 포지션 강제 청산 (종목당 3회 재시도, 실패 시 메일) |
| 11:40 | 일일 실적 요약 리포트 ([ADR](docs/adr/stock/observability/0002-daily-performance-report.md)) |

휴일: `stock.trading.holidays` (yyyy-MM-dd 리스트).

### 청산 규칙 (yaml 운영값 — [ADR-0007](docs/adr/stock/algorithm/0007-exit-structure-recalibration.md))

| Type | Condition | Action |
|---|---|---|
| Stop Loss | `max(PullbackLow × (1 - 1.0%), Entry × (1 - 2.0%))` — 통상 진입가 대비 약 -1.2% | Sell 100% |
| TP1 | Entry +5% (`entry.tp1-percent: 5.0`) | Sell 진입수량 50% (잔여 캡) |
| TP2 | DayHigh 도달 | Sell 60% remaining |
| TP3 | **Entry** +10% (`entry.tp3-percent: 10.0`) | Sell remaining |
| Trailing | TrailingHigh 대비 -2.0% (`risk.trailing-stop-percent: 2.0`), 손익분기 하한 ([ADR algorithm/0009](docs/adr/stock/algorithm/0009-entry-floor-and-trailing-cost-alignment.md)) | Sell remaining |
| Time Exit | 11:20 KST | Sell 100% |

TP1·TP2·TP3 는 *독립 트리거* — 선행 의존 제거 ([ADR](docs/adr/stock/algorithm/0004-tp-independent-triggers.md)).
앵커는 모두 고정값(손절=풀백저가, TP1·TP3=진입가, TP2=당일고가) — 갱신되는 당일고가를 TP3 앵커로
쓰면 도달 불가였다. 트레일링은 부분익절(TP1·TP2·TP3 중 하나) 발생 시 활성화 + 즉시 스탑가 설정.
익절 게이트는 수수료·세금(매도 0.20%, 2026 시행) **+ 슬리피지 0.2%** 를 차감한 순익 기준.
시간 감소 임계: 09:20(`trading-loop-start`) 의 0.5% → 11:20(`final-exit-time`) 직전 0.1% 로 선형 감소, 11:20 부터 0.

### 운영 모드 / 동시성

- `Bot.Mode {LIVE, PAPER, BACKTEST}` — **기본 PAPER**, LIVE 는 `STOCK_BOT_MODE=LIVE` 로만 opt-in
  ([ADR modes/0001](docs/adr/stock/modes/0001-paper-backtest-mode-and-clock-bean.md),
  [modes/0002](docs/adr/stock/modes/0002-paper-default-mode.md)).
  모드 분기는 주문 4개 메서드뿐 — **시세·호가·잔고 조회는 모드 무관 실 API** 라 PAPER 에서도
  스크리닝·상태머신·리스크 루프·손익 기록이 전부 동작한다(주문만 가상).
  `BACKTEST` 는 현재 PAPER 와 동일(히스토리 fixture 미구현).
  PAPER 사이징은 실계좌가 아니라 가상 예수금 `PaperCashLedger`(거래일마다 1,000만원, 당일 SIM- 체결로 재계산), 체결가는
  슬리피지 0.2% 를 종목 상품 유형(STOCK/ETF/ETN)의 KRX 호가단위로 반올림
  ([ADR modes/0004](docs/adr/stock/modes/0004-paper-cash-ledger.md), [algorithm/0011](docs/adr/stock/algorithm/0011-product-type-and-deferred-etf-etn-exclusion.md)).
- `KisRestClient` `Semaphore(8, fair)` + `StockCodeLocks` (per-symbol) +
  `ThreadPoolTaskScheduler(pool=4)` 동시성 3-레이어 ([ADR-0001](docs/adr/stock/infrastructure/0001-kis-rate-limit-semaphore.md), [-0002](docs/adr/stock/infrastructure/0002-per-symbol-reentrant-lock.md), [-0003](docs/adr/stock/infrastructure/0003-thread-pool-task-scheduler.md))

### REST API

| Endpoint | 동작 |
|---|---|
| `GET /api/stock/bot/status` | 상태 (`mode`, `paperAvailableCash`, `lastTradingTickAt`, `lastScreeningResult`, `apiCallsLast5min` 포함) |
| `GET /api/stock/entry-attempts?date=` | 진입 검증 시도 + 주문 단계 실패(사유·횟수·시각) |
| `POST /api/stock/bot/{start,stop,pause,resume,emergency-close}` | 제어 |

대시보드: <http://localhost:8081/stock>.

### 환경변수

```
KIS_APP_KEY=...
KIS_APP_SECRET=...
KIS_ACCOUNT_NUMBER=...
STOCK_BOT_ENABLED=false
STOCK_BOT_MODE=PAPER                 # LIVE 는 명시적 opt-in
# STOCK_BOT_PAPER_CASH=10000000      # (선택) PAPER 가상 예수금
# STOCK_BOT_AUTO_START=false         # (선택) 오픈 포지션이 없으면 재시작 후 자동 시작
```
