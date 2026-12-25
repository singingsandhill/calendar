package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import me.singingsandhill.calendar.stock.domain.position.ExitRules;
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

        // 1~3. 손절 → 트레일링 → 익절 판정은 ExitRules 순수 함수 (리플레이와 공용, ADR stock/observability/0005)
        // ETF·ETN 은 거래세 면제 — 게이트도 실제 비용으로 (ADR stock/algorithm/0015). 익절 후보일 때만 조회.
        ExitRules.Decision decision = ExitRules.decide(
            position, currentPrice, () -> {
                BigDecimal rate = positionService.sellTaxRateFor(position);
                return rate != null ? rate : stockProperties.getRisk().getSellTaxRate();
            }, LocalTime.now(clock), exitParams(stockProperties));
        switch (decision.action()) {
            case CLOSE_ALL -> {
                if (decision.reason() == StockCloseReason.STOP_LOSS) {
                    log.warn("STOP_LOSS triggered for {}: current={}, stopLoss={}",
                        stockCode, currentPrice, position.getStopLossPrice());
                } else {
                    log.warn("TRAILING_STOP triggered for {}: current={}, trailingStop={}",
                        stockCode, currentPrice, position.getTrailingStopPrice());
                }
                positionService.closePosition(position, currentPrice, decision.reason());
                return;
            }
            case PARTIAL -> {
                log.info("{} triggered for {}: {} shares @ {}",
                    decision.reason(), stockCode, decision.quantity(), currentPrice);
                positionService.executePartialExit(position, decision.quantity(), currentPrice, decision.reason());
            }
            case HOLD -> { }
        }

        // 4. 트레일링 스탑 업데이트
        updateTrailingStop(position, currentPrice);

        // 5. 당일 고점 업데이트
        position.updateDayHighPrice(quote.highPrice());
        positionRepository.save(position);
    }

    /**
     * 시간 기반 최소 수익률 임계값 — {@link ExitRules#timeDecayThreshold} 위임. 종점은 설정에서 유도한다:
     * {@code trading.trading-loop-start} → minProfitThreshold, {@code exit.final-exit-time} → 0 (ADR stock/algorithm/0001·0009).
     */
    private BigDecimal calculateTimeDecayThreshold() {
        return ExitRules.timeDecayThreshold(LocalTime.now(clock), exitParams(stockProperties));
    }

    /** {@code stock.exit.*}·{@code stock.risk.*} → 청산 판정 설정. */
    public static ExitRules.Params exitParams(StockProperties props) {
        StockProperties.Risk risk = props.getRisk();
        return new ExitRules.Params(
            props.getExit().getTp1Percent(),
            props.getExit().getTp3Percent(),
            props.getExit().getTp1Ratio(),
            props.getExit().getTp2Ratio(),
            risk.getCommissionRate(),
            risk.getSlippageBuffer(),
            risk.isTimeDecayEnabled(),
            risk.getMinProfitThreshold(),
            risk.getMinProfitThresholdLate(),
            LocalTime.parse(props.getTrading().getTradingLoopStart()),
            LocalTime.parse(props.getExit().getFinalExitTime()));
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
        BigDecimal breakEvenPrice = ExitRules.breakEvenPrice(position.getEntryPrice(), roundTripFeeRate);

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
