package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import me.singingsandhill.calendar.stock.domain.position.StockCloseReason;
import me.singingsandhill.calendar.stock.domain.position.StockPosition;
import me.singingsandhill.calendar.stock.domain.position.StockPositionRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisQuoteResponse;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * 주식 리스크 관리 서비스
 * - 손절 (Stop Loss)
 * - 익절 (Take Profit - TP1, TP2, TP3)
 * - 트레일링 스탑
 * - 시간 기반 청산
 */
@Service
@Transactional(readOnly = true)
public class StockRiskService {

    private static final Logger log = LoggerFactory.getLogger(StockRiskService.class);

    private final StockPositionRepository positionRepository;
    private final StockPositionService positionService;
    private final KoreaInvestmentApiClient kisApiClient;
    private final StockProperties stockProperties;
    private final Clock clock;
    private final StockMailService mailService;

    /** 최종청산 종목당 최대 시도 횟수 (시세 조회/매도 일시 실패 대비). */
    private static final int TIME_EXIT_MAX_ATTEMPTS = 3;

    public StockRiskService(StockPositionRepository positionRepository,
                            StockPositionService positionService,
                            KoreaInvestmentApiClient kisApiClient,
                            StockProperties stockProperties,
                            Clock clock,
                            StockMailService mailService) {
        this.positionRepository = positionRepository;
        this.positionService = positionService;
        this.kisApiClient = kisApiClient;
        this.stockProperties = stockProperties;
        this.clock = clock;
        this.mailService = mailService;
    }

    /**
     * 모든 오픈 포지션에 대해 리스크 체크 실행
     */
    @Transactional
    public void checkAndExecuteRiskRules(LocalDate tradingDate) {
        List<StockPosition> openPositions = positionRepository.findOpenPositions(tradingDate);

        for (StockPosition position : openPositions) {
            try {
                checkPositionRisk(position);
            } catch (Exception e) {
                log.error("Error checking risk for position {}: {}",
                    position.getStockCode(), e.getMessage());
            }
        }
    }

    /**
     * 단일 포지션 리스크 체크
     */
    @Transactional
    public void checkPositionRisk(StockPosition position) {
        String stockCode = position.getStockCode();

        // 현재가 조회
        KisQuoteResponse quote = kisApiClient.getQuote(stockCode);
        if (quote == null) {
            return;
        }

        BigDecimal currentPrice = quote.currentPrice();

        // 0. 보유 중 가격 경로(MFE/MAE) — 손절·익절로 return 하기 전에 기록해 청산 틱까지 포함
        //    (closePosition 이 같은 객체를 저장한다, ADR stock/observability/0004)
        position.recordPriceExcursion(currentPrice);

        // 1. 손절 체크 (풀백저가 앵커 + 진입가 대비 최대 손실 캡 — StockPosition.resolveStopLossPrice)
        if (position.shouldStopLoss(currentPrice)) {
            log.warn("STOP_LOSS triggered for {}: current={}, stopLoss={}",
                stockCode, currentPrice, position.getStopLossPrice());
            positionService.closePosition(position, currentPrice, StockCloseReason.STOP_LOSS);
            return;
        }

        // 2. 트레일링 스탑 체크
        if (position.shouldTrailingStop(currentPrice)) {
            log.warn("TRAILING_STOP triggered for {}: current={}, trailingStop={}",
                stockCode, currentPrice, position.getTrailingStopPrice());
            positionService.closePosition(position, currentPrice, StockCloseReason.TRAILING_STOP);
            return;
        }

        // 3. 익절 체크
        checkTakeProfitLevels(position, currentPrice);

        // 4. 트레일링 스탑 업데이트
        updateTrailingStop(position, currentPrice);

        // 5. 당일 고점 업데이트
        position.updateDayHighPrice(quote.highPrice());
        positionRepository.save(position);
    }

    /**
     * 다단계 익절 체크 (수수료 포함 최소 수익률 검증)
     * 시간 감소 익절: 장 후반으로 갈수록 minProfitThreshold 감소
     */
    private void checkTakeProfitLevels(StockPosition position, BigDecimal currentPrice) {
        BigDecimal tp1Percent = stockProperties.getExit().getTp1Percent();
        BigDecimal tp3Percent = stockProperties.getExit().getTp3Percent();
        BigDecimal commissionRate = stockProperties.getRisk().getCommissionRate();
        BigDecimal sellTaxRate = stockProperties.getRisk().getSellTaxRate();
        BigDecimal minProfitThreshold = calculateTimeDecayThreshold();
        BigDecimal minProfitPct = minProfitThreshold.multiply(new BigDecimal("100"));

        // 시장가 슬리피지를 순익에서 차감한다 — 게이트가 수수료·세금만 보면 명목상 익절이
        // 실제로는 순손실이 될 수 있다 (2026-07-24 리뷰 §4 / P2-1).
        BigDecimal slippagePct = stockProperties.getRisk().getSlippageBuffer()
            .multiply(new BigDecimal("100"));
        BigDecimal pnlPctWithFee = position.calculateUnrealizedPnlPctWithFee(
            currentPrice, commissionRate, sellTaxRate).subtract(slippagePct);

        // PR-4: 강한 트리거(TP3 > TP2 > TP1)부터 독립적으로 체크.
        // 이전 단계 미발동이어도 상위 트리거가 매칭되면 즉시 발동 (잔여 수량 기준).
        if (position.shouldTp3(currentPrice, tp3Percent)) {
            tryFireTp(position, currentPrice, pnlPctWithFee, minProfitPct,
                position.calculateTp3Quantity(), StockCloseReason.TP3, "TP3");
            return;
        }
        if (position.shouldTp2(currentPrice)) {
            tryFireTp(position, currentPrice, pnlPctWithFee, minProfitPct,
                position.calculateTp2Quantity(stockProperties.getExit().getTp2Ratio()),
                StockCloseReason.TP2, "TP2");
            return;
        }
        if (position.shouldTp1(currentPrice, tp1Percent)) {
            tryFireTp(position, currentPrice, pnlPctWithFee, minProfitPct,
                position.calculateTp1Quantity(stockProperties.getExit().getTp1Ratio()),
                StockCloseReason.TP1, "TP1");
        }
    }

    private void tryFireTp(StockPosition position, BigDecimal currentPrice,
                            BigDecimal pnlPctWithFee, BigDecimal minProfitPct,
                            int quantity, StockCloseReason reason, String label) {
        if (pnlPctWithFee.compareTo(minProfitPct) < 0) {
            log.debug("[{}] {} 보류: 수수료 포함 수익률={}% < 최소 {}%",
                position.getStockCode(), label, pnlPctWithFee, minProfitPct);
            return;
        }
        if (quantity <= 0) {
            return;
        }
        log.info("{} triggered for {}: {} shares @ {} (수수료 포함 수익률={}%)",
            label, position.getStockCode(), quantity, currentPrice, pnlPctWithFee);
        positionService.executePartialExit(position, quantity, currentPrice, reason);
    }

    /**
     * 시간 기반 최소 수익률 임계값 계산.
     *
     * {@code trading.trading-loop-start} → minProfitThreshold (0.5%)
     * {@code exit.final-exit-time}       → 0%
     * 그 사이는 minProfitThresholdLate(0.1%) 를 향해 선형 감소하고, 종점에서 0 이 된다.
     *
     * 종점을 설정에서 유도하는 이유: 과거에는 09:10/15:15 가 코드에 하드코딩돼 있었는데
     * 봇의 실제 운영 창은 09:20~11:20 이라 곡선의 약 36% 만 지나간 채 강제청산됐다.
     * minProfitThresholdLate(0.1%)·0% 종점은 도달할 수 없는 값이었다
     * (매직넘버 외부화 — ADR stock/algorithm/0001, 비용 게이트 — ADR stock/algorithm/0009).
     */
    private BigDecimal calculateTimeDecayThreshold() {
        StockProperties.Risk riskConfig = stockProperties.getRisk();

        if (!riskConfig.isTimeDecayEnabled()) {
            return riskConfig.getMinProfitThreshold();
        }

        LocalTime now = LocalTime.now(clock);
        LocalTime tradingStart = LocalTime.parse(stockProperties.getTrading().getTradingLoopStart());
        LocalTime tradingEnd = LocalTime.parse(stockProperties.getExit().getFinalExitTime());

        if (now.isBefore(tradingStart)) {
            return riskConfig.getMinProfitThreshold();
        }
        if (!now.isBefore(tradingEnd)) {
            return BigDecimal.ZERO;
        }

        BigDecimal earlyThreshold = riskConfig.getMinProfitThreshold();
        BigDecimal lateThreshold = riskConfig.getMinProfitThresholdLate();

        long totalSeconds = java.time.Duration.between(tradingStart, tradingEnd).getSeconds();
        long elapsedSeconds = java.time.Duration.between(tradingStart, now).getSeconds();

        BigDecimal progress = BigDecimal.valueOf(elapsedSeconds)
            .divide(BigDecimal.valueOf(totalSeconds), 6, RoundingMode.HALF_UP);

        BigDecimal decayed = earlyThreshold.subtract(
            earlyThreshold.subtract(lateThreshold).multiply(progress));

        log.debug("Time-decay threshold: {} (time={}, progress={}%)",
            decayed.setScale(4, RoundingMode.HALF_UP), now,
            progress.multiply(new BigDecimal("100")).setScale(1, RoundingMode.HALF_UP));

        return decayed;
    }

    /**
     * 트레일링 스탑 업데이트 (손익분기점 보장)
     */
    @Transactional
    public void updateTrailingStop(StockPosition position, BigDecimal currentPrice) {
        BigDecimal trailingPercent = stockProperties.getRisk().getTrailingStopPercent();
        // 손익분기 하한도 슬리피지를 포함해야 실제로 본전이 지켜진다.
        BigDecimal roundTripFeeRate = stockProperties.getRisk().getEffectiveExitCostRate();

        // 손익분기점 = 진입가 × (1 + 왕복비용)
        BigDecimal breakEvenPrice = position.getEntryPrice()
            .multiply(BigDecimal.ONE.add(roundTripFeeRate))
            .setScale(0, java.math.RoundingMode.UP);

        position.updateTrailingStop(currentPrice, trailingPercent, breakEvenPrice);
        positionRepository.save(position);
    }

    /**
     * 시간 기반 청산 (11:20)
     */
    @Transactional
    public void executeTimeBasedExit(LocalDate tradingDate) {
        log.warn("Executing time-based exit for all open positions");

        List<StockPosition> openPositions = positionRepository.findOpenPositions(tradingDate);
        List<String> failed = new java.util.ArrayList<>();

        for (StockPosition position : openPositions) {
            if (!closeWithRetry(position)) {
                failed.add(position.getStockCode());
            }
        }

        if (failed.isEmpty()) {
            return;
        }

        // 청산 실패 = 의도치 않은 오버나이트 홀드. 사람이 수동 청산할 수 있도록 알린다.
        log.error("최종청산 실패 {}종목 {} — 수동 청산 필요", failed.size(), failed);
        TradeEvents.event("TIME_EXIT_FAILED")
            .with("tradingDate", tradingDate)
            .with("stockCodes", String.join(",", failed))
            .log();
        try {
            mailService.sendTimeExitFailureAlert(tradingDate, failed);
        } catch (Exception e) {
            log.error("최종청산 실패 알림 발송 실패: {}", e.getMessage());
        }
    }

    /**
     * 시세 조회·매도를 최대 {@link #TIME_EXIT_MAX_ATTEMPTS} 회 시도한다.
     * 매도 주문 자체는 비멱등이지만, 여기서 재시도되는 것은 *청산되지 않은* 포지션에 한한다
     * (성공 시 remainingQuantity 가 0 이 되어 다음 시도가 없다).
     */
    private boolean closeWithRetry(StockPosition position) {
        for (int attempt = 1; attempt <= TIME_EXIT_MAX_ATTEMPTS; attempt++) {
            try {
                KisQuoteResponse quote = kisApiClient.getQuote(position.getStockCode());
                if (quote == null || quote.currentPrice() == null) {
                    log.warn("최종청산 시세 조회 실패 {} (시도 {}/{})",
                        position.getStockCode(), attempt, TIME_EXIT_MAX_ATTEMPTS);
                    continue;
                }
                if (positionService.closePosition(position, quote.currentPrice(), StockCloseReason.TIME_EXIT)) {
                    return true;
                }
                log.warn("최종청산 매도 미완료 {} (시도 {}/{})",
                    position.getStockCode(), attempt, TIME_EXIT_MAX_ATTEMPTS);
            } catch (Exception e) {
                log.error("최종청산 오류 {} (시도 {}/{}): {}",
                    position.getStockCode(), attempt, TIME_EXIT_MAX_ATTEMPTS, e.getMessage());
            }
        }
        return false;
    }

    /**
     * 긴급 청산 (모든 포지션 즉시 청산)
     */
    @Transactional
    public void emergencyCloseAll(LocalDate tradingDate) {
        log.warn("EMERGENCY CLOSE: Closing all open positions");

        List<StockPosition> openPositions = positionRepository.findOpenPositions(tradingDate);

        for (StockPosition position : openPositions) {
            try {
                KisQuoteResponse quote = kisApiClient.getQuote(position.getStockCode());
                if (quote != null) {
                    positionService.closePosition(position, quote.currentPrice(), StockCloseReason.EMERGENCY);
                }
            } catch (Exception e) {
                log.error("Error during emergency close for {}: {}",
                    position.getStockCode(), e.getMessage());
            }
        }
    }
}
