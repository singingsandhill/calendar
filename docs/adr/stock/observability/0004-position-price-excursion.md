# ADR-0004 (stock/observability): 포지션 보유 중 가격 경로(MFE/MAE) 기록

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-13 |
| 도메인 | stock |
| 관심사 | 관측성 / 출구 재보정 데이터원 |
| 관련 ADR | [algorithm/0012 기준 고점 추종](../algorithm/0012-pullback-high-tracks-intraday-high.md), [algorithm/0007 청산 구조](../algorithm/0007-exit-structure-recalibration.md), 코인 쪽 대응 [trading/observability/0004](../../trading/observability/0004-mode-entry-source-excursion.md) |
| 관련 이슈 | 2026-12-13 PAPER 실측 진단 |

## Context

12/1~12/10 PAPER 22건 중 TP 0건, 손절 17건(7건은 진입 10분 안, 최단 15초). 손절이 너무 좁은지, TP1 +5%·TP3 +10% 가 2시간 창에서
닿을 수 없는 값인지 판단하려면 보유 중 가격이 어디까지 갔는지(MFE)와 어디까지 밀렸는지(MAE)가 필요한데, 주식 봇은 캔들을 저장하지 않고
포지션에는 `dayHighPrice`(거래소 당일고가)뿐이다. 코인 봇은 이미 MFE/MAE 를 기록한다.

## Decision

- `StockPosition.maxPriceSinceEntry`·`minPriceSinceEntry` — 리스크 루프(`StockRiskService.checkPositionRisk`)가 매 틱, **손절·익절 판정 전에**
  `recordPriceExcursion(currentPrice)` 를 호출해 청산 틱 가격까지 포함한다(`closePosition` 이 같은 객체를 저장).
- 스키마: `stock_positions.max_price_since_entry`·`min_price_since_entry` nullable DECIMAL(15,2) — `ddl-auto: update` 로 추가, 백필 없음(레거시 null).
- 파생: `maxFavorableExcursionPct()`·`maxAdverseExcursionPct()` (진입가 대비 %, 비용 미차감). `/api/stock/positions*` 응답에 `mfePercent`·`maePercent`.
- 해상도는 폴링 주기(5초) — 틱 사이 극값은 놓친다. 재보정 용도로는 충분하다.

## Consequences

- 2~3주(약 30~40건) 쌓이면: (1) 손절 건의 MFE 분포 — 진입 후 한 번도 +0.5% 를 못 넘었다면 진입 트리거 문제, (2) 전체 MFE 분위수로 TP1 을
  도달 가능한 값으로, (3) 승리 건의 MAE 로 손절 폭을 재보정한다. 임계값 변경은 이 데이터로만 결정한다.
