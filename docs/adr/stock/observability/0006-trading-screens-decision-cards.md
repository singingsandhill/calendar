# ADR-0006 (stock/observability): 트레이딩 화면을 "판단 카드" 중심으로 — 한국 시각 통일·현행 규칙 성과·추세 판정표·정지/재시작 알림

| 항목 | 값 |
|---|---|
| 상태 | Accepted |
| 날짜 | 2026-12-27 |
| 도메인 | stock, trading (두 봇 화면 공용) |
| 관심사 | 관측성 / 운영 화면 |
| 관련 ADR | [0004 MFE/MAE](0004-position-price-excursion.md), [0005 분봉·리플레이](0005-minute-bar-collection-and-replay.md), [algorithm/0012~0015](../algorithm/0015-daily-stop-limit-and-etf-tax-exemption.md), [trading/strategy/0012 BTC 일봉 추세](../../trading/strategy/0012-btc-daily-trend.md) |
| 관련 문서 | 화면 점검 문서 https://claude.ai/artifact/G863WUJ8UobGrVqQucxEDa |

## Context

2026-12-27 운영 화면 점검: 접속해서 얻는 정보가 명확하지 않았다.

- **시각 9시간 어긋남** — 운영 JVM 시간대가 UTC 라 `LocalDateTime.now()` 저장값이 UTC 다. 주식 기록이 00:33(=09:33 KST)으로, 시간대 분포가 엉뚱한 칸으로,
  코인 보유 시간이 "559분"으로 보였다(시간대 없는 문자열을 브라우저가 KST 로 읽음).
- **코인 PAPER 인데 LIVE 숫자** — 대시보드가 `/api/trading/profit/summary` 를 mode 없이 불러 기본값 LIVE 기록(0건)과 실계좌 총액을 보여 줬다.
  평가손익은 시세 응답 전 진입가로 계산돼 +0% 로 보였다.
- **옛 전략 화면** — 제목 "ADA", 리밸런싱 목표 70% 카드와 편차 알림 1건, 1분봉 MA60 BEAR 표시가 일봉 추세(DAILY_TREND)와 무관하게 남아 있었다.
- **재시작 후 보호 모드** 를 화면을 열기 전엔 알 수 없었다. 코인 봇은 재시작마다 사람이 Start 를 눌러야 한다.
- **주식 판단 정보 부재** — 장 마감 뒤 "다음" 이 —, 오늘 거래가 없으면 빈 화면, 규칙이 바뀐 날(0012~0015) 이전 거래와 섞인 누적만 있어
  현행 규칙이 통하는지 알 수 없었다. 설정 화면은 쓰지 않는 손절 -5% 와 틀린 TP3 설명을 보여 줬다.

## Decision

1. **한국 시각은 출력 직전에만** — `common/presentation/time/ServerTime`(`kst`/`kstLocal`/`kstString`)과 템플릿용 빈 `@kst`(`KstFormatter`).
   API 는 `+09:00` 오프셋을 붙여 내보내고 저장값은 바꾸지 않는다. 개발 PC(KST JVM)에서는 변화 없음.
2. **공용 성과 요약** — `common/application/stats/TradeStats`: 건수·승률·거래당 기대손익·PF·최대 낙폭·연속 손실·비용·누적 곡선. 금액은 비용 차감 후.
3. **주식** — `StockPerformanceService` + `GET /api/stock/performance`(기본 = 현행 규칙 적용일부터), `/last-day`, `/trades.csv`.
   규칙 적용일은 `StockPerformanceService.RULE_VERSIONS`(새 매매 규칙을 배포하면 한 줄 추가). 채택 기준 100건·20거래일·+0.2%·PF 1.3·앞뒤 절반 플러스를 진척으로 표시.
   대시보드에 상태 줄·마지막 거래일·누적 곡선(규칙 변경 표시)·분봉 수집 카드(백필 버튼)·거래별 1분봉 차트(`GET /api/stock/bars/day`)를 `stock-insights.js` 로 붙였다.
   기록 화면은 종목명·MFE/MAE·규칙 열·CSV, 설정 화면은 실제 손절식(눌림 저점 −1%, 최대 −2%)·일일 손절 한도·최저 주가·ETF·ETN 세금 0·모드.
4. **리플레이 겹쳐 보기** — 엔진(`StockReplayEngine`·`StockReplayConfig`·`ReplayReport`)을 `src/test` 에서 `stock/application/replay` 로 옮기고
   `GET /api/stock/replay?from&to`(읽기 전용, 180일 이내, 동시 1건)를 추가. 테스트 러너는 같은 클래스를 쓴다.
5. **코인** — 읽기 전용 `TrendDashboardService` + `/api/trading/trend/{status,chart,performance}`: 다섯 몫 판정표(이동평균·밴드·다음 판정에서 사고팔 가격),
   봇 자본과 장기 보유 BTC 분리(PAPER 는 KRW 현금, LIVE 는 KRW + 봇 포지션), 8주 검증 카드(진행 일수, 판정 누락일, 체결가 vs 그날 시가),
   누적 손익 vs 그냥 보유, 일봉 차트. 화면은 전략이 DAILY_TREND 면 추세 카드, 아니면 기존 카드(`trading-trend.js`). 손익 API 호출에 현재 모드를 넘긴다.
   매매 로직은 건드리지 않았다(PAPER 8주 검증 중). 판정 누락일 계산용으로 이벤트 저장소에 `findByEventTypeSince` 읽기 메서드만 추가.
6. **알림** — `TradingEventService` 가 기록 후 `TradingAlertSignal` 을 발행하고 `TradingAlertMailer` 가 CRITICAL 및 BOT_STOPPED·RECOVERY_RESUMED·BOT_AUTO_STARTED 를
   관리자 메일(`stock.mail.*` 재사용)로 보낸다. 같은 종류 30분 1회, 별도 데몬 스레드. 보호 모드 메일엔 Start 링크.
7. **두 봇 한 줄** — 코인 상단 바에 모드 배지·주식 봇 칩, 주식 상태 줄에 코인 봇 상태.

## Consequences

- 시각 문제는 화면만 고친다. DB 값은 여전히 JVM 시간대(운영 UTC)라 H2 콘솔·SQL 로 볼 땐 +9시간 해야 한다.
- 규칙 적용일 표는 코드에 있다 — 새 algorithm ADR 배포 때 갱신을 잊으면 "현행 규칙 이후" 구간이 틀린다.
- 리플레이 API 는 하루 분봉 전체(약 100종목×151분)를 하루씩 읽는다. 180일 상한·동시 1건으로 메모리(컨테이너 700MB)를 보호한다.
- 코인 추세 카드 API 는 빗썸 잔고·시세를 부르므로 화면 갱신은 60초 간격.
- 알림 메일은 메일 설정이 켜져 있어야 간다(주식 일일 리포트와 같은 스위치).
