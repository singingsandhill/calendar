# 트레이딩 봇 수정 — P0 가상 예수금 + P1 일괄 (2026-10-20 운영 데이터 진단 기반)

> 이 문서는 코딩 에이전트에게 그대로 주는 실행 프롬프트다. 아래 "데이터 근거"의 수치는 2026-10-20 운영 서버
> (SSH 터널 `localhost:8081`) REST API 조회 결과이며, 각 작업의 방향은 이 수치로 한 번 더 재검토한 것이다.
> 진단 원문: claude.ai 문서 "트레이딩 봇 데이터 진단 및 개선 방안 (2026-10-20)".

## 0. 작업 원칙 (먼저 읽을 것)

1. `CLAUDE.md`, `AGENTS.md`, `TRADING.md`, `src/main/java/.../trading/CLAUDE.md`, `src/main/java/.../stock/CLAUDE.md`,
   그리고 아래 각 작업에 적힌 ADR 을 먼저 읽고 기존 규약(헥사고날 구조, ADR 형식 `docs/adr/_template.md`, 테스트 스타일)을 따른다.
2. **기본값 원칙:** 데이터가 결론을 낸 변경만 기본 동작을 바꾼다. 결론이 안 난 전략 파라미터는 **설정 키로만 추가하고 기본값 = 현재
   동작**으로 둔다. 그 값은 작업 6의 리플레이로 정한다.
3. LIVE 주문 경로(비멱등 주문, ADR stock/infrastructure/0005·trading/infrastructure/0001~0002)는 바꾸지 않는다. 이번 변경은
   사이징·청산 판정·관측성·설정에 한정한다.
4. 스키마는 `ddl-auto: update` 다. **nullable 컬럼 추가만** 허용(삭제·rename 금지). 백필이 필요하면 멱등 SQL 을 ADR 에 적는다.
5. 작업마다 ADR 1건(해당 디렉터리의 다음 번호), 단위 테스트, `./gradlew test` 그린, 작업 단위 커밋. 마지막에 `TRADING.md` 와 두
   도메인 `CLAUDE.md` 의 수치 드리프트를 yaml 과 일치시킨다(코인 SL -1.5%/TP +3%/트레일링 0.8%, 주식 트레일링 2.0% 등 — yaml 이 진실).
6. 운영 DB 에 직접 접속하지 않는다. 데이터가 필요하면 작업 6의 리플레이처럼 **DB 파일 사본 경로**를 인자로 받는다.

## 데이터 근거 요약

| 항목 | 값 |
|---|---|
| 코인(KRW-ADA, LIVE) 누적 | 청산 540건, 실현 -71,303원, 손절 218건 -133,333원 / 그 외 출구 합계 +62,032원 |
| 코인 7월 이후(현 리스크 설정) | 245건, -8,892원, 승률 45.7%, 평균 이익 +1.40% / 평균 손실 -1.66% (비율 0.84, 손익분기 승률 54%) |
| 7월 이후 청산 사유 | 손절 124건(평균 -1.77%, 보유 4.1h) · 시간청산 74건(+0.60%, 7.1h) · 트레일링 24건(+0.97%) · TP 14건(+3.19%) · 신호매도 8건(+5.37%) |
| 리밸런싱 | 수익 원천은 신호 매수→신호 매도뿐(SIGNAL 출구 209건 +49,539원). 레짐 = 현재가 vs **1분봉 MA60(=60분 평균)**. 10/11~10/20 목표가 70%↔30% 로 매번 뒤집힘, 리밸런싱 매수 17회·신호 매수 1회, 그중 손절 10회. 매수 크기 = 총자산 30~70% |
| 호가 단위 | ADA ≈ 290원, 틱 1원 = 0.34% → 트레일링 0.8% = 2.4틱, 손절 1.5% = 4.4틱(실체결 평균 -1.77%) |
| PAPER/LIVE 혼재 | 코인 체결 1,512건 중 `PAPER-` 44건(마지막 8/2) 이 같은 테이블에 섞임 |
| 주식(KIS, Gap&Pullback) | 8/3~10/20 51거래일, 감시 306건, `ENTRY_READY` 139건, **거래·포지션 0건** |
| 주식 ENTRY_READY 분포 | 42일 발생, 하루 최대 8건, 6건 이상인 날 6일(> maxPositions 5). 진입가대 68원~282,250원(중앙 6,730원) |
| 주식 사후 추정(11:20 보유, SL/TP 미적용) | 평균 -0.48%, 중앙 -0.65%. ETF·ETN n=16 +0.75% vs 개별주 n=123 -0.64%, 인버스 n=5 +2.05%, 1,000원 미만 n=12 +1.01% |
| 재시작 영향 | 10/20 23시경 재시작 후 주식 봇 `running:false/STOPPED`. 오픈 포지션이 없으면 두 봇 모두 자동 시작하지 않음 |

---

## 작업 1 [P0] 주식 PAPER 가상 예수금 원장

**문제:** `StockPositionService.calculatePositionSize()` 가 모드와 무관하게 실계좌 `getAvailableCash()`·`getBuyableQuantity()` 를
쓴다. 0 이면 수량 0 → `openPosition()` 이 기록 없이 `null` → 51거래일 0체결.

**구현:**
- 설정: `stock.bot.paper-cash` (기본 `10000000`, env `STOCK_BOT_PAPER_CASH`). 근거: 10% 비율이면 포지션당 100만원 — 최고가
  282,250원 종목도 3주 이상 매수 가능하고 `max-position-size` 500만원 캡에 걸리지 않는다.
- `PaperCashLedger`(application 계층): **거래일 단위**로 `paper-cash` 에서 시작, 당일 PAPER 포지션의 (진입금액+매수수수료) 를 빼고
  청산분 (청산금액-매도수수료-세금) 을 더한다. **DB(당일 StockPosition/StockTrade)에서 매번 계산**해 재시작에도 정합. 장중 전략이고
  11:20 전량 청산이라 일 단위 리셋이 단순하고 안전하다.
- `calculatePositionSize()`: `mode != LIVE` 이면 원장 가용액을 쓰고 `getBuyableQuantity()` 호출을 건너뛴다. LIVE 는 현행 그대로.
- PAPER 체결 현실화: `resolveBuyFill`/매도 체결이 요청가 그대로 기록되는 것을 바꿔 `stock.paper.slippage-percent`(기본 `0.2`,
  ADR stock/algorithm/0008 비용모델과 동일)만큼 불리하게 체결하고 KRX 호가단위로 반올림한다(매수 올림, 매도 내림).
  호가단위 유틸이 코드에 없으니 신설: 2,000원 미만 1원 · 5,000 미만 5원 · 20,000 미만 10원 · 50,000 미만 50원 · 200,000 미만 100원
  · 500,000 미만 500원 · 이상 1,000원(2023 KRX 단일화 기준 — 구현 전 공식 자료로 재확인하고 ETF/ETN 예외가 있으면 반영).
- 기동 로그와 `GET /api/stock/bot/status` 에 `mode`, `paperAvailableCash` 노출(LIVE 면 null).

**테스트:** 원장 계산(진입·부분청산·전량청산·재시작 재계산), PAPER 사이징이 실계좌 메서드를 호출하지 않음(mock verify), 슬리피지·틱 반올림.
**ADR:** `docs/adr/stock/modes/0004-paper-cash-ledger.md`
**검증(운영):** 다음 거래일 `/api/stock/trades` 에 `SIM-` 주문 1건 이상, 11:40 일일 리포트에 체결 집계.

## 작업 2 [P1] 주식 진입 실패 상태와 사유 영속화

**문제:** 실패 종목이 `ENTRY_READY` 에 남아 11:20까지 5초마다 시세·잔고·매수가능 API 3회를 반복(종목당 최대 ~1,200틱). 실패 사유는
`POSITION_OPEN_FAILED` 로그 이벤트뿐이라 DB 로 원인 확인 불가.

**구현:**
- `openPosition()` 결과를 사유 포함 결과 타입으로: `OPENED / QUOTE_UNAVAILABLE / NOT_TRADABLE / SIZE_ZERO / ORDER_UNCONFIRMED / ERROR`.
- `Stock` 에 `entryFailCount`, `lastEntryFailReason`, `lastEntryFailAt`(nullable) 추가. 실패마다 기록하고 재시도 간격
  `stock.entry.open-retry-interval-seconds`(기본 30), 최대 `stock.entry.max-open-attempts`(기본 3) 초과 시 새 상태 `ENTRY_FAILED`
  (활성 아님 — `StockState.isActive()`·`StockJpaRepository` 활성 쿼리에 반영)로 전이.
- `ORDER_UNCONFIRMED` 는 스윕(`reconcileUnconfirmedOrders`)이 판정하므로 재시도 카운트에서 제외하고 상태를 건드리지 않는다.
- `GET /api/stock/entry-attempts?date=` : `EntryAttempt`(검증 단계) + 주문 단계 실패를 한 응답으로. 일일 리포트에 사유별 건수 추가.

**ADR:** `docs/adr/stock/infrastructure/0009-entry-failure-state-and-reason.md`

## 작업 3 [P1] 관측성 — 시각·수치 복원, 모드·진입출처·MFE/MAE 컬럼

**문제(실측):** `/api/stock/signals`·`/events` 가 요청 시각과 null 을 반환한다(`StockSignalRepositoryAdapter.toDomain()` 이
생성자만 호출). 감시 종목 `createdAt` 도 조회 시각이다. 코인 포지션에 진입 출처가 없어 리밸런싱 진입을 이벤트 시각 매칭으로 추정해야 했고,
보유 중 최대 유리/불리 폭이 없어 출구 대안을 포지션 데이터만으로 평가할 수 없었다.

**구현:**
- `StockSignal.restore(...)` 추가, adapter 가 `signalTime`·모든 수치·`executed`·`createdAt` 복원. `Stock` 도 `createdAt/updatedAt`
  복원. 같은 패턴(toDomain 에서 생성자 호출로 시각을 잃는 곳)을 stock·trading 전체 adapter 에서 grep 해 함께 수정.
- 모드 컬럼 `mode`(PAPER/LIVE): 코인 `Trade`·`Position`, 주식 `StockTrade`·`StockPosition`. 백필 SQL: 코인 `order_id LIKE 'PAPER-%'`
  → PAPER, 나머지 LIVE / 주식 `SIM-%` → PAPER. 손익 요약·일별·승률·analytics 집계에 `mode` 필터(코인 기본 LIVE, 주식 기본 현재 봇 모드).
- 코인 `Position.entrySource`(SIGNAL / REBALANCE / MANUAL / RECOVERY). 생성 지점마다 설정. 과거분은 null 유지(추정 백필 금지).
- 코인 `Position.lowWaterMark` 추가 + 리스크 루프에서 HWM 과 함께 갱신. 응답 DTO 에 `mfePct`, `maePct` 계산 필드.

**ADR:** `docs/adr/trading/observability/0004-mode-entry-source-excursion.md`, `docs/adr/stock/observability/0003-signal-restore-and-mode.md`

## 작업 4 [P1] 코인 — 일봉 레짐을 신호 매수 필터로 전환, 리밸런싱 엔진은 끄고 구멍 3개를 막는다

**재검토 결과(2026-10-21):** 리밸런싱을 고쳐서 다시 켜는 방향을 버린다. 데이터상 이 봇의 수익 원천은 신호 매수 → 신호 매도뿐이다
(SIGNAL 출구 209건 +49,539원, 평균 +1.29%). 리밸런싱은 단일 알트에 자산 30~70% 를 한 번에 걸고, 6/5 포지션화 이후로는 손절 루프가
됐다(10/11~10/20 리밸런싱 진입 17건 -4,407원 = 자산 약 5.8%). 레짐은 그대로 쓸 가치가 있으니 **독립 매수 엔진이 아니라 신호 매수의
필터**로 옮긴다. 리밸런싱 엔진은 비교 대상으로 코드에 남기되 기본으로 끄고, 누가 켜더라도 손실 경로가 생기지 않게 막는다.

### 4-A. 일봉 레짐 서비스 `DailyRegimeService`
- 일봉 소스: `BithumbPublicApi` 에 `/v1/candles/days` 조회 추가. 기동 시 로드하고 하루 1회(KST 00:05 이후) 갱신해 메모리 캐시한다.
  보관 1분봉(90일) 집계는 API 실패 시 보조 소스로만 쓴다.
- 판정: 종가 vs 단순이동평균 `trading.regime.ma-days`(기본 20). 히스테리시스 `trading.regime.hysteresis-pct`(기본 0.02 — MA±2%
  밴드를 벗어나야 전환), 최소 유지 `trading.regime.min-days`(기본 3). 상태는 `BULL / BEAR / UNKNOWN`(데이터 부족·조회 실패).
  형성 중인 당일봉은 제외한다(ADR trading/strategy/0009 정합).
- 전환 시 `REGIME_CHANGED` 이벤트를 영속 저장한다(이전·새 상태, 종가, MA). `GET /api/trading/bot/status` 에 `regime` 노출.

### 4-B. 신호 매수 필터
- `trading.regime.filter-mode: OFF | BLOCK_BEAR | SCALE_BEAR` — **기본 OFF**(작업 6-B 결과로 결정).
  - `BLOCK_BEAR`: BEAR 에서 `TradingBotService.executeBuy()` 의 신호 매수를 막는다.
  - `SCALE_BEAR`: BEAR 에서 `calculateDynamicOrderRatio()` 결과에 `trading.regime.bear-size-multiplier`(기본 0.5)를 곱한다.
- `trading.regime.unknown-policy: BLOCK | ALLOW` — 필터가 켜져 있을 때 기본 BLOCK(ADR trading/risk/0005 fail-safe 진입 가드와 같은 원칙).
- 필터는 **진입에만** 적용한다. 매도 신호·손절·트레일링·시간청산·수동 주문은 영향받지 않는다.
- 차단·축소는 이벤트로 남기되 같은 사유는 1시간에 1회로 요약한다(스팸 방지). 1분봉 MA Trend 점수(+15)는 그대로 둔다.

### 4-C. 리밸런싱 엔진 — 기본 OFF + 켜졌을 때의 구멍 3개 봉인
- yaml `trading.rebalancing.enabled: false`(운영은 이미 `.env` 로 정지). 엔진 코드는 삭제하지 않는다.
- 레짐 판정을 4-A 서비스로 교체한다. 1분봉 MA60 경로는 `trading.rebalancing.regime-source: DAILY | MINUTE_MA60(레거시)` 옵션으로만
  남기고 기본은 DAILY 로 한다.
- `entrySource=REBALANCE` 포지션(작업 3)은 장중 SL/TP/트레일링/시간청산 대상에서 빼고, 재난 대비 비상 손절
  `trading.rebalancing.catastrophic-stop-pct`(기본 -0.15)만 적용한다.
- **구멍 1 — 수익일 때만 매도 가드:** 레짐 전환으로 목표 비중이 낮아질 때의 매도는 `min-sell-pnl-pct` 가드를 **무시**하고
  REBALANCE 포지션부터 FIFO 로 청산한다. 가드는 같은 레짐 안의 편차 매도에만 적용한다. 그렇지 않으면 약세 전환 뒤에도 손실 중인 70% 를
  비상 손절까지 들고 간다(10/11 밤 스킵 162회가 이 동작의 증거).
- **구멍 2 — 비상 손절 후 재매수:** 비상 손절이 나가면 다음 레짐 전환 전까지 리밸런싱 매수를 막는다. 이 차단 상태는 재시작 후에도
  이벤트·포지션 이력으로 복원돼야 한다. 막지 않으면 비중 0 → 편차 초과 → 쿨다운 뒤 재매수로 루프가 -15% 단위로 되살아난다.
- **구멍 3 — 검증 표본 편향:** 4-D 의 재활성화 기준을 최소 2년 일봉 리플레이로만 판정한다(보관 1분봉 90일은 ADA 상승기만 담고 있음).
- `REBALANCE_SKIPPED` 같은 사유 연속 스킵은 60분에 1회만 기록한다. ADR 에 "단일 알트 70% 노출" 위험을 명시한다.

### 4-D. 결정 기준 (작업 6-B·6-C 결과로 판단)
- **필터 켜기:** 6-B 에서 BEAR 진입분 기대값이 BULL 진입분보다 낮고, 필터를 적용했을 때 총손익과 MDD 가 **1/4~6/4 구간과 6/5 이후
  구간 모두**에서 나아지면 `BLOCK_BEAR` 또는 `SCALE_BEAR` 중 나은 쪽을 운영 `.env` 값으로 제안한다. 한 구간에서만 나아지면 OFF 유지.
- **리밸런싱 재활성화:** 6-C 에서 4-C 규칙이 "KRW 보유"와 "단순 보유"를 모두 위험조정 기준(총수익 ÷ MDD)으로 이길 때만 제안한다.
  아니면 꺼진 채 둔다. 둘 다 켜는 조합은 제안하지 않는다(같은 레짐에 이중 노출).

**ADR:** `docs/adr/trading/risk/0007-daily-regime-filter-and-rebalance-guards.md` (risk/0002·0003, strategy/0003 정련)

## 작업 5 [P1] 코인 출구 규칙 — 설정화 + 틱 하한 (값은 리플레이로 결정)

**재검토 결과:** 문서의 "시간청산 대칭화(손실에도 적용)"는 효과가 작다. 손절이 평균 보유 4.1시간에 이미 걸려 6시간 maxHold 에 도달하는
손실 포지션이 적기 때문이다. 더 큰 레버는 ① 이익 포지션을 6시간에 +0.6% 로 끊는 시간청산, ② 노이즈(2.4틱)보다 좁은 트레일링, ③ 틱
단위를 무시한 % 손절이다. 신호 매도 출구(+5.37%)가 가장 좋지만 다른 출구가 먼저 걸려 8건뿐이다.

**구현 (모두 `trading.risk.*` / `trading.bot.*` 설정, 기본 = 현재 동작. 단 틱 하한은 기본 ON):**
- Bithumb KRW 호가단위 유틸(공식 표로 확인 후 구현). `risk.min-trailing-ticks`(기본 5), `risk.min-stop-ticks`(기본 5):
  유효 트레일링 = max(trailing-stop%, 5틱/가격), 유효 손절 = min(stop-loss%, -5틱/가격). 290원 기준 트레일링 0.8% → 약 1.7%.
  이건 최적화가 아니라 "노이즈 미만 임계값 금지" 하한이라 기본 ON 으로 둔다(ADR 에 근거 명시).
- `risk.stop-mode: PERCENT | ATR` (+ `atr-period`, `atr-multiplier`, `atr-bar-minutes`(기본 15) 집계봉). 기본 PERCENT.
- `bot.time-exit-mode: BREAKEVEN_CLOSE(현행) | TIGHTEN_TRAIL | SIGNAL_GATED`.
  TIGHTEN_TRAIL = maxHold 도달 시 이익이면 청산 대신 트레일링을 max(손익분기, HWM-trail) 로 즉시 활성화.
  SIGNAL_GATED = 최신 신호 점수 ≤ 0 일 때만 청산.
- 손실 포지션 시간청산은 `bot.time-exit-loss-threshold`(기본 null=비활성) 옵션으로만 둔다.

**ADR:** `docs/adr/trading/strategy/0011-tick-aware-exits-and-time-exit-modes.md`

## 작업 6 [P1] 리플레이 하네스 — 작업 4·5 값의 결정 수단 (A: 출구, B: 레짐 필터, C: 리밸런싱)

`BACKTEST` 모드는 현재 PAPER 와 동일해 검증 수단이 없다. 운영 DB 사본으로 돌리는 오프라인 리플레이를 만든다.

- 입력: H2 DB 파일 사본 경로(`-Dreplay.db=/path/scheduledb`). 사용자가 `~/apps/calendar/.deploy/backup/` 의 백업이나 `data/` 사본을
  내려받아 쓴다. 운영 접속 금지.
- **A. 출구 리플레이:** 2026-07-01 이후 실제 진입(`openedAt`, `entryPrice`, `entryVolume`)을 고정하고, 1분봉 high/low 로 분 단위
  청산을 시뮬레이션한다. 같은 봉에서 SL·TP 가 둘 다 걸리면 **SL 먼저**(보수적). 수수료는 실거래 실측 0.04%×2(포지션 #571 검증값,
  설정으로 받기). 틱 반올림 적용.
- **보정 게이트:** 현행 설정 리플레이가 실제 7~10월 결과(245건, -8,892원, 손절 124건)를 **총손익 ±15%, 손절 건수 ±10%** 안에서
  재현해야 대안 결과를 신뢰한다. 재현 실패 시 원인(루프 주기 1분, 체결 슬리피지 등)을 보고서에 적고 멈춘다.
- 그리드: 트레일링 {0.8, 1.2, 1.7, 2.5}% × 활성화 {1.5, 2.0}% × time-exit-mode {3종} × maxHold {360, 720, 1440}분 × 틱 하한 {on, off}.
- **B. 레짐 필터 평가(작업 4-D 근거):** DB 의 실제 청산 포지션(2026-01-04~) 진입 시각마다 그 시점에 확정된 일봉(6-C 의 일봉 캐시 사용)으로
  레짐을 계산한다(미래 데이터 금지 — 진입 전날까지의 종가만). BULL/BEAR/UNKNOWN 진입별 건수·승률·기대값·총손익을 내고, 필터 모드별 가상 결과
  (BLOCK = 해당 포지션 제외, SCALE = 손익 × 배수)와 MDD 를 계산한다. **1/4~6/4 구간(리밸런싱 포지션 생성 전이라 전부 신호 진입)과
  6/5 이후 구간을 따로** 보고하고, 6/5 이후에서 `entrySource` 가 없는 과거분은 리밸런싱이 섞였을 수 있다고 명시한다.
  그리드: ma-days {10, 20, 60} × hysteresis {0, 2, 5}% × min-days {1, 3}.
- **C. 리밸런싱 엔진 리플레이(작업 4-C 재활성화 판정):** Bithumb 공개 일봉 최소 2년(2024-10~)을 받아 `build/replay/ada-daily.csv`
  로 캐시하고(네트워크 실패 시 그 사실을 보고하고 6-B·6-C 를 건너뜀), 4-C 규칙(DAILY 레짐, 히스테리시스, 전환 매도 가드 무시, 비상 손절 후
  차단, 수수료 0.04%×2)을 "KRW 보유"·"단순 보유"와 비교한다. 총수익, MDD, 총수익÷MDD, 매매 횟수. 그리드는 6-B 와 같다.
- 출력: `docs/data-analysis/coin-exit-replay-<date>.md`(A), `coin-regime-replay-<date>.md`(B·C) — 설정별 건수, 승률, 평균 이익/손실, 기대값, 총손익, 출구 사유 분포, MDD.
  상위 3개 설정을 추천하되 **표본이 기간 하나뿐이라 과최적화 위험**을 함께 적는다(7~8월로 고르고 9~10월로 검증하는 분할 포함).
- 실행: Gradle 태스크 또는 `@Tag("replay")` 테스트(기본 test 에서 제외).

## 작업 7 [P1 → 보류로 재분류] 주식 유니버스 ETF/ETN 제외

**재검토 결과: 하지 않는다.** 데이터가 반대 방향이다(ETF·ETN n=16 +0.75% vs 개별주 n=123 -0.64%, 인버스 n=5 +2.05%). 표본도
작고 SL/TP 미적용 추정이다. 저가주(1,000원 미만 n=12 +1.01%) 필터도 같은 이유로 보류한다.
- 대신 `Stock.productType`(STOCK / ETF / ETN, KIS 종목정보 — ADR stock/infrastructure/0008 소스 재사용)을 저장하고, 일일 리포트를
  유형별로 분해한다. `stock.universe.excluded-product-types`(기본 `[]`)만 마련해 둔다.
- 주식 전략 파라미터(갭 구간, 풀백 깊이 등)도 바꾸지 않는다. 작업 1 이후 PAPER 체결이 **100건 이상** 쌓이면 재평가한다.

## 작업 8 [P1, 신규] 재시작 후 자동 시작 옵션

**근거:** 10/20 `.env` 변경 재시작 후 주식 봇이 STOPPED 가 됐다(10/17부터 가동 중이었음). `resumeProtectionOnStartup()` 은 오픈
포지션이 있을 때만 보호 모드로 재개하고, 코인 `TradingBotService` 도 같은 구조다. 운영자가 재시작할 때마다 수동 start 가 필요하다.
- `stock.bot.auto-start`, `trading.bot.auto-start`(기본 false, env `STOCK_BOT_AUTO_START`/`TRADING_BOT_AUTO_START`). true 이고
  enabled 이면 `ApplicationReadyEvent` 에서 `start()`. 오픈 포지션이 있으면 기존 보호 복구 경로를 우선한다(충돌 시 복구 우선).
- 코인: 재시작으로 서킷브레이커 연속손실 카운터가 리셋되는 문제(이벤트 RECOVERY_RESUMED 문구)를 auto-start 와 함께 해결 — 당일 연속
  손실을 DB 청산 이력에서 재계산해 복원.
- ADR: `docs/adr/stock/modes/0005-auto-start-on-boot.md`(코인 쪽은 같은 ADR 에서 함께 다루거나 trading/modes/0004)

---

## 범위 밖

P2(analytics 성능, 설정 화면 동기화, `/api/stock/**` GET 권한, H2 내보내기), LIVE 전환, 코인 신호 점수 임계값 변경, 주식 전략
파라미터 변경.

## 완료 보고 형식

1. 작업별: 변경 파일, 추가한 설정 키와 기본값, 스키마 변경과 백필 SQL, 새 테스트.
2. `./gradlew test` 결과(테스트 수).
3. 리플레이 실행 방법(명령 한 줄)과, DB 사본을 아직 받지 않았다면 그 상태로 끝났다는 사실.
4. 운영 반영 메모: 필수 env 없음 / 선택 env 목록, 배포 후 확인할 API 응답 필드.
