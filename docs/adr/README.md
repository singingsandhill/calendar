# Architecture Decision Records (ADR)

이 디렉토리는 Calendar 프로젝트의 굵직한 아키텍처·정책 결정을 **결정 단위**로
보관한다. 새 멤버가 들어왔을 때, PR 리뷰에서 결정을 인용할 때, 비슷한 회귀를
재현하지 않으려 할 때 첫 번째로 펼치는 곳.

각 ADR 은 한 가지 결정만 담고, 외부 트리거(왜 그 결정이 강요됐는가) → 결정 →
대안 비교 → 영향 순서로 서술한다.

작성 컨벤션과 템플릿: [`_template.md`](_template.md).

---

## View 1 — 도메인 × 관심사 매트릭스

| 도메인 \ 관심사 | 도메인 모델 | 인프라/외부 | UX·프론트 | SEO | i18n | 관측성 | 알고리즘 | 모드 | 보안·에러 | 합계 |
|---|---|---|---|---|---|---|---|---|---|---|
| **common**   | — | 5 | — | 20 | 4 | 3 | — | — | 9 | 41 |
| **datedate** | 15 | — | 11 | — | — | — | — | — | — | 26 |
| **runner**   | 2 | — | — | — | — | — | — | — | — | 2 |
| **trading**  | — | 5 | — | — | — | 5 | 19 | 3 | — | 32 |
| **stock**    | — | 9 (동시성 포함) | — | — | — | 3 | 11 | 5 | — | 28 |
| **합계** | 17 | 19 | 11 | 20 | 4 | 11 | 30 | 8 | 9 | **129** |

총 **129개 ADR**.

---

## View 2 — 시간순 (커밋 author date 기준)

| 시기 | 도메인 | ADR | 트리거 |
|---|---|---|---|
| 2025-12-14 | common/seo | [0001 SeoMetadata SSOT](common/seo/0001-seo-metadata-as-ssot.md) | MVP 출시 #9 |
| 2025-12-19 | common/seo | [0007 콘텐츠 페이지 확장](common/seo/0007-content-pages-for-adsense.md) | AdSense 거절 회복 #14 |
| 2025-12-20 | common/seo | [0006 ads.txt / naver 정적 엔드포인트](common/seo/0006-explicit-static-endpoints.md) | AdSense 인식 실패 #10 |
| 2025-12-27 | common/security | [0001 Runner 어드민 폼 로그인](common/security/0001-runner-admin-only-form-login.md) | 러닝 크루 페이지 #17 |
| 2026-01-01 | trading/strategy | [0001 8개 지표 컨센서스](trading/strategy/0001-multi-indicator-consensus.md) | 코인 봇 초기 구현 #17 |
| 2026-01-06 | common/seo | [0002 HTTP→HTTPS 통일](common/seo/0002-http-to-https-unification.md) | GSC "리디렉션 포함된 페이지" #18 |
| 2026-01-11 | runner | [0002 출석 삭제 어드민 전용](runner/0002-attendance-deletion.md) | 운영 #17 |
| 2026-01-12 | runner | [0001 인증 없이 런 생성](runner/0001-anonymous-run-creation.md) | 가입 마찰 제거 #17 |
| 2026-01-16 | common/error-handling | [0001 REST/MVC 2-layer 예외 처리](common/error-handling/0001-two-layer-exception-handling.md) | 에러 처리 강화 #16 |
| 2026-01-23 | stock/infrastructure | [0004 N+1 제거 + 배치 + KIS 재시도](stock/infrastructure/0004-n-plus-one-and-batch-candle.md) | 봇 알고리즘 1차 정리 #17 |
| 2026-01-25 | trading/strategy | [0003 적자 매매 방지 가드](trading/strategy/0003-loss-prevention-guards.md) | 코인 적자 매매 #17 |
| 2026-04-07 | common/seo | [0005 robots Disallow 좁히기](common/seo/0005-robots-disallow-narrowing.md) | GSC 색인 실패 |
| 2026-04-12 | trading/strategy | [0002 MA 수렴 시 크로스 억제](trading/strategy/0002-ma-convergence-suppression.md) | 횡보장 위신호 |
| 2026-04-13 | common/error-handling | (포함, ADR 0001 참조) | — |
| 2026-04-19 | common/i18n | [0002 로케일 즉시 적용](common/i18n/0002-immediate-locale-application.md) | KO→EN 토글 한 번에 안 먹는 버그 |
| 2026-04-20 | datedate/domain | [0001 Schedule 애그리거트 불변식](datedate/domain/0001-schedule-aggregate-invariants.md) | 도메인 정합 #17 |
| 2026-04-20 | datedate/domain | [0002 Selection JSON 컨버터](datedate/domain/0002-selections-json-converter.md) | 영속성 단순화 |
| 2026-04-20 | datedate/domain | [0003 일정 미존재 시 create 분기](datedate/domain/0003-no-auto-create-on-missing-schedule.md) | 자동 생성 부작용 |
| 2026-04-20 | datedate/frontend | [0001 ES 모듈 분해](datedate/frontend/0001-es-module-decomposition.md) | inline 핸들러 제거 |
| 2026-05-01 | stock/observability | [0001 TradeEvents + KST 회전 + BotStatus 메트릭](stock/observability/0001-trade-events-logger-and-bot-metrics.md) | "봇이 죽었나 후보가 없나" 구분 |
| 2026-05-01 | stock/algorithm | [0001 시간/설정 정합화 + 매직넘버 외부화](stock/algorithm/0001-time-config-and-magic-numbers-externalized.md) | 운영 토글 가능 |
| 2026-05-01 | stock/algorithm | [0002 UniverseBuilder 스냅샷](stock/algorithm/0002-universe-builder-snapshot.md) | pre-market 비어있던 TODO |
| 2026-05-01 | stock/algorithm | [0003 진입 검증 위양성 제거](stock/algorithm/0003-entry-validation-strictness.md) | orderbook null 통과 버그 |
| 2026-05-01 | stock/algorithm | [0004 TP1·TP2·TP3 비순차화](stock/algorithm/0004-tp-independent-triggers.md) | 익절 누락 |
| 2026-05-01 | stock/infrastructure | [0001 KIS rate-limit Semaphore](stock/infrastructure/0001-kis-rate-limit-semaphore.md) | KIS 429 |
| 2026-05-01 | stock/infrastructure | [0002 종목별 ReentrantLock](stock/infrastructure/0002-per-symbol-reentrant-lock.md) | 매수/매도 race |
| 2026-05-01 | stock/infrastructure | [0003 ThreadPoolTaskScheduler](stock/infrastructure/0003-thread-pool-task-scheduler.md) | 스크리닝/트레이딩 병렬 |
| 2026-05-01 | stock/modes | [0001 PAPER/BACKTEST + Clock 빈](stock/modes/0001-paper-backtest-mode-and-clock-bean.md) | 결정성 테스트 |
| 2026-05-01 | common/i18n | [0001 Cookie-then-Accept-Language](common/i18n/0001-cookie-then-accept-language-resolver.md) | KO 기본 + EN 보조 |
| 2026-05-01 | common/i18n | [0003 NumberFormat 천단위 그룹화 차단](common/i18n/0003-message-format-numberformat-grouping.md) | "2,026/5" 타이틀 버그 |
| 2026-05-01 | common/seo | [0003 Sitemap lastmod 신뢰도 회복](common/seo/0003-trustworthy-sitemap-lastmod.md) | Google 2023 lastmod 정책 |
| 2026-05-01 | common/seo | [0004 hreflang + 토글 rel 속성](common/seo/0004-hreflang-canonical-locale-toggle.md) | i18n SEO 색인 |
| 2026-05-01 | datedate/frontend | [0002 공유 Create 모달](datedate/frontend/0002-shared-create-schedule-modal.md) | CTA 컨텍스트 이탈 |
| 2026-05-01 | datedate/frontend | [0003 모달 Year/Month 동적](datedate/frontend/0003-modal-year-month-dynamic-init.md) | 시점 캐시 버그 |
| 2026-05-01 | datedate/ux | [0001 참가자 색 ↔ 셀 강조 동기화](datedate/ux/0001-participant-color-cell-sync.md) | 누가 선택했는지 식별 불가 |
| 2026-05-01 | datedate/ux | [0002 온보딩 배너 영구화](datedate/ux/0002-onboarding-banner-persistence.md) | 다시 열 방법 부재 |
| 2026-05-01 | datedate/ux | [0003 링크 4-state + 카드 어포던스](datedate/ux/0003-link-state-and-card-affordance.md) | 탭 오인 / :visited 보라 |
| 2026-05-18 | common/seo | [0009 IndexNow 능동 색인 제출](common/seo/0009-indexnow-active-submission.md) | 크롤러 재방문 대기로 인한 색인 지연 — Bing/Yandex/Naver 보조 채널 |
| 2026-05-30 | trading/modes | [0001 PAPER 기본 모드 + 주문 게이트](trading/modes/0001-paper-mode-default-and-order-gate.md) | 수익성 감사 P0-1 — 실거래 사고 방지 / 백테스트 |
| 2026-05-30 | trading/risk | [0001 서킷브레이커(일일·연속 손실)](trading/risk/0001-circuit-breaker-daily-and-consecutive-loss.md) | 수익성 감사 P0-2 — 데스스파이럴 차단 |
| 2026-05-30 | trading/risk | [0002 리밸런싱 회계 정합](trading/risk/0002-rebalance-position-accounting.md) | 수익성 감사 P1-3 — 유령 코인/잔고 드리프트 |
| 2026-06-03 | stock/algorithm | [0005 거래량순위 동적 유니버스](stock/algorithm/0005-dynamic-universe-volume-rank.md) | 봇 로그 분석 P0-2 — rank=0 정적 대형주 풀 |
| 2026-05-30 | trading/risk | [0003 진입·시간 리스크 가드](trading/risk/0003-entry-and-time-risk-guards.md) | 수익성 감사 P2-8/10/12 — 정체/물타기/과집중 |
| 2026-05-30 | trading/risk | [0004 수동매매 정합 + 엔진 핑퐁 방지](trading/risk/0004-manual-trade-position-consistency-and-engine-coordination.md) | 수익성 감사 #3/P2-11/P2-9 |
| 2026-05-30 | trading/infrastructure | [0001 주문 실행 트랜잭션 경계](trading/infrastructure/0001-order-execution-transaction-boundary.md) | 수익성 감사 P0-3 — HTTP/sleep in tx |
| 2026-05-30 | trading/strategy | [0004 수수료 비용모델/순수 마진 임계](trading/strategy/0004-fee-cost-model-and-net-margin-threshold.md) | 수익성 감사 P1-8/P1-9 — 수수료 이중계상 |
| 2026-05-30 | trading/strategy | [0005 출구 R:R 재보정](trading/strategy/0005-exit-risk-reward-recalibration.md) | 수익성 감사 P1-1/P1-2 — 보상/위험 역전 |
| 2026-05-30 | trading/strategy | [0006 Wilder RSI](trading/strategy/0006-wilder-rsi.md) | 수익성 감사 P2-4 — 비표준 RSI |
| 2026-05-30 | trading/strategy | [0007 다이버전스 피벗 강화](trading/strategy/0007-divergence-pivot-strengthening.md) | 수익성 감사 P2-1 — 1분봉 잡음 피벗 |
| 2026-05-30 | trading/strategy | [0008 지표 잡음 감소(Slow Stoch/RSI추세)](trading/strategy/0008-indicator-noise-reduction.md) | 수익성 감사 P2-5/P2-6 |
| 2026-05-30 | trading/strategy | [0009 형성봉 제외(기본 OFF)](trading/strategy/0009-exclude-forming-candle.md) | 수익성 감사 P2-2 — 룩어헤드/리페인트 |
| 2026-05-30 | trading/strategy | [0010 모멘텀 가중 하향](trading/strategy/0010-momentum-weight-reduction.md) | 수익성 감사 P2-7 — ADR-0001 ±135 정련 |
| 2026-06-07 | common/security | [0002 앱인토스 미니앱용 /api CORS 허용](common/security/0002-cors-for-apps-in-toss-miniapp.md) | 미니앱(별도 origin) fetch 가 preflight 에서 차단 |
| 2026-06-11 | datedate/domain | [0004 GET owner 자동 생성 제거 → 404 + 빈 대시보드](datedate/domain/0004-no-owner-auto-create-on-get-dashboard.md) | AdSense 재심사 감사 — 소프트 404 / GET mutation |
| 2026-07-06 | common/security | [0003 트레이딩 제어·실주문 API 관리자 전용](common/security/0003-admin-only-trading-control-api.md) | 운영 리뷰 P0-1 — 무인증 실주문 API 노출 |
| 2026-07-08 | trading/infrastructure | [0002 주문 선영속화 + 틱 스윕 + Position 생성](trading/infrastructure/0002-order-pre-persistence-and-tick-sweep.md) | 운영 리뷰 §8-B — 응답 유실 시 무보호 포지션 |
| 2026-07-08 | trading/infrastructure | [0003 Bithumb v2 주문 API 마이그레이션](trading/infrastructure/0003-bithumb-v2-order-api-migration.md) | v2 릴리스(2026-06-30) — 어댑터 정규화 + 기본 V1 라우팅 |
| 2026-07-11 | common/security | [0004 카카오 OAuth2 로그인](common/security/0004-kakao-oauth2-login.md) | datedate "내 기록" 기능 — 선택적 로그인 도입 |
| 2026-07-11 | datedate/domain | [0005 활동 이벤트 테이블 기반 연간 recap](datedate/domain/0005-user-activity-event-recap.md) | 연간 Wrapped 스타일 recap — voters 구조 무변경 |
| 2026-07-17 | datedate/domain | [0006 인기 순위 노출 기준 (2표+블록리스트)](datedate/domain/0006-popularity-exposure-criteria.md) | 홈 첫 화면에 0표·비속어 입력 원문 노출 |
| 2026-07-24 | stock/algorithm | [0006 거래량순위 스크리닝 시점 재시도](stock/algorithm/0006-universe-rank-retry-at-screening.md) | 봇 로그 분석 — 08:30 rank 매일 0건, 4거래일 연속 Selected: 0 |
| 2026-07-24 | common/security | [0005 주식 봇 제어 API 관리자 전용](common/security/0005-admin-only-stock-bot-control-api.md) | 로직 리뷰 P0-1 — 무인증 봇 제어 노출 (critical) |
| 2026-07-24 | stock/modes | [0002 PAPER 기본 모드](stock/modes/0002-paper-default-mode.md) | 로직 리뷰 P0-2 — 미검증 전략 + LIVE 기본값 |
| 2026-07-24 | stock/infrastructure | [0005 비멱등 주문 무재시도](stock/infrastructure/0005-non-idempotent-order-no-retry.md) | 로직 리뷰 P0-4 — 응답 유실 시 중복 시장가 주문 |
| 2026-07-24 | stock/algorithm | [0007 청산 구조 재보정 (풀백저가 손절·고정 TP3·트레일링)](stock/algorithm/0007-exit-structure-recalibration.md) | 로직 리뷰 P1-2/3/4 — 손익분기 승률 83% R:R 역전 |
| 2026-07-24 | stock/infrastructure | [0006 주문 선영속화 + 실체결 backfill + 고아 체결 스윕](stock/infrastructure/0006-order-pre-persistence-and-fill-backfill.md) | 로직 리뷰 P1-1 — 픽션 체결가·무보호 포지션 |
| 2026-07-24 | stock/modes | [0003 보호 전용 복구 + 최종청산 재시도·알림](stock/modes/0003-protection-only-recovery-on-restart.md) | 로직 리뷰 P1-5/6 — 재시작 시 보호 상실·청산 원샷 |
| 2026-07-24 | stock/algorithm | [0008 선정 규칙 강화 · 비용 모델 정정 · 거래정지 가드](stock/algorithm/0008-screening-selection-and-cost-model.md) | 로직 리뷰 P2-1/2/3 — 강제 선정·점수 왜곡·세율 오차·VI 무방비 |
| 2026-07-24 | stock/observability | [0002 일일 실적 요약 리포트](stock/observability/0002-daily-performance-report.md) | 로직 리뷰 P2-5 — PAPER 실측 데이터원 |
| 2026-07-25 | stock/algorithm | [0009 진입 풀백 하한·트레일링 비용 정합](stock/algorithm/0009-entry-floor-and-trailing-cost-alignment.md) | 수익성 검사 — 얕은 풀백 익절 불가·트레일링 본전 퇴화 |
| 2026-07-25 | trading/modes | [0002 PAPER 기본 모드 전환](trading/modes/0002-paper-default-mode.md) | 수익성 검사 + 운영 감사 P1-8 — fail-dangerous 기본값 |
| 2026-07-27 | stock/infrastructure | [0007 체결강도 소스 inquire-ccnl 전환](stock/infrastructure/0007-trade-strength-source-inquire-ccnl.md) | 운영 로그 — cttr 필드 부재로 스크리닝 전멸·진입검증 상시 FAIL |
| 2026-07-27 | trading/infrastructure | [0004 Reactor Netty 커넥션 풀 idle 폐기](trading/infrastructure/0004-reactor-netty-connection-pool-policy.md) | 운영 로그 — stale 커넥션 PrematureCloseException 반복 |
| 2026-07-27 | trading/risk | [0005 현재가 조회 실패 시 진입 가드 차단](trading/risk/0005-fail-safe-entry-guard-on-price-unavailable.md) | 운영 로그 — 조회 실패 시 가드 우회 매수(fail-open) |
| 2026-07-30 | common/seo | [0008 BreadcrumbList 2단계 + 전 항목 item](common/seo/0008-breadcrumb-item-on-every-listitem.md) | GSC "'item' 입력란 누락" — 3단계 중간 크럼브 URL 부재로 6개 URL 리치 결과 제외 |
| 2026-08-03 | stock/algorithm | [0010 유니버스 열화 판정 = top-N 미달](stock/algorithm/0010-universe-degradation-threshold.md) | 운영 로그 — rank 1건 응답이 정적 안전망·09:20 재시도를 동시에 무력화, 하루치 유니버스 1종목 |
| 2026-08-06 | trading/infrastructure | [0005 캔들 보관 90일 + 설정화](trading/infrastructure/0005-candle-retention-for-analysis.md) | 감사 P2 판단 유보 — 7일 하드코딩이 지표 재계산·파라미터 리플레이를 구조적으로 봉쇄 |
| 2026-08-06 | trading/observability | [0001 신호 품질 분석 온-리드 집계 + 온디맨드 페이지](trading/observability/0001-signal-quality-analytics-page.md) | 감사 P2-1·출구 R:R 이 "백테스트 없는 prior" 로 미해결 — 이미 쌓인 신호를 읽을 수단 부재 |
| 2026-08-06 | trading/observability | [0002 결정 입력 영속화 (signal_id·ATR·거래량·주문비중)](trading/observability/0002-decision-input-persistence.md) | 체결↔신호 조인 키 부재 + `executed` 죽은 컬럼 + ATR·적용 비중 계산 후 폐기 |
| 2026-08-06 | trading/observability | [0003 리스크 청산 틱에도 신호 기록](trading/observability/0003-signal-series-continuity-on-risk-exit.md) | 조기 return 으로 손절·익절 발동 분의 지표 상태가 1분 시계열에서 체계적으로 결측 |
| 2026-08-08 | trading/risk | [0006 캔들 동기화 실패는 리스크 체크를 게이팅하지 않는다](trading/risk/0006-candle-sync-failure-does-not-gate-risk-check.md) | observability/0003 후속 ② — 캔들 수집 한 줄이 무방비라 조회 실패가 그 틱의 손절·익절을 통째로 스킵 |
| 2026-08-13 | datedate/domain | [0007 랜덤 owner ID 미사용 보장 + 공간 1000배](datedate/domain/0007-collision-free-random-owner-id.md) | 14,400 조합·중복 무검사 — 누적 141건이면 충돌 확률 50%, 충돌 시 남의 페이지 착지·선점 |
| 2026-08-17 | common/seo | [0010 홈 adsEnabled(false) + CLS 진단 기록](common/seo/0010-home-ads-script-off-and-cls-diagnosis.md) | GSC 데스크톱 CLS 0.15 — 진단 결과 그룹핑 아티팩트(홈 URL CrUX 0.00), 홈 광고 스크립트 게이트만 정책과 불일치 |
| 2026-08-17 | trading/modes | [0003 재시작 시 보호 전용 자동 재개](trading/modes/0003-protection-only-recovery-on-restart.md) | CI/CD 설계 — 재시작 후 수동 start 전까지 손절 보호 공백(P1-3)이 "배포마다 일어나는 일"이 됨 |
| 2026-08-17 | common/security | [0006 actuator health permitAll + denyAll + h2-console 기본 비활성](common/security/0006-actuator-health-and-h2-console-lockdown.md) | 배포 헬스 게이트 필요 + `/*/*/*` permitAll 이 3세그먼트 actuator 를 이미 공개 + 운영 무인증 SQL 콘솔 노출 |
| 2026-08-17 | common/infrastructure | [0001 GHCR + compose 재시작 배포 파이프라인](common/infrastructure/0001-container-restart-deploy-pipeline.md) | 서버 수동 빌드·272MB stdout 로그·롤백 수단 부재 — blue-green 은 H2 배타락·스케줄러 이중실행·RAM 으로 불가 판정 |
| 2026-08-17 | common/infrastructure | [0002 nginx compose 편입 + certbot webroot + 503 유지보수](common/infrastructure/0002-nginx-in-compose-and-certbot-webroot.md) | nginx 설정 서버 유일본 + 배포 중 502 노출(SEO) + 컨테이너화 시 certbot nginx 플러그인 파손 |
| 2026-08-18 | datedate/domain | [0008 미지 콘텐츠 슬러그는 HTTP 404](datedate/domain/0008-unknown-content-slug-404.md) | AdSense 3차 통지 진단 — 미지 use-case 슬러그 302→홈이 소프트 404 신호 (owner 404 와 비대칭) |
| 2026-08-23 | common/seo | [0011 /guides 에디토리얼 허브 — 기사별 전용 템플릿 + 날짜 SSOT](common/seo/0011-guides-editorial-hub.md) | 3차 통지의 editorial 판정 — 검색의도형 장문 카테고리 부재 + use-case 의 "복제 템플릿" 신호 회피 필요 |
| 2026-08-31 | stock/infrastructure | [0008 종목명 소스 search-stock-info](stock/infrastructure/0008-stock-name-source-search-stock-info.md) | 09:20 메일·대시보드 종목명 칸에 종목코드 인쇄 — 스크리닝 TR 3종에 종목명 필드 부재, 최초 커밋부터 placeholder |
| 2026-09-10 | common/infrastructure | [0003 이미지 발행을 deploy 릴리스 브랜치로 분리](common/infrastructure/0003-image-publish-on-deploy-branch.md) | 발행 브랜치 = 개발 브랜치라 :latest 가 개발 tip 을 따라감 — 서버 반영은 0001 의 수동 버튼 유지 |
| 2026-09-24 | datedate/domain | [0009 시간 투표 — 날짜+시간대 후보, 선택된 날 서버 강제](datedate/domain/0009-time-slot-vote.md) | 날짜는 모이지만 "몇 시" 결정 수단 부재 — 장소·메뉴와 같은 양식의 시간 투표 요청 |
| 2026-09-24 | common/seo | [0012 BreadcrumbList 허브 계층 복원 (3단계 + 가시 breadcrumb)](common/seo/0012-breadcrumb-hub-hierarchy.md) | 0008 의 2단계 제약 전제(허브 부재) 해소 + 점검에서 허브 고아(유입 링크 0) 실측 — 0008 의 2단계 고정 부분 대체 |
| 2026-09-26 | common/seo | [0013 퍼블리셔 신원 — 연락처 이메일 공개 + Organization sameAs(운영자 GitHub)](common/seo/0013-publisher-identity-contact-and-sameas.md) | AdSense 3차 통지 후 게시자 신원 신호 보강 — 08-17 진단의 'sameAs 보류' 를 실존 계정 한정으로 대체 |
| 2026-09-26 | common/seo | [0014 SERP 제목 예산 — ko 35 / en 60 가드 + 기사 metaTitle 분리](common/seo/0014-serp-title-budget-and-meta-title.md) | 제목 기준 부재 — 기사 8편 추가로 예산 초과 ko 12·en 12건, 기사 title 은 h1·headline 과 공유 |
| 2026-09-27 | datedate/frontend | [0004 사이트 크롬 단일 fragment — 오버레이 홈 한정 + 푸터 재설계](datedate/frontend/0004-single-site-chrome.md) | 헤더·푸터 두 벌 편차 — 고정 헤더 밑 브레드크럼 겹침(17페이지 확산)·sticky 불능·푸터 칼럼 불균형 |
| 2026-10-10 | datedate/domain | [0010 참여자 한도 10명 + 한도 값 서버 전달(maxParticipants)](datedate/domain/0010-participant-cap-10.md) | 사용자 결정 8 → 10 — 템플릿·미니앱·문구에 복제된 8 이 테스트에 안 잡힘 |
| 2026-10-10 | datedate/ux | [0004 참여자 색 10색 — 갈색·청록 덧붙이기](datedate/ux/0004-ten-color-participant-palette.md) | 한도 10 → 9·10번째가 1·2번째 색과 중복 — ux/0001 의 8색 spec 대체 |
| 2026-10-11 | datedate/domain | [0011 일정 설명 — 링크 공개 편집, 링크 판별은 서버 한 곳](datedate/domain/0011-schedule-description.md) | use-case 문구 25곳이 없는 "페이지 설명" 을 안내 — 사용자가 필드 신설을 택함 |
| 2026-10-13 | datedate/domain | [0012 인기 순위 정렬 — 표수 우선, 동점은 최근 등록](datedate/domain/0012-popularity-order-votes-first.md) | AdSense 4번째 통지 진단 — 홈 인기 메뉴가 4표 > 2표 > 7표 (표시는 표수, 정렬은 표수+최근 보너스) |
| 2026-10-14 | common/seo | [0015 운영자 GitHub 링크를 About 화면에 노출](common/seo/0015-operator-github-link-on-about.md) | AdSense 4번째 통지 — 사람 리뷰어가 볼 신원 신호 부재 (0013 의 UI 비노출 대체) |
| 2026-10-14 | datedate/domain | [0013 모임 데이터 리포트 — 렌더 시 집계·표본 하한·집계만 공개](datedate/domain/0013-meetup-data-report.md) | AdSense 4번째 통지 — 사이트만 가진 실사용 데이터가 인기 장소·메뉴 표뿐 |
| 2026-10-17 | common/infrastructure | [0004 릴리스는 main → deploy PR 머지](common/infrastructure/0004-release-via-pr-merge.md) | 0003 의 fast-forward 절차와 실제 PR 머지 관행 불일치 — deploy 에만 있는 머지 커밋(PR #22) 이후 FF 불가. 0003 의 릴리스 절차 한 줄 부분 대체 |
| 2026-10-21 | datedate/ux | [0005 색 토큰 WCAG AA 대비 — 강조 #1f6fa8 / 위험 #c0392b / 다른 달 날짜 --text-light](datedate/ux/0005-wcag-aa-color-tokens.md) | 모바일 점검 — 강조색 흰 배경 3.15·#f5f5f5 2.89, 삭제 흰 글자 3.82, 다른 달 날짜 2.70 |
| 2026-10-21 | datedate/ux | [0006 일정 페이지 액션 위계 + 모바일 저장 줄 하단 고정 + 대시보드 삭제 약화](datedate/ux/0006-schedule-action-hierarchy-sticky-save.md) | 모든 보조 액션이 같은 테두리 버튼이라 저장이 묻힘, 삭제(빨강 채움)가 보기보다 강함 |
| 2026-10-22 | stock/modes | [0004 PAPER 가상 예수금 원장 + 체결 현실화(슬리피지·KRX 호가단위)](stock/modes/0004-paper-cash-ledger.md) | 운영 데이터 진단 P0 — 51거래일 PAPER 0체결: 사이징이 실계좌 예수금(0원)을 읽어 수량 0. 0001 의 PAPER 사이징 항목 부분 대체 |
| 2026-10-22 | stock/infrastructure | [0009 진입(주문 단계) 실패 상태·사유 + 재시도 간격·상한](stock/infrastructure/0009-entry-failure-state-and-reason.md) | 운영 데이터 진단 P1 — 실패 종목이 ENTRY_READY 에 남아 5초마다 API 3회 반복, 사유는 로그뿐 |
| 2026-10-22 | stock/observability | [0003 영속 시각·수치 복원 + 체결·포지션 mode 컬럼](stock/observability/0003-signal-restore-and-mode.md) | 운영 데이터 진단 P1 — /api/stock/signals·events 가 요청 시각·null, CANCELLED 가 PENDING 으로 복원, PAPER/LIVE 구분 컬럼 부재 |
| 2026-10-22 | trading/observability | [0004 mode·진입 출처(entrySource)·MFE/MAE](trading/observability/0004-mode-entry-source-excursion.md) | 운영 데이터 진단 P1 — PAPER- 44건이 LIVE 손익에 합산, 리밸런싱 진입을 시각 매칭으로 추정, 보유 중 최저가 부재 |
| 2026-10-22 | trading/risk | [0007 일봉 레짐 → 신호 매수 필터(기본 OFF) + 리밸런싱 기본 OFF·구멍 3개 봉인](trading/risk/0007-daily-regime-filter-and-rebalance-guards.md) | 운영 데이터 진단 P1 — 1분봉 MA60 레짐이 목표를 매번 뒤집고 6/5 이후 리밸런싱이 손절 루프(17건 -4,407원). risk/0002 매도 가드 부분 정련 |
| 2026-10-22 | trading/strategy | [0011 출구 틱 하한(기본 ON) + 손절 방식·시간청산 모드 설정화(기본 = 현행)](trading/strategy/0011-tick-aware-exits-and-time-exit-modes.md) | 운영 데이터 진단 P1 — ADA 290원에서 트레일링 0.8% = 2.4틱·손절 1.5% = 4.4틱(호가 노이즈), 시간청산 74건이 이익을 6시간에 +0.6% 로 끊음 |
| 2026-10-22 | trading/observability | [0005 오프라인 리플레이 하네스 — DB 사본 + 공개 캔들, 보정 게이트 통과 시에만 대안 비교](trading/observability/0005-offline-replay-harness.md) | 운영 데이터 진단 P1 — BACKTEST 모드가 PAPER 와 같아 작업 4·5 값을 정할 수단이 없었다 |
| 2026-10-23 | stock/algorithm | [0011 상품 유형(STOCK/ETF/ETN) 저장 + 일일 리포트 분해 — ETF·ETN 제외는 보류](stock/algorithm/0011-product-type-and-deferred-etf-etn-exclusion.md) | 운영 데이터 진단 P1→보류 — 제외 초안과 반대 데이터(ETF·ETN n=16 +0.75% vs 개별주 -0.64%), 판단 근거·PAPER 호가 유형 부재 |
| 2026-10-23 | stock/modes | [0005 재시작 후 자동 시작 옵션(기본 OFF) + 코인 서킷브레이커 연속손실 복원](stock/modes/0005-auto-start-on-boot.md) | 운영 데이터 진단 P1 — 10/20 재시작 뒤 주식 봇 STOPPED(포지션 0건이면 자동 재개 안 함), 재시작이 연속손실 카운터를 0 으로 |
| 2026-11-23 | common/security | [0007 주식 봇 대시보드·조회 API 전면 관리자 전용](common/security/0007-admin-only-stock-dashboard-and-read-api.md) | 보안 1순위(0005 후속 P1 해소) + AdSense 주제 일관성 — `/stock`·`/api/stock/**` 무인증 손익·포지션 노출 차단, bare `/stock`·`/trading` robots 차단 |
| 2026-11-23 | datedate/domain | [0014 인기 순위 다중 일정(≥2)·외부 UGC URL 비노출·영문 로케일 분리](datedate/domain/0014-popularity-multi-schedule-and-ugc-hygiene.md) | AdSense 라이브 실측 — 단일 일정 사적 장소(`베니네집`)·오타(`고기?`)·외부 `naver.me` 링크 노출 및 영문 페이지 한글 UGC 혼재 |
| 2026-11-27 | common/seo | [0016 콘텐츠·도구 페이지 영문(?lang=en) 색인 제외](common/seo/0016-ko-only-indexing-for-content-pages.md) | GSC·GA4 90일 기준선 — 미색인 10/12건이 `?lang=en` 이고 한국 유입이 97% — 코어 6페이지만 양방향 유지, 나머지 KO 단독 색인 |
| 2026-11-27 | common/seo | [0017 /guides 12편→5편 301 통합·개편](common/seo/0017-guides-consolidation-and-301-redirects.md) | AdSense 저가치 콘텐츠 대응 — 일반론 7편을 대표 문서로 301 통합, 정선 5편을 DateDate 실측 데이터·WebP 스크린샷 기반으로 개편 |
| 2026-11-27 | datedate/domain | [0015 날짜 계산기 2025~2027 한국 관공서 공휴일 SSOT · D-Day · SERP](datedate/domain/0015-korean-public-holidays-date-diff-ssot.md) | GSC 90일 `/tools/date-diff` 1,353노출 0클릭 — 평일 48일 공휴일 SSOT(2026-12-27 노동절 반영, `stock` KRX 휴장과 분리)·D-Day 배지·프리셋·SERP 제목 강화 |
| 2026-11-27 | datedate/ux | [0007 활용 사례 읽기 전용 예시 달력 + 도구→콘텐츠 맥락 링크](datedate/ux/0007-use-case-sample-calendar-and-tool-context-links.md) | GA4 90일 도구 화면 82.9% 체류·활용 사례 텍스트 단일화 — 서버 렌더 읽기 전용 예시 달력(DB/쓰기 0건) 및 하단 맥락 링크 연결 |
| 2026-12-19 | datedate/ux | [0008 일정 화면 카톡 공유·응답 현황·결과 보내기·만들기 유도](datedate/ux/0008-schedule-kakao-share-summary-and-create-prompt.md) | 일정당 참여자 2.8명 — 카톡 공유 버튼(SDK·SRI, 키 없으면 복사만) + OG 브랜드·설명 + 응답 현황 한 줄 + 저장 직후 만들기 유도 |
| 2026-12-20 | datedate/ux | [0009 투표 후 만들기 카드 → 홈 시작 폼 + entry_point](datedate/ux/0009-post-vote-create-cta-to-home-start-form.md) | 카드가 연 모달이 주최자 ID 로 일정을 만들고 CTA 클릭→생성 귀속 수단 없음 — 홈 시작 폼으로 보내고 schedule_created 에 entry_point |
| 2026-12-20 | datedate/domain | [0016 모임 데이터 — 합의 블록 추가·평평한 요일 분포는 한 문장](datedate/domain/0016-meetup-report-consensus-and-flat-weekday.md) | 라이브 요일 비율 일~토 14~15% — 막대에 정보 없음, 일정 단위 '모두 되는 날' 비율로 보강 |
| 2026-12-24 | datedate/domain | [0017 참여자 이름 수정·삭제와 투표 항목 삭제 — 편집 모드·이름 기반 표 동기화](datedate/domain/0017-edit-mode-rename-delete.md) | 오타·잘못 만든 항목을 화면에서 못 고침 — 평소엔 "편집" 글자만, 이름 변경·참여자 삭제 시 표도 함께 처리 |
| 2026-12-25 | datedate/domain | [0018 일정 삭제 30일 보관·되돌리기](datedate/domain/0018-schedule-soft-delete-30-days.md) | 로그인 없이 누구나 누르는 삭제가 바로 영구 삭제 — `owner` 를 비우는 소프트 삭제로 같은 달 재생성을 허용하고, 30일 안에 대시보드에서 되돌리기, 이후 스케줄러가 영구 삭제 |
| 2026-12-20 | common/seo | [0023 도구 3종 계산 예시·FAQ 보강·FAQPage](common/seo/0023-tool-worked-examples-and-faqpage.md) | 유입 1위 도구 페이지 본문이 가이드의 절반·FAQPage 없음 — 고정값 예시(버튼으로 계산기 입력)·FAQ 2문항씩·화면 키 공유 FAQPage |
| 2026-11-30 | common/analytics | [0001 GA4 BigQuery export 샌드박스 유지 — 59일 만료 + 주간 요약 마트](common/analytics/0001-ga4-bigquery-sandbox-pipeline.md) | 무료 체험 종료 후 08-08 부터 GA4 적재 1,554건 `billingNotEnabled` 실패(샌드박스 60일 미만 만료 요구) — 무료 플랜 유지 조건에서 복구 |
| 2026-11-30 | common/analytics | [0002 도메인 DB 집계 스냅샷만 REST 로 직접 적재](common/analytics/0002-domain-snapshot-export-without-pii.md) | GCS 경로는 결제 필요·원본 미러링은 이름·자유 텍스트 유출 — 일정 단위 숫자만, java-jwt 서명 토큰으로 새 의존성 없이 |
| 2026-11-30 | common/analytics | [0003 GTM {{Page URL}} 이벤트 태그 삭제 + 업무 이벤트 13종 매핑](common/analytics/0003-gtm-business-event-mapping.md) | 이벤트 이름 2,265종(URL)·전체의 30% 쓰레기, 코드의 dataLayer 이벤트는 GA4 도착 0건 |
| 2026-11-30 | common/i18n | [0004 HTML 페이지 `Accept-Language` 자동 전환 중단(`/api/**` 한정 유지)](common/i18n/0004-cookie-only-locale-for-html-pages.md) | AdSense 재심사 전 감사 — `Accept-Language: en-US` 로 베어 한국어 canonical URL 접속 시 `noindex`·`?lang=en` canonical 반환 결함 해소, `Vary: Cookie` 축소 (0001 부분 대체) |
| 2026-11-30 | common/seo | [0018 AdSense 소유권 메타 분리 · `/runners` robots 차단 · 홈 `/guides`·`/use-cases` 연결](common/seo/0018-adsense-meta-runners-disallow-and-home-guide-links.md) | AdSense 재심사 전 감사 — `adsbygoogle.js` 미로드 유지하며 `google-adsense-account` 메타 추가, 비관련 `/runners` 크롤 차단(0005 정련), 홈 본문에서 정선 가이드·활용 사례 허브 연결 |
| 2026-12-02 | common/security | [0008 미지 공개 경로(GET/HEAD) 404 응답 및 비읽기 요청 fail-closed 유지](common/security/0008-public-get-404-for-unknown-paths.md) | 전수 원점 감사 — 미지 2·4+세그먼트 GET 경로가 `/login` 302 로 새던 문제 해소, `/me/**` 명시 및 비읽기 메서드 `authenticated()` 유지 |
| 2026-12-02 | common/infrastructure | [0005 운영 기본값 Thymeleaf 캐시 ON · Hibernate SQL/디버그 로그 OFF 전환](common/infrastructure/0005-production-safe-thymeleaf-cache-and-sql-logging.md) | 전수 원점 감사 — 운영 `application.yaml` 의 개발용 `thymeleaf.cache=false`·`show-sql=true`·`DEBUG` 로 인한 TTFB·I/O 저하 해소(환경변수 오버라이드) |
| 2026-12-13 | common/seo | [0019 전용 `/contact` 페이지 신설 · 브랜드 이메일 통일(`contact@datedate.site`) · `adsense.client` 플레이스홀더](common/seo/0019-contact-page-brand-email-and-adsense-client-placeholder.md) | AdSense 5차 재심사 준비 — 익명 401 Google Forms 링크·타서비스 이메일 제거, 신뢰 4종 페이지 완성, 승인 후 무배포 활성화를 위한 `ADSENSE_CLIENT` 플레이스홀더 복원 |
| 2026-12-13 | common/seo | [0020 `/tools` 모임 유틸리티 4종 허브 확장 · 공개 페이지 UI/용어 통일 · 신규 가이드 주간 순차 발행 분리](common/seo/0020-tools-suite-and-staged-guide-rollout.md) | AdSense 5차 재심사 준비 — 도구 축 확장(`/tools` 허브 + 공휴일·디데이·더치페이 3종) + 전 페이지 브레드크럼·CTA·용어 통일 + 1주차 황금연휴 가이드 1편 반영·잔여 4편 주간 순차 발행(`docs/seo/drafts/`) 분리로 H2 대량 게시 회피 |
| 2026-12-19 | common/seo | [0021 러너 크루·주식/트레이딩 관리 영역 서브도메인 분리](common/seo/0021-runners-and-admin-subdomain-split.md) | AdSense 5차 재심사 준비 — `/runners` 301→`runners.`, `/stock`·`/trading` 메인 404·`admin.` 이동, 서브도메인 noindex·robots 전체 차단 (0018 §2 대체) |
| 2026-12-19 | common/seo | [0022 업데이트 소식 페이지와 가이드 FAQPage](common/seo/0022-updates-page-and-guide-faqpage.md) | `/updates` 변경 이력(ReleaseNotes SSOT, KO 단독 색인·광고 OFF) + 가이드 FAQ 3문항 FAQPage JSON-LD |
| 2026-12-13 | stock/algorithm | [0012 눌림 기준 고점은 장중 최고가(거래소 당일고가)를 따라간다](stock/algorithm/0012-pullback-high-tracks-intraday-high.md) | PAPER 실측 22건(승률 13.6%, TP 0건) — 기준 고점이 09:20 첫 틱 가격으로 고정돼 당일고가 대비 5~11% 밀린 종목을 1.5% 눌림으로 오인 |
| 2026-12-13 | stock/observability | [0004 포지션 보유 중 가격 경로(MFE/MAE) 기록](stock/observability/0004-position-price-excursion.md) | 손절·익절 폭 재보정 데이터원 부재 — 캔들 미저장, 손절 17건 중 7건이 10분 내 |
| 2026-12-13 | stock/algorithm | [0013 눌림 지속시간을 진입 필수 조건으로](stock/algorithm/0013-pullback-duration-required.md) | 통과 253건 중 64% 가 3분 미만 눌림 — PAPER 해당 12건 0승 12패 |
| 2026-12-24 | stock/algorithm | [0014 반등 확인 0.2%→0.5% + 초저가(500원 미만) 배제](stock/algorithm/0014-bounce-confirmation-and-min-price.md) | 12/14~24 PAPER 32건 — 손절 16건 중 14건 MFE < +0.5%(진입 직후 하락), 107원 ETF 1틱=0.9% |
| 2026-12-24 | stock/algorithm | [0015 일일 손절 한도 + ETF·ETN 거래세 면제 반영](stock/algorithm/0015-daily-stop-limit-and-etf-tax-exemption.md) | 손절이 특정일에 몰림(12/17·12/24 SSS 동시 진입) + ETF 매도에 주식 거래세 0.2% 를 매기던 비용 모델 |
| 2026-12-25 | stock/observability | [0005 분봉 수집(장부 방식 중복 방지)·판정 로직 순수 함수 분리·분봉 리플레이](stock/observability/0005-minute-bar-collection-and-replay.md) | PAPER 54건 누적 적자 — 새 진입·출구 규칙을 실거래 전에 비교할 가격 경로 부재(STOCK_CANDLES 0건), KIS 과거 1분봉 1년 백필 가능 |
| 2026-12-25 | trading/strategy | [0012 BTC 일봉 추세 전략으로 전환(1분봉 신호 매매 중단)](trading/strategy/0012-btc-daily-trend.md) | 662건 -101,959원 — 1분봉 신호가 ADA·BTC 모두 무작위 매수와 구별되지 않음, 이동평균 5개 분할 추세 추종을 PAPER 로 검증 |
| 2026-12-27 | stock/observability | [0006 트레이딩 화면 판단 카드 — 한국 시각 통일·현행 규칙 성과·추세 판정표·정지/재시작 알림](stock/observability/0006-trading-screens-decision-cards.md) | 화면 점검 — 시각 9시간 어긋남, 코인 PAPER 중 LIVE 숫자, 옛 전략 카드, 보호 모드 무알림, 규칙 변경 전후가 섞인 성과 |

---

## 도메인별 폴더 구조

- [common/seo/](common/seo/) — 20 ADRs
- [common/i18n/](common/i18n/) — 4 ADRs
- [common/error-handling/](common/error-handling/) — 1 ADR
- [common/security/](common/security/) — 8 ADRs
- [common/infrastructure/](common/infrastructure/) — 5 ADRs
- [common/analytics/](common/analytics/) — 3 ADRs
- [datedate/domain/](datedate/domain/) — 17 ADRs
- [datedate/frontend/](datedate/frontend/) — 4 ADRs
- [datedate/ux/](datedate/ux/) — 9 ADRs
- [runner/](runner/) — 2 ADRs
- [trading/strategy/](trading/strategy/) — 12 ADRs
- [trading/modes/](trading/modes/) — 3 ADRs
- [trading/risk/](trading/risk/) — 7 ADRs
- [trading/infrastructure/](trading/infrastructure/) — 5 ADRs
- [trading/observability/](trading/observability/) — 5 ADRs
- [stock/algorithm/](stock/algorithm/) — 11 ADRs
- [stock/infrastructure/](stock/infrastructure/) — 9 ADRs
- [stock/modes/](stock/modes/) — 5 ADRs
- [stock/observability/](stock/observability/) — 6 ADRs

---

## 작성 규칙

- ADR 번호는 폴더별 0001 부터. 충돌 방지를 위해 도메인 간 번호 공유하지 않음.
- 결정 1개 = ADR 1개. 묶지 않음.
- 한국어 우선. 식별자/메서드명/파일명/이벤트명은 영문 그대로.
- 본문은 자체완결: 외부 docs 를 보지 않아도 결정 의도가 이해되도록 작성.
- 추가 맥락이 필요한 독자를 위해 References 에 cross-link.
- 비결정성 변경(typo, 미세 CSS, dep 버전 업)은 ADR 화하지 않음.

새 ADR 추가 시 위 두 뷰 모두에 한 줄씩 추가할 것.
