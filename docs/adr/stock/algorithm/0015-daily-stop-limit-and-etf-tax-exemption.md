# ADR-0015 (stock/algorithm): 일일 손절 한도 + ETF·ETN 거래세 면제 반영

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-24 |
| 도메인 | stock |
| 관심사 | 알고리즘 / 리스크·비용 모델 |
| 관련 ADR | [0014 반등 확인·최소 주가](0014-bounce-confirmation-and-min-price.md), [0008 비용 모델](0008-screening-selection-and-cost-model.md), [0011 상품 유형](0011-product-type-and-deferred-etf-etn-exclusion.md) |
| 관련 이슈 | 2026-12-24 PAPER 32건(12/14~24) 진단 |

## Context

**손절이 하루에 몰린다.** 일별 결과 순서(W 이익, S 손절, L 기타 손실):
12/14 LWLWWSS · 12/16 S · 12/17 **SSS** · 12/18 S · 12/21 SWWSS · 12/22 WLSWW · 12/23 WWSSL · 12/24 **SSS**.
12/17·12/24 는 세 건이 09:23~09:24 거의 동시에 진입해 모두 손절 — 개별 종목이 아니라 시장 전체가 밀린 날이다.
사후 적용: 당일 손절 1건 후 신규 진입 중단 → 32건 -25,273원이 22건 -18,789원(+6,484원). 2건 후 중단은 29건 -19,808원.

**ETF·ETN 에 주식 거래세를 매기고 있었다.** 비용 모델은 모든 매도에 0.20% 세금을 적용하지만 국내 상장 ETF·ETN 은 증권거래세가 면제다.
12월 체결의 절반 가까이가 ETF(0193T0·0148J0·462330·233740·122630·069500 등)라 PAPER 손익이 건당 0.2%p 비관적이었고,
TP 순이익 게이트도 그만큼 엄격해 ETF 익절이 늦게 발동했다.

## Decision

- `stock.risk.max-daily-stop-losses`(기본 **1**, env `STOCK_RISK_MAX_DAILY_STOP_LOSSES`, 0 = 비활성) — 당일(현재 봇 모드) 손절 청산 수가 한도에 닿으면
  `executeEntries` 가 신규 진입을 건너뛴다. 보유 포지션의 리스크 관리·시간청산은 그대로.
- `StockProperties.Risk.sellTaxRateFor(productType)` — ETF·ETN 은 0, 주식·모름은 `sell-tax-rate`. 매도 원장·포지션 손익
  (`StockPositionService.executePartialExit`)과 TP 순이익 게이트(`StockRiskService`)가 종목 행의 `productType` 으로 세율을 고른다.

## Consequences

- 손절 한도는 하루 진입 수를 더 줄인다(0014 와 겹침). 시장 동반 하락일 방어가 목적이고, 지수 기반 장세 필터(미구현)가 생기면 대체를 검토한다.
- ETF 손익이 실제에 가까워진다. 과거 행은 재계산하지 않는다.
