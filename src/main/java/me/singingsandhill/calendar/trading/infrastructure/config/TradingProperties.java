package me.singingsandhill.calendar.trading.infrastructure.config;

import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@ConfigurationProperties(prefix = "trading")
public class TradingProperties {

    private static final Logger log = LoggerFactory.getLogger(TradingProperties.class);

    private Bithumb bithumb = new Bithumb();
    private Bot bot = new Bot();
    private Indicators indicators = new Indicators();
    private Thresholds thresholds = new Thresholds();
    private Risk risk = new Risk();
    private Rebalancing rebalancing = new Rebalancing();
    private Regime regime = new Regime();
    private Trend trend = new Trend();

    @PostConstruct
    public void validateConfiguration() {
        // 리밸런싱 설정 검증
        if (rebalancing.getBullRatio() < 0 || rebalancing.getBullRatio() > 1.0) {
            throw new IllegalStateException("Invalid bullRatio: must be between 0 and 1.0");
        }
        if (rebalancing.getBearRatio() < 0 || rebalancing.getBearRatio() > 1.0) {
            throw new IllegalStateException("Invalid bearRatio: must be between 0 and 1.0");
        }
        if (rebalancing.getDefaultRatio() < 0 || rebalancing.getDefaultRatio() > 1.0) {
            throw new IllegalStateException("Invalid defaultRatio: must be between 0 and 1.0");
        }
        if (rebalancing.getDeviationTrigger() <= 0) {
            log.warn("deviationTrigger is {} - rebalancing may trigger too frequently",
                    rebalancing.getDeviationTrigger());
        }
        if (rebalancing.getCooldownMinutes() < 0) {
            throw new IllegalStateException("Invalid cooldownMinutes: must be non-negative");
        }
        if (rebalancing.getMinOrderAmount() < 0) {
            throw new IllegalStateException("Invalid minOrderAmount: must be non-negative");
        }
        if (rebalancing.getSlippageBuffer() < 0 || rebalancing.getSlippageBuffer() > 0.1) {
            log.warn("slippageBuffer {} is outside recommended range (0-0.1)",
                    rebalancing.getSlippageBuffer());
        }
        if (trend.getMaDays() == null || trend.getMaDays().isEmpty()
                || trend.getMaDays().stream().anyMatch(d -> d == null || d < 2 || d > 199)) {
            throw new IllegalStateException("Invalid trend.maDays: each must be between 2 and 199");
        }
        if (trend.getMaxExposure() <= 0 || trend.getMaxExposure() > 1.0) {
            throw new IllegalStateException("Invalid trend.maxExposure: must be in (0, 1.0]");
        }
        log.info("TradingProperties validated successfully");
    }

    public static class Bithumb {
        private String baseUrl = "https://api.bithumb.com";
        private String accessKey;
        private String secretKey;
        // P0-2: 주문에 client_order_id(멱등키)를 부여하고 null 응답 시 재조회로 정합화. v1 POST /v1/orders
        // 의 client_order_id 지원이 문서상 불확실하므로 기본 OFF — 소액 라이브 검증(또는 v2 생성 마이그레이션)
        // 후 활성화. 근거: docs/audit/coin-trading-operational-review-2026-07-06.md P0-2.
        private boolean clientOrderIdEnabled = false;

        // Phase 1: 주문 생성/취소 API 버전. 기본 V1(기존 동작). V2 는 client_order_id·time_in_force 확정 지원.
        // enum 타입이라 잘못된 값은 기동 시 바인딩 실패로 fail-fast (§8-F).
        // 근거: docs/trading-bithumb-v2-migration-plan.md
        private OrderApiVersion orderApiVersion = OrderApiVersion.V1;

        /** 주문 생성/취소에 사용할 Bithumb API 버전. */
        public enum OrderApiVersion { V1, V2 }

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public String getAccessKey() { return accessKey; }
        public void setAccessKey(String accessKey) { this.accessKey = accessKey; }
        public String getSecretKey() { return secretKey; }
        public void setSecretKey(String secretKey) { this.secretKey = secretKey; }
        public boolean isClientOrderIdEnabled() { return clientOrderIdEnabled; }
        public void setClientOrderIdEnabled(boolean clientOrderIdEnabled) { this.clientOrderIdEnabled = clientOrderIdEnabled; }
        public OrderApiVersion getOrderApiVersion() { return orderApiVersion; }
        public void setOrderApiVersion(OrderApiVersion orderApiVersion) {
            this.orderApiVersion = orderApiVersion != null ? orderApiVersion : OrderApiVersion.V1;
        }
    }

    public static class Bot {
        private boolean enabled = false;
        private String market = "KRW-ADA";  // P2-14: 오타(wslKRW-ADA) 정정. yaml 이 항상 override.
        private int maxPositions = 2;
        private double orderRatio = 0.25;
        private double orderRatioMin = 0.15;  // 변동성 높을 때 최소 비율
        private double orderRatioMax = 0.35;  // 변동성 낮을 때 최대 비율
        private long signalCooldownMinutes = 30;  // 매매 간 최소 간격 (휩소 방지, P2-9: yaml 운영값과 정합)
        private long minHoldingMinutes = 30;      // 포지션 최소 보유 시간 (P2-9: yaml 운영값과 정합)
        private long maxHoldMinutes = 360;        // P2-8: 정체 포지션 최대 보유(분). 초과+손익분기 이상이면 청산. 0=비활성
        private double maxCoinExposurePct = 0.8;  // P2-12: 코인 노출 상한(총자본 대비). 초과 시 신규 매수 스킵. 0=비활성
        private boolean blockAveragingDown = true;// P2-10: 손실 포지션 보유 중 추가 매수 차단(물타기 방지)
        private Mode mode = Mode.PAPER;            // 운영 모드. LIVE 는 TRADING_BOT_MODE=LIVE 명시적 opt-in (ADR modes/0002)
        private int candleRetentionDays = 90;      // 캔들 보관 일수. 신호 품질 분석의 지표 재계산 지평 (ADR infrastructure/0005)
        /** maxHold 를 넘긴 이익 포지션 처리 — 기본 BREAKEVEN_CLOSE(현행). 값은 리플레이(작업 6-A)로 정한다 (ADR strategy/0011). */
        private TimeExitMode timeExitMode = TimeExitMode.BREAKEVEN_CLOSE;
        /** 손실 포지션 시간청산 — maxHold 를 넘기고 손익률 ≥ 이 값(음수 비율, 예 -0.005)이면 청산. null(기본) = 비활성. */
        private Double timeExitLossThreshold;
        /** 재시작 후 자동 시작 (ADR stock/modes/0005) — 기본 false. 오픈 포지션이 있으면 보호 전용 복구(modes/0003)가 우선. */
        private boolean autoStart = false;
        /** 매매 전략 — Java 기본은 기존 1분봉 신호, 운영 yaml 은 DAILY_TREND (ADR trading/strategy/0012). */
        private Strategy strategy = Strategy.MINUTE_SIGNAL;
        /** PAPER 체결가를 현재가보다 불리하게 잡는 비율. null 이면 risk.slippage-buffer. */
        private Double paperSlippage;

        /** MINUTE_SIGNAL: 1분봉 8지표 신호 / DAILY_TREND: 일봉 이동평균 추세 ({@code trading.trend.*}). */
        public enum Strategy { MINUTE_SIGNAL, DAILY_TREND }

        /**
         * 봇 운영 모드.
         * - PAPER: 실주문 없이 현재가 기반 인메모리 체결 시뮬레이션 (기본값 — LIVE 는 명시적 opt-in)
         * - LIVE: 실제 Bithumb 주문 전송 (TRADING_BOT_MODE=LIVE 로만 활성화, ADR trading/modes/0002)
         * - BACKTEST: 저장된 캔들 리플레이용 (현재 PAPER 와 동일하게 실주문만 차단 — 리플레이 미구현)
         */
        public enum Mode { LIVE, PAPER, BACKTEST }

        /**
         * maxHold 를 넘긴 이익(수수료차감 손익 ≥ 0) 포지션 처리 (ADR trading/strategy/0011).
         * - BREAKEVEN_CLOSE: 즉시 TIME_EXIT 청산 (현행)
         * - TIGHTEN_TRAIL: 청산 대신 트레일링을 max(손익분기, HWM - 트레일링 폭) 로 즉시 활성화
         * - SIGNAL_GATED: 최신 신호 점수 ≤ 0 일 때만 청산 (신호가 없으면 청산)
         */
        public enum TimeExitMode { BREAKEVEN_CLOSE, TIGHTEN_TRAIL, SIGNAL_GATED }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public String getMarket() { return market; }
        public void setMarket(String market) { this.market = market; }
        public int getMaxPositions() { return maxPositions; }
        public void setMaxPositions(int maxPositions) { this.maxPositions = maxPositions; }
        public double getOrderRatio() { return orderRatio; }
        public void setOrderRatio(double orderRatio) { this.orderRatio = orderRatio; }
        public double getOrderRatioMin() { return orderRatioMin; }
        public void setOrderRatioMin(double orderRatioMin) { this.orderRatioMin = orderRatioMin; }
        public double getOrderRatioMax() { return orderRatioMax; }
        public void setOrderRatioMax(double orderRatioMax) { this.orderRatioMax = orderRatioMax; }
        public long getSignalCooldownMinutes() { return signalCooldownMinutes; }
        public void setSignalCooldownMinutes(long signalCooldownMinutes) { this.signalCooldownMinutes = signalCooldownMinutes; }
        public long getMinHoldingMinutes() { return minHoldingMinutes; }
        public void setMinHoldingMinutes(long minHoldingMinutes) { this.minHoldingMinutes = minHoldingMinutes; }
        public long getMaxHoldMinutes() { return maxHoldMinutes; }
        public void setMaxHoldMinutes(long maxHoldMinutes) { this.maxHoldMinutes = maxHoldMinutes; }
        public double getMaxCoinExposurePct() { return maxCoinExposurePct; }
        public void setMaxCoinExposurePct(double maxCoinExposurePct) { this.maxCoinExposurePct = maxCoinExposurePct; }
        public boolean isBlockAveragingDown() { return blockAveragingDown; }
        public void setBlockAveragingDown(boolean blockAveragingDown) { this.blockAveragingDown = blockAveragingDown; }
        public Mode getMode() { return mode; }
        public void setMode(Mode mode) { this.mode = mode != null ? mode : Mode.PAPER; }
        public int getCandleRetentionDays() { return candleRetentionDays; }
        public void setCandleRetentionDays(int candleRetentionDays) { this.candleRetentionDays = candleRetentionDays; }
        public TimeExitMode getTimeExitMode() { return timeExitMode; }
        public void setTimeExitMode(TimeExitMode timeExitMode) {
            this.timeExitMode = timeExitMode != null ? timeExitMode : TimeExitMode.BREAKEVEN_CLOSE;
        }
        public Double getTimeExitLossThreshold() { return timeExitLossThreshold; }
        public void setTimeExitLossThreshold(Double timeExitLossThreshold) { this.timeExitLossThreshold = timeExitLossThreshold; }
        public boolean isAutoStart() { return autoStart; }
        public void setAutoStart(boolean autoStart) { this.autoStart = autoStart; }
        public Strategy getStrategy() { return strategy; }
        public void setStrategy(Strategy strategy) { this.strategy = strategy != null ? strategy : Strategy.MINUTE_SIGNAL; }
        public Double getPaperSlippage() { return paperSlippage; }
        public void setPaperSlippage(Double paperSlippage) { this.paperSlippage = paperSlippage; }
    }

    public static class Indicators {
        private int maShort = 5;
        private int maMid = 20;
        private int maLong = 60;
        private int rsiPeriod = 14;
        private int stochK = 14;
        private int stochD = 3;
        private int stochSlow = 3;
        private int volumeMa = 20;
        private int atrPeriod = 14;  // ATR 계산 기간
        private int rsiTrendLookback = 3;       // P2-6: RSI 추세 비교 봉 수 (인접봉 잡음 회피)
        private double minRsiTrendDelta = 2.0;  // P2-6: RSI 추세 인정 최소 변화폭(점)
        private boolean excludeFormingCandle = false; // P2-2: 지표 계산 시 형성 중(index 0) 봉 제외. 기본 OFF — Bithumb index 0 = 형성봉 확인 후 ON

        public int getMaShort() { return maShort; }
        public void setMaShort(int maShort) { this.maShort = maShort; }
        public int getMaMid() { return maMid; }
        public void setMaMid(int maMid) { this.maMid = maMid; }
        public int getMaLong() { return maLong; }
        public void setMaLong(int maLong) { this.maLong = maLong; }
        public int getRsiPeriod() { return rsiPeriod; }
        public void setRsiPeriod(int rsiPeriod) { this.rsiPeriod = rsiPeriod; }
        public int getStochK() { return stochK; }
        public void setStochK(int stochK) { this.stochK = stochK; }
        public int getStochD() { return stochD; }
        public void setStochD(int stochD) { this.stochD = stochD; }
        public int getStochSlow() { return stochSlow; }
        public void setStochSlow(int stochSlow) { this.stochSlow = stochSlow; }
        public int getVolumeMa() { return volumeMa; }
        public void setVolumeMa(int volumeMa) { this.volumeMa = volumeMa; }
        public int getAtrPeriod() { return atrPeriod; }
        public void setAtrPeriod(int atrPeriod) { this.atrPeriod = atrPeriod; }
        public int getRsiTrendLookback() { return rsiTrendLookback; }
        public void setRsiTrendLookback(int rsiTrendLookback) { this.rsiTrendLookback = rsiTrendLookback; }
        public double getMinRsiTrendDelta() { return minRsiTrendDelta; }
        public void setMinRsiTrendDelta(double minRsiTrendDelta) { this.minRsiTrendDelta = minRsiTrendDelta; }
        public boolean isExcludeFormingCandle() { return excludeFormingCandle; }
        public void setExcludeFormingCandle(boolean excludeFormingCandle) { this.excludeFormingCandle = excludeFormingCandle; }
    }

    public static class Thresholds {
        private int signalBuy = 40;
        private int signalSell = -40;
        private int rsiOversold = 35;
        private int rsiOverbought = 65;
        private int stochOversold = 25;
        private int stochOverbought = 75;
        private int buyRsiMax = 70;
        private int buyStochKMax = 85;
        private int sellRsiMin = 30;
        private int sellStochKMin = 15;
        private int minAgreeingIndicators = 3;       // 최소 동의 지표 수
        private double maConvergenceThreshold = 0.002; // MA 수렴 임계값 (0.2%)

        public int getSignalBuy() { return signalBuy; }
        public void setSignalBuy(int signalBuy) { this.signalBuy = signalBuy; }
        public int getSignalSell() { return signalSell; }
        public void setSignalSell(int signalSell) { this.signalSell = signalSell; }
        public int getRsiOversold() { return rsiOversold; }
        public void setRsiOversold(int rsiOversold) { this.rsiOversold = rsiOversold; }
        public int getRsiOverbought() { return rsiOverbought; }
        public void setRsiOverbought(int rsiOverbought) { this.rsiOverbought = rsiOverbought; }
        public int getStochOversold() { return stochOversold; }
        public void setStochOversold(int stochOversold) { this.stochOversold = stochOversold; }
        public int getStochOverbought() { return stochOverbought; }
        public void setStochOverbought(int stochOverbought) { this.stochOverbought = stochOverbought; }
        public int getBuyRsiMax() { return buyRsiMax; }
        public void setBuyRsiMax(int buyRsiMax) { this.buyRsiMax = buyRsiMax; }
        public int getBuyStochKMax() { return buyStochKMax; }
        public void setBuyStochKMax(int buyStochKMax) { this.buyStochKMax = buyStochKMax; }
        public int getSellRsiMin() { return sellRsiMin; }
        public void setSellRsiMin(int sellRsiMin) { this.sellRsiMin = sellRsiMin; }
        public int getSellStochKMin() { return sellStochKMin; }
        public void setSellStochKMin(int sellStochKMin) { this.sellStochKMin = sellStochKMin; }
        public int getMinAgreeingIndicators() { return minAgreeingIndicators; }
        public void setMinAgreeingIndicators(int minAgreeingIndicators) { this.minAgreeingIndicators = minAgreeingIndicators; }
        public double getMaConvergenceThreshold() { return maConvergenceThreshold; }
        public void setMaConvergenceThreshold(double maConvergenceThreshold) { this.maConvergenceThreshold = maConvergenceThreshold; }
    }

    public static class Risk {
        // P1-9: 기본값은 application.yaml 운영값과 동일하게 유지한다 — yaml 키 하나가 누락되면
        // 과거 미검증 파라미터(-3%/+15%/-3%/+10%)로 조용히 회귀하던 사고 방지.
        private double stopLoss = -0.015;          // P1-1: TP +3% 와 1:2 R:R
        private double takeProfit = 0.03;          // P1-2: 1분봉 인트라데이 실현 가능 익절
        private double trailingStop = 0.008;       // P1-2: 트레일링을 주 승자 출구로
        private double trailingActivation = 0.015; // P1-2: 의미있는 이익에서 활성화
        private double takerFeeRate = 0.0025;        // 0.25% Bithumb taker fee (maker 동일; 0.04% 쿠폰 보유 시 0.0004 로 설정)
        private double minProfitThreshold = 0.001;   // P1-8: 순수 net 마진 0.1%. 왕복 수수료/슬리피지는 PnL(calculateUnrealizedPnlPctWithFee)에서 이미 차감 → 이중계상 제거
        private double strongSignalMaxLoss = -0.02;  // 강한 신호 매도 시 최대 허용 손실률 -2%
        private double slippageBuffer = 0.005;       // 슬리피지 버퍼 0.5%
        private boolean circuitBreakerEnabled = true;// P0-2: 서킷브레이커 on/off
        private double maxDailyLossPct = -0.05;      // P0-2: 일일 실현손익이 시작자본 대비 이 비율 이하면 신규 진입 차단
        private int maxConsecutiveLosses = 3;        // P0-2: 연속 손실 횟수 도달 시 신규 진입 차단
        // 틱 하한 (ADR strategy/0011) — 유효 트레일링 폭 = max(HWM × trailing-stop, N틱), 유효 손절 = min(손절, -N틱/진입가).
        // 최적화가 아니라 "호가 노이즈 미만 임계값 금지" 하한이라 기본 ON. 0 = 끔.
        private int minTrailingTicks = 5;
        private int minStopTicks = 5;
        // 손절 방식 — PERCENT(기본, stop-loss) / ATR(-atr-multiplier × atr-bar-minutes 분 집계봉 ATR%, 계산 불가면 PERCENT). 틱 하한은 둘 다 적용.
        private StopMode stopMode = StopMode.PERCENT;
        private int atrPeriod = 14;
        private double atrMultiplier = 2.0;
        private int atrBarMinutes = 15;

        public enum StopMode { PERCENT, ATR }

        public double getStopLoss() { return stopLoss; }
        public void setStopLoss(double stopLoss) { this.stopLoss = stopLoss; }
        public double getTakeProfit() { return takeProfit; }
        public void setTakeProfit(double takeProfit) { this.takeProfit = takeProfit; }
        public double getTrailingStop() { return trailingStop; }
        public void setTrailingStop(double trailingStop) { this.trailingStop = trailingStop; }
        public double getTrailingActivation() { return trailingActivation; }
        public void setTrailingActivation(double trailingActivation) { this.trailingActivation = trailingActivation; }
        public double getTakerFeeRate() { return takerFeeRate; }
        public void setTakerFeeRate(double takerFeeRate) { this.takerFeeRate = takerFeeRate; }
        public double getMinProfitThreshold() { return minProfitThreshold; }
        public void setMinProfitThreshold(double minProfitThreshold) { this.minProfitThreshold = minProfitThreshold; }
        public double getStrongSignalMaxLoss() { return strongSignalMaxLoss; }
        public void setStrongSignalMaxLoss(double strongSignalMaxLoss) { this.strongSignalMaxLoss = strongSignalMaxLoss; }
        public double getSlippageBuffer() { return slippageBuffer; }
        public void setSlippageBuffer(double slippageBuffer) { this.slippageBuffer = slippageBuffer; }
        public boolean isCircuitBreakerEnabled() { return circuitBreakerEnabled; }
        public void setCircuitBreakerEnabled(boolean circuitBreakerEnabled) { this.circuitBreakerEnabled = circuitBreakerEnabled; }
        public double getMaxDailyLossPct() { return maxDailyLossPct; }
        public void setMaxDailyLossPct(double maxDailyLossPct) { this.maxDailyLossPct = maxDailyLossPct; }
        public int getMaxConsecutiveLosses() { return maxConsecutiveLosses; }
        public void setMaxConsecutiveLosses(int maxConsecutiveLosses) { this.maxConsecutiveLosses = maxConsecutiveLosses; }
        public int getMinTrailingTicks() { return minTrailingTicks; }
        public void setMinTrailingTicks(int minTrailingTicks) { this.minTrailingTicks = minTrailingTicks; }
        public int getMinStopTicks() { return minStopTicks; }
        public void setMinStopTicks(int minStopTicks) { this.minStopTicks = minStopTicks; }
        public StopMode getStopMode() { return stopMode; }
        public void setStopMode(StopMode stopMode) { this.stopMode = stopMode != null ? stopMode : StopMode.PERCENT; }
        public int getAtrPeriod() { return atrPeriod; }
        public void setAtrPeriod(int atrPeriod) { this.atrPeriod = atrPeriod; }
        public double getAtrMultiplier() { return atrMultiplier; }
        public void setAtrMultiplier(double atrMultiplier) { this.atrMultiplier = atrMultiplier; }
        public int getAtrBarMinutes() { return atrBarMinutes; }
        public void setAtrBarMinutes(int atrBarMinutes) { this.atrBarMinutes = atrBarMinutes; }
    }

    public static class Rebalancing {
        // 기본 OFF — 수익 원천은 신호 매수→신호 매도뿐이고 리밸런싱은 6/5 포지션화 뒤 손절 루프가 됐다 (ADR risk/0007).
        // 엔진 코드는 비교 대상으로 남긴다. 재활성화 기준은 2년 일봉 리플레이(작업 6-C).
        private boolean enabled = false;
        /** 목표 비중을 정하는 레짐 — DAILY(일봉 레짐 서비스, 기본) / MINUTE_MA60(레거시: 현재가 vs 1분봉 MA60 = 60분 평균). */
        private RegimeSource regimeSource = RegimeSource.DAILY;
        /** REBALANCE 포지션의 재난 대비 비상 손절(수수료차감 손익률). 엔진이 켜져 있으면 장중 SL/TP/트레일링/시간청산 대신 이것만. */
        private double catastrophicStopPct = -0.15;
        private double defaultRatio = 0.50;
        private double bullRatio = 0.70;
        private double bearRatio = 0.30;
        private double deviationTrigger = 0.10;
        private long cooldownMinutes = 480;              // 8시간 쿨다운
        private double minOrderAmount = 5000.0;          // 최소 주문 금액 (KRW)
        private double slippageBuffer = 0.005;           // 0.5% 슬리피지 버퍼
        private boolean skipWhenDataInsufficient = true; // MA60 데이터 부족 시 스킵
        private double minSellPnlPct = 0.0;              // P1-4: 리밸런싱 매도는 손익 ≥ 0% 일 때만 (yaml 운영값과 정합, ADR risk/0002)

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }
        public double getDefaultRatio() { return defaultRatio; }
        public void setDefaultRatio(double defaultRatio) { this.defaultRatio = defaultRatio; }
        public double getBullRatio() { return bullRatio; }
        public void setBullRatio(double bullRatio) { this.bullRatio = bullRatio; }
        public double getBearRatio() { return bearRatio; }
        public void setBearRatio(double bearRatio) { this.bearRatio = bearRatio; }
        public double getDeviationTrigger() { return deviationTrigger; }
        public void setDeviationTrigger(double deviationTrigger) { this.deviationTrigger = deviationTrigger; }
        public long getCooldownMinutes() { return cooldownMinutes; }
        public void setCooldownMinutes(long cooldownMinutes) { this.cooldownMinutes = cooldownMinutes; }
        public double getMinOrderAmount() { return minOrderAmount; }
        public void setMinOrderAmount(double minOrderAmount) { this.minOrderAmount = minOrderAmount; }
        public double getSlippageBuffer() { return slippageBuffer; }
        public void setSlippageBuffer(double slippageBuffer) { this.slippageBuffer = slippageBuffer; }
        public boolean isSkipWhenDataInsufficient() { return skipWhenDataInsufficient; }
        public void setSkipWhenDataInsufficient(boolean skipWhenDataInsufficient) { this.skipWhenDataInsufficient = skipWhenDataInsufficient; }
        public double getMinSellPnlPct() { return minSellPnlPct; }
        public void setMinSellPnlPct(double minSellPnlPct) { this.minSellPnlPct = minSellPnlPct; }
        public RegimeSource getRegimeSource() { return regimeSource; }
        public void setRegimeSource(RegimeSource regimeSource) {
            this.regimeSource = regimeSource != null ? regimeSource : RegimeSource.DAILY;
        }
        public double getCatastrophicStopPct() { return catastrophicStopPct; }
        public void setCatastrophicStopPct(double catastrophicStopPct) { this.catastrophicStopPct = catastrophicStopPct; }

        public enum RegimeSource { DAILY, MINUTE_MA60 }
    }

    /**
     * 일봉 레짐 (ADR trading/risk/0007) — 종가 vs SMA(ma-days), MA±hysteresis 밴드, 최소 유지 min-days.
     * 신호 매수 필터와 리밸런싱(regime-source=DAILY)이 같은 판정을 쓴다.
     */
    public static class Regime {
        private int maDays = 20;
        private double hysteresisPct = 0.02;
        private int minDays = 3;
        /** 신호 매수 필터 — 기본 OFF(작업 6-B 리플레이로 결정). 진입에만 적용, 매도·손절·수동 주문은 무관. */
        private FilterMode filterMode = FilterMode.OFF;
        /** 필터가 켜져 있을 때 레짐을 모르면(데이터 부족·조회 실패) — 기본 BLOCK (ADR risk/0005 fail-safe 원칙). */
        private UnknownPolicy unknownPolicy = UnknownPolicy.BLOCK;
        /** SCALE_BEAR 에서 BEAR 레짐 매수 비중에 곱하는 배수. */
        private double bearSizeMultiplier = 0.5;

        public enum FilterMode { OFF, BLOCK_BEAR, SCALE_BEAR }
        public enum UnknownPolicy { BLOCK, ALLOW }

        public int getMaDays() { return maDays; }
        public void setMaDays(int maDays) { this.maDays = maDays; }
        public double getHysteresisPct() { return hysteresisPct; }
        public void setHysteresisPct(double hysteresisPct) { this.hysteresisPct = hysteresisPct; }
        public int getMinDays() { return minDays; }
        public void setMinDays(int minDays) { this.minDays = minDays; }
        public FilterMode getFilterMode() { return filterMode; }
        public void setFilterMode(FilterMode filterMode) { this.filterMode = filterMode != null ? filterMode : FilterMode.OFF; }
        public UnknownPolicy getUnknownPolicy() { return unknownPolicy; }
        public void setUnknownPolicy(UnknownPolicy unknownPolicy) {
            this.unknownPolicy = unknownPolicy != null ? unknownPolicy : UnknownPolicy.BLOCK;
        }
        public double getBearSizeMultiplier() { return bearSizeMultiplier; }
        public void setBearSizeMultiplier(double bearSizeMultiplier) { this.bearSizeMultiplier = bearSizeMultiplier; }
    }

    /**
     * 일봉 추세 전략 (ADR trading/strategy/0012) — 이동평균마다 자금 한 몫을 맡아, 전날 종가가 MA 위면 보유·아래면 현금.
     */
    public static class Trend {
        /** 몫을 나눠 맡는 이동평균 일수. 하나를 고르지 않고 20~60일 전체에 나눈다. */
        private List<Integer> maDays = List.of(20, 30, 40, 50, 60);
        private double hysteresisPct = 0.01;
        private int minDays = 1;
        /** 모든 몫이 보유일 때의 총자본 대비 코인 비중. */
        private double maxExposure = 0.8;
        /** LIVE 실주문 허용 — 기본 false. PAPER 검증을 마친 뒤에만 켠다. */
        private boolean liveApproved = false;
        /** PAPER 검증 시작일(KST) — 대시보드의 검증 진행·누적 곡선 기준 (ADR stock/observability/0006). */
        private java.time.LocalDate paperStartDate = java.time.LocalDate.of(2026, 12, 27);
        /** PAPER 검증 기간(주). */
        private int paperWeeks = 8;

        public List<Integer> getMaDays() { return maDays; }
        public void setMaDays(List<Integer> maDays) { this.maDays = maDays; }
        public double getHysteresisPct() { return hysteresisPct; }
        public void setHysteresisPct(double hysteresisPct) { this.hysteresisPct = hysteresisPct; }
        public int getMinDays() { return minDays; }
        public void setMinDays(int minDays) { this.minDays = minDays; }
        public double getMaxExposure() { return maxExposure; }
        public void setMaxExposure(double maxExposure) { this.maxExposure = maxExposure; }
        public boolean isLiveApproved() { return liveApproved; }
        public void setLiveApproved(boolean liveApproved) { this.liveApproved = liveApproved; }
        public java.time.LocalDate getPaperStartDate() { return paperStartDate; }
        public void setPaperStartDate(java.time.LocalDate paperStartDate) { this.paperStartDate = paperStartDate; }
        public int getPaperWeeks() { return paperWeeks; }
        public void setPaperWeeks(int paperWeeks) { this.paperWeeks = paperWeeks; }
    }

    public Trend getTrend() { return trend; }
    public void setTrend(Trend trend) { this.trend = trend; }
    public Bithumb getBithumb() { return bithumb; }
    public void setBithumb(Bithumb bithumb) { this.bithumb = bithumb; }
    public Bot getBot() { return bot; }
    public void setBot(Bot bot) { this.bot = bot; }
    public Indicators getIndicators() { return indicators; }
    public void setIndicators(Indicators indicators) { this.indicators = indicators; }
    public Thresholds getThresholds() { return thresholds; }
    public void setThresholds(Thresholds thresholds) { this.thresholds = thresholds; }
    public Risk getRisk() { return risk; }
    public void setRisk(Risk risk) { this.risk = risk; }
    public Rebalancing getRebalancing() { return rebalancing; }
    public void setRebalancing(Rebalancing rebalancing) { this.rebalancing = rebalancing; }
    public Regime getRegime() { return regime; }
    public void setRegime(Regime regime) { this.regime = regime; }
}
