# ADR-0005 (stock/observability): 분봉 수집(중복 없는 장부 방식)·판정 로직 순수 함수 분리·분봉 리플레이

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-25 |
| 도메인 | stock |
| 관심사 | 관측성 / 전략 검증 데이터원 |
| 관련 ADR | [0004 MFE/MAE](0004-position-price-excursion.md), [algorithm/0012](../algorithm/0012-pullback-high-tracks-intraday-high.md)~[0015](../algorithm/0015-daily-stop-limit-and-etf-tax-exemption.md), 코인 리플레이 [trading/observability/0005](../../trading/observability/0005-offline-replay-harness.md) |
| 관련 문서 | 전략 계획 https://claude.ai/artifact/VDzSB5VxHBxXB7mK3WsGPp · 상세 설계 https://claude.ai/artifact/3d67xWcZZPen4eKxFjFrvf |

## Context

PAPER 12/1~12/24 54건이 누적 적자인 상황을 임계값 손질로는 못 고친다. 새 진입·출구 규칙을 실거래 전에 고르려면 장 초반 분봉이 필요한데 STOCK_CANDLES 는 0건이고,
판정 로직은 서비스(PullbackDetectionService·StockRiskService)에 Spring 의존과 섞여 있어 과거 데이터로 돌릴 수 없었다.
KIS 주식일별분봉조회(FHKST03010230)는 과거 1분봉을 최대 1년, 호출당 120건까지 준다 → 기다리지 않고 백필할 수 있다.

## Decision

1. **저장(중복 없음)** — 새 테이블 3개, 기존 `stock_candles` 는 그대로 둔다.
   - `stock_minute_bar` PK(trade_date, stock_code, minute_idx) — 09:00(0)~11:30(150) 151분, 가격 INT·거래량 BIGINT.
   - `stock_universe_day` PK(trade_date, stock_code) — 그날 후보(source PROXY/PINNED/FALLBACK/RANK/SCREENED, 시가 갭%, 선정 여부).
   - `stock_bar_fetch_log` PK(trade_date, stock_code) — 수집 장부. COMPLETE·NO_DATA 는 확정, PARTIAL·FAILED 는 `max-attempts`(3)까지 재시도.
     장부가 확정이면 API 를 다시 부르지 않는다 = 중복 저장·중복 호출이 구조적으로 없다.
   - 종목·일 단위로 delete → 배치 insert → 장부 기록을 한 트랜잭션(JdbcTemplate, `MinuteBarJdbcAdapter`). 장부·유니버스는 H2 `MERGE ... KEY`.
2. **수집** — `MinuteBarCollector`: 11:30 기준 1회 호출(≤120행), 09:00 까지 안 오면 가장 이른 분−1 기준 2회째. `UniverseDayRecorder`: 일봉 차트로
   시가 갭을 계산해 대상 = 지수 대용 ETF(069500·229200) ∪ 선정 종목 ∪ 갭 ≥ `screening.floor-gap-percent`.
3. **실행** — 매 거래일 15:40(`MinuteBarScheduler`, 직전 5거래일 따라잡기, 730일 보관) + 관리자 백필 API
   `POST /api/stock/bars/backfill?from&to`(장중 08:00~15:35·미래·1년 초과·실행 중이면 거부, 데몬 스레드), `GET /status`, `GET /coverage`.
   설정 `stock.bars.*`(`StockBarProperties`, 기본값만 쓰므로 yaml 변경 없음).
4. **판정 로직 순수 함수 분리(운영 동작 불변)** — `PullbackStateMachine.step`(고점·눌림·반등 전이), `EntryGate.evaluate`(체결강도·호가·눌림 시간),
   `ExitRules.decide`(손절 → 트레일링 → TP3>TP2>TP1, 시간 감쇠). 서비스는 이 함수를 부르고 로그·신호·주문만 한다. 기존 267개 주식 테스트 그대로 통과.
5. **리플레이** — `StockReplayEngine`(2026-12-27 [0006](0006-trading-screens-decision-cards.md) 에서 테스트 소스 → `stock/application/replay` 로 이동, 화면 API 와 러너가 공유) 이 위 순수 함수와 `StockPosition` 을 그대로 쓴다. 분봉 하나 = 틱 4개(양봉 O→L→H→C,
   음봉 O→H→L→C), 틱마다 청산 판정 → 상태 전이, 진입은 다음 분봉 시가 × (1+슬리피지), 손절·트레일링은 수준을 위에서 뚫으면 수준 가격,
   갭 하락이면 그 가격, 11:20 분봉 종가 TIME_EXIT. 체결강도·호가는 분봉에 없어 통과로 가정(설정 가능).
   `./gradlew replay --tests '*StockReplayRunnerTest*' -Dreplay.db=<H2 사본>` → `build/replay/stock-replay-<날짜>.md`(건수·승률·거래당·PF·최대낙폭·앞뒤 절반)
   + 설정별 CSV + PAPER 대조(진입 ±2분 일치율 목표 70%, 청산 사유 80%).

## Consequences

- 1년치 백필(유니버스 ~30~40종목 × 250일 ≈ 1만 호출, 호출 간격 100ms 로 약 30~40분, 저장 ~100MB 미만)로 후보 전략 B(ORB)·C(VWAP)·D(R배수 출구)를
  같은 데이터로 비교할 수 있다. 채택 기준(100건·20일·거래당 +0.2%·PF 1.3·앞뒤 절반 모두 플러스)은 전략 계획 문서를 따른다.
- 리플레이는 체결강도·호가를 모르고 5초 폴링 대신 분봉 4틱이라 운영보다 낙관적일 수 있다 → PAPER 대조 일치율이 목표에 못 미치면 결과를 쓰지 않는다.
- 유니버스는 수집 시점 일봉으로 재구성한 근사치다(거래량 순위는 그날 기록이 없으면 FALLBACK·RANK peek 로 대체).
