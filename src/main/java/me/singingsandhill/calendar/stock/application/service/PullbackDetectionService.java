package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import me.singingsandhill.calendar.stock.domain.screening.EntryAttempt;
import me.singingsandhill.calendar.stock.domain.screening.EntryAttemptRepository;
import me.singingsandhill.calendar.stock.domain.signal.StockSignal;
import me.singingsandhill.calendar.stock.domain.signal.StockSignalRepository;
import me.singingsandhill.calendar.stock.domain.stock.EntryGate;
import me.singingsandhill.calendar.stock.domain.stock.PullbackStateMachine;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.domain.stock.StockState;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisQuoteResponse;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisOrderbookResponse;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.Closeable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 눌림목 패턴 감지 서비스
 * 상태 머신: WATCHING → HIGH_FORMED → PULLBACK → ENTRY_READY
 */
@Service
@Transactional(readOnly = true)
public class PullbackDetectionService {

    private static final Logger log = LoggerFactory.getLogger(PullbackDetectionService.class);

    private final StockRepository stockRepository;
    private final StockSignalRepository signalRepository;
    private final KoreaInvestmentApiClient kisApiClient;
    private final StockProperties stockProperties;
    private final EntryAttemptRepository entryAttemptRepository;

    public PullbackDetectionService(StockRepository stockRepository,
                                     StockSignalRepository signalRepository,
                                     KoreaInvestmentApiClient kisApiClient,
                                     StockProperties stockProperties,
                                     EntryAttemptRepository entryAttemptRepository) {
        this.stockRepository = stockRepository;
        this.signalRepository = signalRepository;
        this.kisApiClient = kisApiClient;
        this.stockProperties = stockProperties;
        this.entryAttemptRepository = entryAttemptRepository;
    }

    /**
     * 모든 활성 종목의 상태 업데이트
     */
    @Transactional
    public void updateAllStockStates(LocalDate tradingDate) {
        List<Stock> activeStocks = stockRepository.findActiveStocks(tradingDate);

        for (Stock stock : activeStocks) {
            try {
                updateStockState(stock);
            } catch (Exception e) {
                log.warn("Error updating state for {}: {}", stock.getStockCode(), e.getMessage());
            }
        }
    }

    /**
     * 단일 종목 상태 업데이트.
     *
     * 전이 판단은 {@link PullbackStateMachine}·{@link EntryGate} 순수 함수가 하고(리플레이와 공용,
     * ADR stock/observability/0005), 여기서는 시세 조회·시그널·로그·저장만 한다.
     */
    @Transactional
    public void updateStockState(Stock stock) {
        try (Closeable ignored = TradeEvents.stockCode(stock.getStockCode())) {
            KisQuoteResponse quote = kisApiClient.getQuote(stock.getStockCode());
            if (quote == null) {
                return;
            }

            BigDecimal currentPrice = quote.currentPrice();
            stock.updateCurrentPrice(currentPrice);
            BigDecimal highCandidate = highCandidate(currentPrice, quote.highPrice());

            StockState before = stock.getState();
            BigDecimal previousHigh = stock.getHighAfterOpen();
            PullbackStateMachine.Transition transition = PullbackStateMachine.step(
                stock, currentPrice, highCandidate, thresholds(stockProperties.getEntry()), LocalDateTime.now());
            handleTransition(stock, transition, before, currentPrice, highCandidate, previousHigh);

            StockState after = stock.getState();
            if (before != after) {
                TradeEvents.event("STATE_CHANGED")
                    .with("stockCode", stock.getStockCode())
                    .with("from", before)
                    .with("to", after)
                    .with("price", currentPrice)
                    .log();
            }

            stockRepository.save(stock);
        } catch (java.io.IOException e) {
            // Closeable 은 실제로는 throw 안 함
        }
    }

    /** {@code stock.entry.*} → 상태 전이 임계값. */
    public static PullbackStateMachine.Thresholds thresholds(StockProperties.Entry entry) {
        return new PullbackStateMachine.Thresholds(
            entry.getHighThresholdPercent(),
            entry.getPullbackMinPercent(),
            entry.getPullbackMaxPercent(),
            entry.getBounceThresholdPercent());
    }

    /** {@code stock.entry.*} → 진입 조건 판정 설정. */
    public static EntryGate.Params gateParams(StockProperties.Entry entry) {
        return new EntryGate.Params(
            entry.isSoftEntryValidation(),
            entry.isRequirePullbackDuration(),
            entry.getMinPullbackMinutes(),
            entry.getMaxPullbackMinutes());
    }

    /**
     * 기준 고점 후보 = max(현재가, 거래소 당일고가) — ADR stock/algorithm/0012.
     * 트레이딩 루프는 09:20 에 시작하므로 그 전에 찍힌 갭 고점은 거래소 당일고가(stck_hgpr)로만 알 수 있다.
     * 당일고가가 없거나 0 이면(필드 부재) 현재가만 쓴다 — 종전 동작으로 무회귀.
     */
    static BigDecimal highCandidate(BigDecimal currentPrice, BigDecimal dayHigh) {
        return PullbackStateMachine.highCandidate(currentPrice, dayHigh);
    }

    private void handleTransition(Stock stock, PullbackStateMachine.Transition transition, StockState before,
                                  BigDecimal currentPrice, BigDecimal highCandidate, BigDecimal previousHigh) {
        switch (transition) {
            case HIGH_FORMED -> {
                log.info("HIGH_FORMED: {} at {} (high {}, +{}% from open)",
                    stock.getStockCode(), currentPrice, highCandidate, stock.calculateReturnFromOpen());
                // 고점 형성 시그널 저장 (highPrice = 기준 고점, currentPrice = 형성 시점가)
                signalRepository.save(StockSignal.highFormed(stock.getStockCode(), highCandidate, currentPrice));
            }
            case PULLBACK_STARTED -> log.info("PULLBACK: {} at {} ({}% from high)",
                stock.getStockCode(), currentPrice, stock.calculateDropFromHigh());
            case HIGH_RESET -> log.info("HIGH_RESET: {} new high {} during pullback (prev {})",
                stock.getStockCode(), highCandidate, previousHigh);
            case FILTERED_OUT -> log.info("FILTERED_OUT: {} dropped too deep{} ({}% from high)",
                stock.getStockCode(), before == StockState.PULLBACK ? " during pullback" : "",
                stock.calculateDropFromHigh());
            case BOUNCE_CONFIRMED -> {
                // 추가 조건 체크: 체결강도, 호가 불균형, 눌림 지속시간
                if (validateEntryConditions(stock)) {
                    stock.markEntryReady();
                    log.info("ENTRY_READY: {} at {} (+{}% bounce from pullback low)",
                        stock.getStockCode(), currentPrice, stock.calculateBounceFromLow());
                    signalRepository.save(StockSignal.pullbackEntry(
                        stock.getStockCode(),
                        stock.getHighAfterOpen(),
                        stock.calculateDropFromHigh(),
                        stock.calculateBounceFromLow(),
                        currentPrice));
                }
            }
            case NONE -> { }
        }
    }

    /**
     * 진입 조건 추가 검증
     * softEntryValidation=true: 3개 조건 중 2개 충족 시 통과
     * softEntryValidation=false: 3개 조건 모두 충족 필요
     */
    private boolean validateEntryConditions(Stock stock) {
        StockProperties.Entry entryConfig = stockProperties.getEntry();

        // 조건 1: 체결강도 체크
        // PR-4: tradeStrength null/0 도 FAIL 로 취급 (이전: null=PASS 위양성).
        BigDecimal tradeStrength = kisApiClient.getTradeStrength(stock.getStockCode());
        boolean strengthPassed = tradeStrength != null
            && tradeStrength.compareTo(BigDecimal.ZERO) > 0
            && tradeStrength.compareTo(entryConfig.getEntryMinStrength()) >= 0;
        if (!strengthPassed) {
            log.debug("Entry condition failed for {}: strength={} < {}",
                stock.getStockCode(), tradeStrength, entryConfig.getEntryMinStrength());
        }

        // 조건 2: 호가 불균형 체크
        // PR-4: orderbook null 시 자동 통과(=true) 위양성 제거 — null 은 데이터 없음 = FAIL.
        KisOrderbookResponse orderbook = kisApiClient.getOrderbook(stock.getStockCode());
        boolean imbalancePassed;
        if (orderbook == null) {
            imbalancePassed = false;
            log.debug("Entry condition failed for {}: orderbook unavailable", stock.getStockCode());
        } else {
            BigDecimal imbalance = orderbook.calculateOrderImbalance();
            imbalancePassed = imbalance.compareTo(entryConfig.getEntryMinImbalance()) >= 0;
            if (!imbalancePassed) {
                log.debug("Entry condition failed for {}: imbalance={} < {}",
                    stock.getStockCode(), imbalance, entryConfig.getEntryMinImbalance());
            }
        }

        // 조건 3: 눌림목 시간 — pullbackStartAt null 은 데이터 없음 = FAIL (EntryGate.timePassed).
        // 눌림 지속시간 필수 (ADR stock/algorithm/0013) — 체결강도+호가만으로 수 초짜리 눌림에 진입하던 경로 차단
        EntryGate.Decision decision = EntryGate.evaluate(
            strengthPassed, imbalancePassed, stock.getPullbackStartAt(), LocalDateTime.now(), gateParams(entryConfig));
        boolean result = decision.accepted();
        boolean timePassed = decision.timePassed();
        if (!timePassed) {
            log.debug("Entry condition failed for {}: pullback time out of range {}-{}min (start={})",
                stock.getStockCode(), entryConfig.getMinPullbackMinutes(), entryConfig.getMaxPullbackMinutes(),
                stock.getPullbackStartAt());
        }
        int passedConditions = decision.passed();
        int requiredConditions = decision.required();
        boolean softValidation = entryConfig.isSoftEntryValidation();
        String rejectReason = decision.rejectReason();

        TradeEvents.event("ENTRY_ATTEMPT")
            .with("stockCode", stock.getStockCode())
            .with("result", result ? "ACCEPTED" : "REJECTED")
            .with("passed", passedConditions)
            .with("required", requiredConditions)
            .with("strength", strengthPassed ? "PASS" : "FAIL")
            .with("imbalance", imbalancePassed ? "PASS" : "FAIL")
            .with("time", timePassed ? "PASS" : "FAIL")
            .with("soft", softValidation)
            .with("rejectReason", rejectReason)
            .log();

        try {
            entryAttemptRepository.save(EntryAttempt.of(
                stock.getTradingDate(),
                stock.getStockCode(),
                result,
                passedConditions,
                requiredConditions,
                strengthPassed,
                imbalancePassed,
                timePassed,
                stock.getCurrentPrice(),
                stock.getPullbackLow(),
                rejectReason));
        } catch (Exception e) {
            log.warn("Failed to persist entry attempt for {}: {}", stock.getStockCode(), e.getMessage());
        }

        if (!result) {
            log.debug("Entry rejected for {}: {}/{} conditions passed (required: {}, soft={})",
                stock.getStockCode(), passedConditions, EntryGate.TOTAL_CONDITIONS, requiredConditions, softValidation);
        } else {
            log.info("Entry validated for {}: {}/{} conditions passed (soft={})",
                stock.getStockCode(), passedConditions, EntryGate.TOTAL_CONDITIONS, softValidation);
        }

        return result;
    }

    /**
     * 진입 준비 완료된 종목 조회
     */
    public List<Stock> getEntryReadyStocks(LocalDate tradingDate) {
        return stockRepository.findByTradingDateAndState(tradingDate, StockState.ENTRY_READY);
    }

    /**
     * 종목 필터 아웃 처리
     */
    @Transactional
    public void filterOutStock(Stock stock) {
        stock.markFilteredOut();
        stockRepository.save(stock);
    }
}
