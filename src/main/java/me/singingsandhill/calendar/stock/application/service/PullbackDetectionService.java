package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import me.singingsandhill.calendar.stock.domain.screening.EntryAttempt;
import me.singingsandhill.calendar.stock.domain.screening.EntryAttemptRepository;
import me.singingsandhill.calendar.stock.domain.signal.StockSignal;
import me.singingsandhill.calendar.stock.domain.signal.StockSignalRepository;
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
     * 단일 종목 상태 업데이트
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
            switch (before) {
                case WATCHING -> checkHighFormation(stock, currentPrice, highCandidate);
                case HIGH_FORMED -> checkPullbackEntry(stock, currentPrice, highCandidate);
                case PULLBACK -> checkBounceConfirmation(stock, currentPrice, highCandidate);
                default -> {}
            }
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

    /**
     * 기준 고점 후보 = max(현재가, 거래소 당일고가) — ADR stock/algorithm/0012.
     * 트레이딩 루프는 09:20 에 시작하므로 그 전에 찍힌 갭 고점은 거래소 당일고가(stck_hgpr)로만 알 수 있다.
     * 당일고가가 없거나 0 이면(필드 부재) 현재가만 쓴다 — 종전 동작으로 무회귀.
     */
    static BigDecimal highCandidate(BigDecimal currentPrice, BigDecimal dayHigh) {
        if (dayHigh == null || dayHigh.compareTo(BigDecimal.ZERO) <= 0) {
            return currentPrice;
        }
        return dayHigh.max(currentPrice);
    }

    /**
     * 고점 형성 체크 (WATCHING → HIGH_FORMED)
     * 조건: 현재가 >= 시가 × (1 + entry.high-threshold-percent)
     * 기준 고점은 형성 시점 현재가가 아니라 당일 최고가 (ADR stock/algorithm/0012).
     */
    private void checkHighFormation(Stock stock, BigDecimal currentPrice, BigDecimal highCandidate) {
        BigDecimal threshold = stockProperties.getEntry().getHighThresholdPercent();

        if (stock.isHighFormed(threshold)) {
            stock.recordHighFormed(highCandidate);
            log.info("HIGH_FORMED: {} at {} (high {}, +{}% from open)",
                stock.getStockCode(), currentPrice, highCandidate, stock.calculateReturnFromOpen());

            // 고점 형성 시그널 저장 (highPrice = 기준 고점, currentPrice = 형성 시점가)
            StockSignal signal = StockSignal.highFormed(
                stock.getStockCode(), highCandidate, currentPrice);
            signalRepository.save(signal);
        }
    }

    /**
     * 눌림목 진입 체크 (HIGH_FORMED → PULLBACK)
     * 조건: 고점 대비 -entry.pullback-min-percent ~ -entry.pullback-max-percent 하락
     */
    private void checkPullbackEntry(Stock stock, BigDecimal currentPrice, BigDecimal highCandidate) {
        // 고점은 HIGH_FORMED 동안 장중 최고가를 따라간다 (ADR stock/algorithm/0012)
        stock.raiseHighAfterOpen(highCandidate);

        BigDecimal minPullback = stockProperties.getEntry().getPullbackMinPercent();
        BigDecimal maxPullback = stockProperties.getEntry().getPullbackMaxPercent();

        // 과도한 하락 체크 (pullback-max-percent 초과)
        if (stock.isPullbackTooDeep(maxPullback)) {
            stock.markFilteredOut();
            log.info("FILTERED_OUT: {} dropped too deep ({}% from high)",
                stock.getStockCode(), stock.calculateDropFromHigh());
            return;
        }

        // 눌림목 범위 내 체크
        if (stock.isInPullbackRange(minPullback, maxPullback)) {
            stock.recordPullbackStart(currentPrice);
            log.info("PULLBACK: {} at {} ({}% from high)",
                stock.getStockCode(), currentPrice, stock.calculateDropFromHigh());
        }
    }

    /**
     * 반등 확인 체크 (PULLBACK → ENTRY_READY)
     * 조건: 눌림목 저점 대비 +entry.bounce-threshold-percent 반등
     */
    private void checkBounceConfirmation(Stock stock, BigDecimal currentPrice, BigDecimal highCandidate) {
        // 눌림 중 신고가 → 눌림 무효, 새 고점에서 다시 시작 (ADR stock/algorithm/0012)
        BigDecimal high = stock.getHighAfterOpen();
        if (high != null && highCandidate.compareTo(high) > 0) {
            stock.resetToHighFormed(highCandidate);
            log.info("HIGH_RESET: {} new high {} during pullback (prev {})",
                stock.getStockCode(), highCandidate, high);
            return;
        }

        BigDecimal maxPullback = stockProperties.getEntry().getPullbackMaxPercent();

        // 과도한 하락 재체크
        if (stock.isPullbackTooDeep(maxPullback)) {
            stock.markFilteredOut();
            log.info("FILTERED_OUT: {} dropped too deep during pullback ({}% from high)",
                stock.getStockCode(), stock.calculateDropFromHigh());
            return;
        }

        // 눌림목 저점 갱신
        stock.updatePullbackLow(currentPrice);

        // 반등 확인
        BigDecimal bounceThreshold = stockProperties.getEntry().getBounceThresholdPercent();
        if (stock.isBounceConfirmed(bounceThreshold)) {
            // 추가 조건 체크: 체결강도, 호가 불균형
            if (validateEntryConditions(stock)) {
                stock.markEntryReady();
                log.info("ENTRY_READY: {} at {} (+{}% bounce from pullback low)",
                    stock.getStockCode(), currentPrice, stock.calculateBounceFromLow());

                // 진입 준비 시그널 저장
                StockSignal signal = StockSignal.pullbackEntry(
                    stock.getStockCode(),
                    stock.getHighAfterOpen(),
                    stock.calculateDropFromHigh(),
                    stock.calculateBounceFromLow(),
                    currentPrice
                );
                signalRepository.save(signal);
            }
        }
    }

    /**
     * 진입 조건 추가 검증
     * softEntryValidation=true: 3개 조건 중 2개 충족 시 통과
     * softEntryValidation=false: 3개 조건 모두 충족 필요
     */
    private boolean validateEntryConditions(Stock stock) {
        StockProperties.Entry entryConfig = stockProperties.getEntry();
        boolean softValidation = entryConfig.isSoftEntryValidation();
        int passedConditions = 0;
        int totalConditions = 3;

        // 조건 1: 체결강도 체크
        // PR-4: tradeStrength null/0 도 FAIL 로 취급 (이전: null=PASS 위양성).
        BigDecimal tradeStrength = kisApiClient.getTradeStrength(stock.getStockCode());
        boolean strengthPassed = tradeStrength != null
            && tradeStrength.compareTo(BigDecimal.ZERO) > 0
            && tradeStrength.compareTo(entryConfig.getEntryMinStrength()) >= 0;
        if (strengthPassed) {
            passedConditions++;
        } else {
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
        if (imbalancePassed) {
            passedConditions++;
        }

        // 조건 3: 눌림목 시간 체크
        // pullbackStartAt null 은 데이터 없음 = FAIL — 조건 1·2와 동일 원칙 (데이터 부족 ≠ 통과).
        // null 을 통과 처리하면 soft 2/3 에서 실질 문턱이 1개로 내려간다.
        boolean timePassed = false;
        LocalDateTime pullbackStart = stock.getPullbackStartAt();
        if (pullbackStart == null) {
            log.debug("Entry condition failed for {}: pullbackStartAt unavailable", stock.getStockCode());
        } else {
            long pullbackMinutes = java.time.Duration.between(pullbackStart, LocalDateTime.now()).toMinutes();
            int minMinutes = entryConfig.getMinPullbackMinutes();
            int maxMinutes = entryConfig.getMaxPullbackMinutes();
            timePassed = pullbackMinutes >= minMinutes && pullbackMinutes <= maxMinutes;
            if (!timePassed) {
                log.debug("Entry condition failed for {}: pullback={}min (range: {}-{}min)",
                    stock.getStockCode(), pullbackMinutes, minMinutes, maxMinutes);
            }
        }
        if (timePassed) {
            passedConditions++;
        }

        int requiredConditions = softValidation ? 2 : totalConditions;
        // 눌림 지속시간 필수 (ADR stock/algorithm/0013) — 체결강도+호가만으로 수 초짜리 눌림에 진입하던 경로 차단
        boolean durationRequired = entryConfig.isRequirePullbackDuration();
        boolean result = passedConditions >= requiredConditions && (!durationRequired || timePassed);

        String rejectReason = result ? null
            : (durationRequired && !timePassed ? "time" : firstReason(strengthPassed, imbalancePassed, timePassed));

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
                stock.getStockCode(), passedConditions, totalConditions, requiredConditions, softValidation);
        } else {
            log.info("Entry validated for {}: {}/{} conditions passed (soft={})",
                stock.getStockCode(), passedConditions, totalConditions, softValidation);
        }

        return result;
    }

    private static String firstReason(boolean strength, boolean imbalance, boolean time) {
        if (!strength) return "strength";
        if (!imbalance) return "imbalance";
        if (!time) return "time";
        return "unknown";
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
