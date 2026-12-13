# ADR-0013 (stock/algorithm): 눌림 지속시간을 진입 필수 조건으로

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-13 |
| 도메인 | stock |
| 관심사 | 알고리즘 / 진입 검증 |
| 관련 ADR | [0003 진입 검증 엄격성](0003-entry-validation-strictness.md), [0012 기준 고점 추종](0012-pullback-high-tracks-intraday-high.md), [observability/0004 MFE/MAE](../observability/0004-position-price-excursion.md) |
| 관련 이슈 | 2026-12-13 PAPER 실측 진단 (H2 `stock_entry_attempts` × `stock_positions`) |

## Context

진입 검증은 체결강도·호가 불균형·눌림 지속시간(3~15분) 중 2개(soft 2/3)면 통과였다. H2 전체 기간(8/3~12/10) 통과 253건 중
**163건(64%)이 눌림 3분 미만**에서 체결강도+호가로 통과했고, 세 조건을 모두 만족한 건 7건뿐이다.

12/1~12/10 PAPER 체결 22건을 통과 조합별로 나누면:

| 통과 조합 | 건수 | 결과 |
|---|---|---|
| 체결강도+호가 (눌림 3분 미만: 4~136초) | 12 | **0승 12패**, -22,415원 |
| 시간 포함 (눌림 3분 이상) | 10 | 3승 7패, -10,232원 |

3분 미만 눌림의 상당수는 풀백 임계(-1.5%)를 찍고 수 초 만에 +0.2% 튄 것으로, "눌림 후 반등"이 아니라 틱 노이즈다.

## Decision

- `stock.entry.require-pullback-duration`(기본 true, env `STOCK_ENTRY_REQUIRE_PULLBACK_DURATION`) — 눌림 지속시간 조건을 soft 2/3 와 **별개로 필수**로.
  즉 시간 + (체결강도 또는 호가) 중 하나. false 면 종전 soft 2/3.
- 거절 사유는 시간 미달이면 `time` 으로 기록(진입 시도 화면·일일 리포트 집계).
- 3분·15분 임계와 다른 두 조건은 그대로.

## Consequences

- 진입 빈도가 크게 준다(통과 253건 중 163건이 이 조건으로 막혔을 경로). 0체결 날이 늘 수 있다.
- 표본이 작다(22건). 시간 포함 10건도 3승 7패로 이익은 아니다 — 이 결정은 "확실히 나쁜 경로 차단"이고, 출구 재보정은
  [observability/0004](../observability/0004-position-price-excursion.md) MFE/MAE 30~40건 이후에 한다.
- 참고(미반영): 체결강도 PASS 진입 16건은 0승, 체결강도 FAIL(호가+시간) 6건은 3승 3패였다. 표본이 너무 작아 조건을 뒤집지 않고 관찰만 한다.

## 검증

`PullbackDurationRequiredTest` — 10초 눌림은 체결강도·호가 PASS 여도 거절, 200초 눌림은 진입, 플래그 off 시 종전 2/3.
