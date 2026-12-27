package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.application.observability.StockBotMetrics;
import me.singingsandhill.calendar.stock.application.observability.TradeEvents;
import me.singingsandhill.calendar.stock.domain.signal.StockSignal;
import me.singingsandhill.calendar.stock.domain.signal.StockSignalRepository;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockProductType;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.domain.stock.StockState;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisQuoteResponse;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisOrderbookResponse;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisStockInfo;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 갭 상승 종목 스크리닝 서비스
 */
@Service
@Transactional(readOnly = true)
public class ScreeningService {

    private static final Logger log = LoggerFactory.getLogger(ScreeningService.class);

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final StockRepository stockRepository;
    private final StockSignalRepository signalRepository;
    private final KoreaInvestmentApiClient kisApiClient;
    private final StockProperties stockProperties;
    private final StockBotMetrics metrics;

    public ScreeningService(StockRepository stockRepository,
                            StockSignalRepository signalRepository,
                            KoreaInvestmentApiClient kisApiClient,
                            StockProperties stockProperties,
                            StockBotMetrics metrics) {
        this.stockRepository = stockRepository;
        this.signalRepository = signalRepository;
        this.kisApiClient = kisApiClient;
        this.stockProperties = stockProperties;
        this.metrics = metrics;
    }

    /**
     * 갭 상승 종목 스크리닝 실행
     */
    @Transactional
    public List<Stock> executeScreening(LocalDate tradingDate, List<String> stockCodes) {
        log.info("Starting gap screening for {} stocks (scoring={})",
            stockCodes.size(), stockProperties.getScoring().isEnabled());

        if (stockProperties.getScoring().isEnabled()) {
            return executeScoreBasedScreening(tradingDate, stockCodes);
        } else {
            return executeLegacyScreening(tradingDate, stockCodes);
        }
    }

    // ========== Score-based Screening (Phase 1) ==========

    /**
     * 복합 점수 기반 스크리닝
     * 1단계: Floor 필터 (최소한의 쓰레기 데이터 제거)
     * 2단계: 복합 점수 계산
     * 3단계: 점수 내림차순 정렬 → 상위 N개 선정
     */
    private List<Stock> executeScoreBasedScreening(LocalDate tradingDate, List<String> stockCodes) {
        List<StockCandidate> candidates = new ArrayList<>();
        ScreeningStats stats = new ScreeningStats();

        for (String stockCode : stockCodes) {
            try {
                // PR-5: KisRestClient 의 Semaphore 가 동시성/속도를 제어하므로
                // 종목 단위 Thread.sleep 폴링을 제거.
                StockCandidate candidate = evaluateStock(stockCode, tradingDate, stats);
                if (candidate != null) {
                    candidates.add(candidate);
                }
            } catch (Exception e) {
                log.warn("Error screening stock {}: {}", stockCode, e.getMessage());
                stats.errors++;
            }
        }

        // 점수 내림차순 정렬
        candidates.sort(Comparator.comparing(StockCandidate::compositeScore).reversed());

        List<StockCandidate> selected = selectCandidates(candidates);

        // 로깅
        logScoreBasedSummary(stockCodes.size(), candidates.size(), selected.size(), stats, candidates);

        // DB 저장
        List<Stock> selectedStocks = new ArrayList<>();
        for (StockCandidate c : selected) {
            stockRepository.save(c.stock());
            StockSignal signal = StockSignal.gapDetected(
                c.stock().getStockCode(),
                c.stock().getGapPercent(),
                c.stock().getMarketCap(),
                c.stock().getTradeValue(),
                c.stock().getTradeStrength()
            );
            signalRepository.save(signal);
            selectedStocks.add(c.stock());
        }

        return selectedStocks;
    }

    /**
     * 점수순 정렬된 후보에서 최종 선정.
     *
     * 두 관문을 *모두* 통과해야 한다 (ADR stock/algorithm/0008):
     *  1. 총점 &ge; {@code scoring.min-score-threshold}
     *  2. 신호 점수(갭 + 체결강도) &ge; {@code scoring.signal-min-score}
     *     — 유동성 팩터(거래대금·스프레드·시총 최대 45점)만으로 총점 임계를 넘기던 왜곡 차단.
     *
     * 과거의 {@code min-candidates} 강제 선정(점수 미달이어도 상위 N개 채우기)은 제거됐다.
     * 조건에 맞는 종목이 없으면 그날은 선정 0건이 정상이다.
     */
    List<StockCandidate> selectCandidates(List<StockCandidate> sortedCandidates) {
        int maxWatchlist = stockProperties.getScreening().getMaxWatchlistSize();
        BigDecimal minScoreThreshold = stockProperties.getScoring().getMinScoreThreshold();
        BigDecimal signalMinScore = stockProperties.getScoring().getSignalMinScore();

        List<StockCandidate> selected = new ArrayList<>();
        for (StockCandidate c : sortedCandidates) {
            if (selected.size() >= maxWatchlist) {
                break;
            }
            if (c.compositeScore().compareTo(minScoreThreshold) < 0) {
                continue;
            }
            BigDecimal signalScore = c.gapScore().add(c.strengthScore());
            if (signalScore.compareTo(signalMinScore) < 0) {
                log.debug("[{}] 신호 부족 탈락: signal={} (갭 {} + 강도 {}), 기준 {} — 총점 {}",
                    c.stock().getStockCode(), signalScore, c.gapScore(), c.strengthScore(),
                    signalMinScore, c.compositeScore());
                continue;
            }
            selected.add(c);
        }
        return selected;
    }

    /**
     * 단일 종목 평가 (Floor 필터 + 점수 계산)
     */
    private StockCandidate evaluateStock(String stockCode, LocalDate tradingDate, ScreeningStats stats) {
        KisQuoteResponse quote = kisApiClient.getQuote(stockCode);
        if (quote == null) {
            stats.apiFailures++;
            return null;
        }

        // Floor 필터 0: 거래 가능 상태 (VI·거래정지·관리·정리매매·투자경고 배제)
        if (!quote.isTradable()) {
            stats.notTradable++;
            log.debug("[{}] 거래 불가 상태 탈락: {}", stockCode, quote.tradabilityReason());
            return null;
        }
        if (!quote.hasTradabilityFields()) {
            // 응답에 상태 필드가 전혀 없으면 가드가 무력화된 것 — 필드명 확인용 계측.
            stats.tradabilityFieldsMissing++;
        }

        // Floor 필터 1: 시가 미확정 방어
        if (quote.openPrice() == null || quote.openPrice().compareTo(BigDecimal.ZERO) == 0) {
            stats.openPriceMissing++;
            return null;
        }

        // Floor 필터 1-b: 초저가 배제 — 1틱이 손절폭의 절반을 넘는 종목 (ADR stock/algorithm/0014)
        if (isBelowMinPrice(quote)) {
            stats.priceBelowFloor++;
            log.debug("[{}] Floor 최소 주가 탈락: price={} (기준: {}원 이상)", stockCode, quote.currentPrice(),
                stockProperties.getScreening().getMinPrice());
            return null;
        }

        BigDecimal gapPercent = quote.calculateGapPercent();
        BigDecimal floorGap = stockProperties.getScreening().getFloorGapPercent();
        BigDecimal floorMaxGap = stockProperties.getScoring().getFloorMaxGap();
        BigDecimal floorStrength = stockProperties.getScreening().getFloorTradeStrength();

        // Floor 필터 2: 최소 갭. 하한 미달과 상한 초과는 원인이 정반대라 따로 센다
        // (하한 다수 = 유니버스가 갭 없는 종목 위주 / 상한 다수 = 급등주 위주).
        if (gapPercent.compareTo(floorGap) < 0) {
            stats.gapBelowFloor++;
            log.debug("[{}] Floor 갭 탈락(하한 미달): gap={}% (기준: {}~{}%)", stockCode, gapPercent, floorGap, floorMaxGap);
            return null;
        }
        if (gapPercent.compareTo(floorMaxGap) > 0) {
            stats.gapAboveCeiling++;
            log.debug("[{}] Floor 갭 탈락(상한 초과): gap={}% (기준: {}~{}%)", stockCode, gapPercent, floorGap, floorMaxGap);
            return null;
        }

        // 체결강도는 시세 응답이 아니라 inquire-ccnl(tday_rltv) 별도 조회 — 갭 통과 종목만
        // (ADR stock/infrastructure/0007). null(조회 실패/미집계)은 0 으로 수렴시켜 아래 분기로.
        BigDecimal tradeStrength = kisApiClient.getTradeStrength(stockCode);
        if (tradeStrength == null) {
            tradeStrength = BigDecimal.ZERO;
        }

        // Floor 필터 3: 최소 체결강도
        // strength=0 은 ccnl 미집계/조회 실패. skipZeroStrength=true 면 스킵, false 면 통과시킴.
        if (tradeStrength.compareTo(BigDecimal.ZERO) == 0) {
            if (stockProperties.getScreening().isSkipZeroStrength()) {
                stats.zeroTradeStrength++;
                log.debug("[{}] 체결강도 미집계(=0): 데이터 부족으로 스킵", stockCode);
                return null;
            }
            log.debug("[{}] 체결강도 미집계(=0): skipZeroStrength=false 로 통과", stockCode);
            tradeStrength = floorStrength; // 후속 점수 계산을 위해 보정
        } else if (tradeStrength.compareTo(floorStrength) < 0) {
            stats.strengthFiltered++;
            log.debug("[{}] Floor 체결강도 탈락: strength={} (기준: {} 이상)", stockCode, tradeStrength, floorStrength);
            return null;
        }

        // Floor 필터 4: 최소 시가총액
        BigDecimal floorMinMarketCap = stockProperties.getScoring().getFloorMinMarketCap();
        if (quote.marketCap() != null && quote.marketCap().compareTo(floorMinMarketCap) < 0) {
            stats.marketCapFiltered++;
            log.debug("[{}] Floor 시총 탈락: {}억", stockCode,
                quote.marketCap().divide(BigDecimal.valueOf(100000000), 0, RoundingMode.HALF_UP));
            return null;
        }

        stats.floorPassed++;

        // 호가 조회 (스프레드 점수용)
        KisOrderbookResponse orderbook = kisApiClient.getOrderbook(stockCode);

        // 복합 점수 계산
        StockProperties.Scoring scoring = stockProperties.getScoring();
        BigDecimal gapScore = normalizeGapScore(gapPercent)
            .multiply(BigDecimal.valueOf(scoring.getGapWeight()));
        BigDecimal strengthScore = normalizeStrengthScore(tradeStrength)
            .multiply(BigDecimal.valueOf(scoring.getStrengthWeight()));
        BigDecimal tradeValueScore = normalizeTradeValueScore(quote.tradeValue())
            .multiply(BigDecimal.valueOf(scoring.getTradeValueWeight()));
        BigDecimal spreadScore = normalizeSpreadScore(orderbook)
            .multiply(BigDecimal.valueOf(scoring.getSpreadWeight()));
        BigDecimal marketCapScore = normalizeMarketCapScore(quote.marketCap())
            .multiply(BigDecimal.valueOf(scoring.getMarketCapWeight()));

        BigDecimal compositeScore = gapScore.add(strengthScore).add(tradeValueScore)
            .add(spreadScore).add(marketCapScore)
            .setScale(1, RoundingMode.HALF_UP);

        // Stock 엔티티 생성 — 종목명·상품 유형은 같은 기본정보 응답 1회
        KisStockInfo info = kisApiClient.getStockInfo(stockCode);
        if (isExcludedProductType(stockCode, info, stats)) {
            return null;
        }
        Stock stock = new Stock(stockCode, resolveStockName(stockCode, info, stats), tradingDate);
        stock.setProductType(info != null ? info.productType() : null);
        stock.setPrevClosePrice(quote.prevClosePrice());
        stock.setOpenPrice(quote.openPrice());
        stock.setCurrentPrice(quote.currentPrice());
        stock.setHighPrice(quote.highPrice());
        stock.setLowPrice(quote.lowPrice());
        stock.setVolume(quote.volume());
        stock.setTradeValue(quote.tradeValue());
        stock.setGapPercent(gapPercent);
        stock.setMarketCap(quote.marketCap());
        stock.setTradeStrength(tradeStrength);
        stock.setCompositeScore(compositeScore);
        if (orderbook != null) {
            stock.setSpreadPercent(orderbook.calculateSpreadPercent());
        }

        log.info("[{}] Score={} (gap={} str={} vol={} spr={} cap={}) gap={}% str={}",
            stockCode, compositeScore,
            gapScore.setScale(1, RoundingMode.HALF_UP),
            strengthScore.setScale(1, RoundingMode.HALF_UP),
            tradeValueScore.setScale(1, RoundingMode.HALF_UP),
            spreadScore.setScale(1, RoundingMode.HALF_UP),
            marketCapScore.setScale(1, RoundingMode.HALF_UP),
            gapPercent, tradeStrength);

        return new StockCandidate(stock, compositeScore, gapScore, strengthScore,
            tradeValueScore, spreadScore, marketCapScore);
    }

    /**
     * 종목명 — 기본정보 조회는 Floor 통과 종목에만 한다(콜 예산, ADR stock/infrastructure/0008).
     * 실패/부재는 종목코드로 대체(종전 동작)하고 요약 카운터에만 남긴다 — 선정에는 영향 없음.
     */
    private String resolveStockName(String stockCode, KisStockInfo info, ScreeningStats stats) {
        String name = info != null ? info.name() : null;
        if (name == null || name.isBlank()) {
            stats.nameUnresolved++;
            return stockCode;
        }
        return name;
    }

    /**
     * {@code universe.excluded-product-types}(기본 빈 목록)에 든 유형이면 뺀다 (ADR stock/algorithm/0011).
     * 유형을 모르면(조회 실패·미매핑) 빼지 않는다 — 모름을 근거로 후보를 잃지 않는다.
     */
    private boolean isExcludedProductType(String stockCode, KisStockInfo info, ScreeningStats stats) {
        StockProductType type = info != null ? info.productType() : null;
        if (type != null && stockProperties.getUniverse().getExcludedProductTypes().contains(type)) {
            stats.productTypeExcluded++;
            log.debug("[{}] 상품 유형 제외: {}", stockCode, type);
            return true;
        }
        return false;
    }

    // ========== Score Normalization Methods ==========

    /**
     * 갭 점수: 종형 분포 (center=4.0%, sigma=3.0)
     * 3~5% 최고점, 0.5% 및 15%로 갈수록 감소
     */
    BigDecimal normalizeGapScore(BigDecimal gapPercent) {
        StockProperties.Scoring s = stockProperties.getScoring();
        BigDecimal diff = gapPercent.subtract(s.getGapCenter());
        BigDecimal exponent = diff.multiply(diff).negate()
            .divide(s.getGapSigma().multiply(s.getGapSigma()).multiply(new BigDecimal("2")), 10, RoundingMode.HALF_UP);
        double score = Math.exp(exponent.doubleValue());
        return BigDecimal.valueOf(score).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * 체결강도 점수: [strengthMin, strengthMax] 선형 정규화.
     */
    BigDecimal normalizeStrengthScore(BigDecimal strength) {
        StockProperties.Scoring s = stockProperties.getScoring();
        if (strength == null || strength.compareTo(s.getStrengthMin()) <= 0) {
            return BigDecimal.ZERO;
        }
        if (strength.compareTo(s.getStrengthMax()) >= 0) {
            return BigDecimal.ONE;
        }
        return strength.subtract(s.getStrengthMin())
            .divide(s.getStrengthMax().subtract(s.getStrengthMin()), 4, RoundingMode.HALF_UP);
    }

    /**
     * 거래대금 점수: log 스케일 정규화 [tradeValueMin, tradeValueMax].
     */
    BigDecimal normalizeTradeValueScore(BigDecimal tradeValue) {
        if (tradeValue == null || tradeValue.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        StockProperties.Scoring s = stockProperties.getScoring();
        double logValue = Math.log10(tradeValue.doubleValue());
        double logMin = Math.log10(s.getTradeValueMin().doubleValue());
        double logMax = Math.log10(s.getTradeValueMax().doubleValue());
        double score = (logValue - logMin) / (logMax - logMin);
        return BigDecimal.valueOf(Math.max(0, Math.min(1, score))).setScale(4, RoundingMode.HALF_UP);
    }

    /**
     * 스프레드 점수: 역비례 - 낮을수록 고점수 [0, spreadMax].
     */
    BigDecimal normalizeSpreadScore(KisOrderbookResponse orderbook) {
        if (orderbook == null) {
            return new BigDecimal("0.5");
        }
        BigDecimal spread = orderbook.calculateSpreadPercent();
        if (spread.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ONE;
        }
        BigDecimal maxSpread = stockProperties.getScoring().getSpreadMax();
        if (spread.compareTo(maxSpread) >= 0) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.ONE.subtract(spread.divide(maxSpread, 4, RoundingMode.HALF_UP));
    }

    /**
     * 시가총액 점수: log 스케일 정규화 [marketCapMin, marketCapMax].
     */
    BigDecimal normalizeMarketCapScore(BigDecimal marketCap) {
        if (marketCap == null || marketCap.compareTo(BigDecimal.ZERO) <= 0) {
            return BigDecimal.ZERO;
        }
        StockProperties.Scoring s = stockProperties.getScoring();
        double logValue = Math.log10(marketCap.doubleValue());
        double logMin = Math.log10(s.getMarketCapMin().doubleValue());
        double logMax = Math.log10(s.getMarketCapMax().doubleValue());
        double score = (logValue - logMin) / (logMax - logMin);
        return BigDecimal.valueOf(Math.max(0, Math.min(1, score))).setScale(4, RoundingMode.HALF_UP);
    }

    // ========== Logging ==========

    private void logScoreBasedSummary(int total, int floorPassed, int selected,
                                       ScreeningStats stats, List<StockCandidate> candidates) {
        log.info("=== Screening Summary (Score-based) ===");
        log.info("Total: {}, Floor passed: {}, Selected: {}", total, floorPassed, selected);
        log.info("API failures: {}, Data insufficient: {} (openPriceMissing={}, zeroStrength={}), Errors: {}",
            stats.apiFailures, stats.dataInsufficient(),
            stats.openPriceMissing, stats.zeroTradeStrength, stats.errors);
        log.info("Floor filtered - Gap: {} (below={}, above={}), Strength: {}, MarketCap: {}, NotTradable: {}",
            stats.gapFiltered(), stats.gapBelowFloor, stats.gapAboveCeiling,
            stats.strengthFiltered, stats.marketCapFiltered, stats.notTradable);
        if (stats.nameUnresolved > 0) {
            log.warn("종목명 미확보 {}건 — search-stock-info(CTPF1002R) 실패/필드 부재로 종목코드 대체. "
                + "KisRestClient WARN 의 outputKeys 확인 필요.", stats.nameUnresolved);
        }
        if (stats.productTypeExcluded > 0) {
            log.info("상품 유형 제외 {}건 (universe.excluded-product-types={})", stats.productTypeExcluded,
                stockProperties.getUniverse().getExcludedProductTypes());
        }

        // 계측: 상태 필드가 전 종목에서 비어 있으면 거래정지 가드가 사실상 무력화된 것.
        if (total > 0 && stats.tradabilityFieldsMissing == total) {
            log.warn("거래 가능 상태 필드가 전 종목({})에서 비어 있음 — KIS 응답 필드명 확인 필요"
                + " (iscd_stat_cls_code/temp_stop_yn/mrkt_warn_cls_code/sltr_yn)", total);
        }

        // 침묵 실패 가드: 유니버스가 있는데 0건 선정이면 비정상 — 최다 탈락 버킷을 WARN.
        if (total > 0 && selected == 0) {
            log.warn("0 selected from {} universe — 탈락 버킷: gapBelowFloor={}, gapAboveCeiling={}, "
                    + "openPriceMissing={}, zeroStrength={}, strength={}, marketCap={}, notTradable={}, apiFail={}. "
                    + "유니버스/임계 점검 필요.",
                total, stats.gapBelowFloor, stats.gapAboveCeiling,
                stats.openPriceMissing, stats.zeroTradeStrength, stats.strengthFiltered,
                stats.marketCapFiltered, stats.notTradable, stats.apiFailures);
        }

        metrics.recordScreeningResult(total, floorPassed, selected,
            stats.openPriceMissing, stats.zeroTradeStrength,
            stats.gapBelowFloor, stats.gapAboveCeiling);

        TradeEvents.event("SCREENING_SUMMARY")
            .with("total", total)
            .with("floorPassed", floorPassed)
            .with("selected", selected)
            .with("openPriceMissing", stats.openPriceMissing)
            .with("zeroTradeStrength", stats.zeroTradeStrength)
            .with("gapBelowFloor", stats.gapBelowFloor)
            .with("gapAboveCeiling", stats.gapAboveCeiling)
            .with("strengthFiltered", stats.strengthFiltered)
            .with("apiFailures", stats.apiFailures)
            .with("nameUnresolved", stats.nameUnresolved)
            .log();

        if (!candidates.isEmpty()) {
            // 갭 분포
            long gap0to1 = candidates.stream().filter(c -> c.stock().getGapPercent().compareTo(BigDecimal.ONE) < 0).count();
            long gap1to3 = candidates.stream().filter(c -> {
                BigDecimal g = c.stock().getGapPercent();
                return g.compareTo(BigDecimal.ONE) >= 0 && g.compareTo(new BigDecimal("3")) < 0;
            }).count();
            long gap3to5 = candidates.stream().filter(c -> {
                BigDecimal g = c.stock().getGapPercent();
                return g.compareTo(new BigDecimal("3")) >= 0 && g.compareTo(new BigDecimal("5")) < 0;
            }).count();
            long gap5to10 = candidates.stream().filter(c -> {
                BigDecimal g = c.stock().getGapPercent();
                return g.compareTo(new BigDecimal("5")) >= 0 && g.compareTo(new BigDecimal("10")) < 0;
            }).count();
            long gap10plus = candidates.stream().filter(c -> c.stock().getGapPercent().compareTo(new BigDecimal("10")) >= 0).count();
            log.info("Gap distribution: 0-1%={}, 1-3%={}, 3-5%={}, 5-10%={}, 10%+={}",
                gap0to1, gap1to3, gap3to5, gap5to10, gap10plus);

            // 점수 분포
            long score80 = candidates.stream().filter(c -> c.compositeScore().compareTo(new BigDecimal("80")) >= 0).count();
            long score60 = candidates.stream().filter(c -> {
                BigDecimal s = c.compositeScore();
                return s.compareTo(new BigDecimal("60")) >= 0 && s.compareTo(new BigDecimal("80")) < 0;
            }).count();
            long score40 = candidates.stream().filter(c -> {
                BigDecimal s = c.compositeScore();
                return s.compareTo(new BigDecimal("40")) >= 0 && s.compareTo(new BigDecimal("60")) < 0;
            }).count();
            long score20 = candidates.stream().filter(c -> c.compositeScore().compareTo(new BigDecimal("40")) < 0).count();
            log.info("Score distribution: 80+={}, 60+={}, 40+={}, <40={}", score80, score60, score40, score20);

            if (selected > 0 && selected <= candidates.size()) {
                BigDecimal cutline = candidates.get(selected - 1).compositeScore();
                log.info("Selection cutline score: {}", cutline);
            }
        }
    }

    // ========== Legacy Screening (backward compat) ==========

    private List<Stock> executeLegacyScreening(LocalDate tradingDate, List<String> stockCodes) {
        List<Stock> qualifiedStocks = new ArrayList<>();
        ScreeningStats stats = new ScreeningStats();

        for (String stockCode : stockCodes) {
            try {
                Stock stock = screenSingleStock(stockCode, tradingDate, stats);
                if (stock != null) {
                    qualifiedStocks.add(stock);
                }
                Thread.sleep(100);
            } catch (Exception e) {
                log.warn("Error screening stock {}: {}", stockCode, e.getMessage());
                stats.errors++;
            }
        }

        int maxWatchlist = stockProperties.getScreening().getMaxWatchlistSize();
        List<Stock> selectedStocks = qualifiedStocks.stream()
            .sorted(Comparator.comparing(Stock::getGapPercent).reversed())
            .limit(maxWatchlist)
            .toList();

        logLegacyScreeningSummary(stockCodes.size(), qualifiedStocks.size(), selectedStocks.size(), stats);

        for (Stock stock : selectedStocks) {
            stockRepository.save(stock);
            StockSignal signal = StockSignal.gapDetected(
                stock.getStockCode(),
                stock.getGapPercent(),
                stock.getMarketCap(),
                stock.getTradeValue(),
                stock.getTradeStrength()
            );
            signalRepository.save(signal);
        }

        return selectedStocks;
    }

    private Stock screenSingleStock(String stockCode, LocalDate tradingDate, ScreeningStats stats) {
        KisQuoteResponse quote = kisApiClient.getQuote(stockCode);
        if (quote == null) {
            stats.apiFailures++;
            return null;
        }

        if (quote.openPrice() == null || quote.openPrice().compareTo(BigDecimal.ZERO) == 0) {
            stats.openPriceMissing++;
            return null;
        }

        // Floor 필터 1-b: 초저가 배제 — 1틱이 손절폭의 절반을 넘는 종목 (ADR stock/algorithm/0014)
        if (isBelowMinPrice(quote)) {
            stats.priceBelowFloor++;
            log.debug("[{}] Floor 최소 주가 탈락: price={} (기준: {}원 이상)", stockCode, quote.currentPrice(),
                stockProperties.getScreening().getMinPrice());
            return null;
        }

        BigDecimal gapPercent = quote.calculateGapPercent();
        BigDecimal minGap = stockProperties.getScreening().getMinGapPercent();
        BigDecimal maxGap = stockProperties.getScreening().getMaxGapPercent();

        if (gapPercent.compareTo(minGap) < 0) {
            stats.gapBelowFloor++;
            return null;
        }
        if (gapPercent.compareTo(maxGap) > 0) {
            stats.gapAboveCeiling++;
            return null;
        }

        BigDecimal minMarketCap = stockProperties.getScreening().getMinMarketCap();
        if (quote.marketCap() != null && quote.marketCap().compareTo(minMarketCap) < 0) {
            stats.marketCapFiltered++;
            return null;
        }

        BigDecimal minTradeValue = stockProperties.getScreening().getMinTradeValue();
        if (quote.tradeValue() != null && quote.tradeValue().compareTo(minTradeValue) < 0) {
            stats.tradeValueFiltered++;
            return null;
        }

        BigDecimal tradeStrength = kisApiClient.getTradeStrength(stockCode);
        BigDecimal minStrength = stockProperties.getScreening().getMinTradeStrength();
        if (tradeStrength == null || tradeStrength.compareTo(BigDecimal.ZERO) == 0) {
            stats.zeroTradeStrength++;
            return null;
        }
        if (tradeStrength.compareTo(minStrength) < 0) {
            stats.strengthFiltered++;
            return null;
        }

        KisOrderbookResponse orderbook = kisApiClient.getOrderbook(stockCode);
        if (orderbook != null) {
            BigDecimal spreadPercent = orderbook.calculateSpreadPercent();
            BigDecimal maxSpread = stockProperties.getScreening().getMaxSpreadPercent();
            if (spreadPercent.compareTo(maxSpread) > 0) {
                stats.spreadFiltered++;
                return null;
            }
        }

        KisStockInfo info = kisApiClient.getStockInfo(stockCode);
        if (isExcludedProductType(stockCode, info, stats)) {
            return null;
        }
        Stock stock = new Stock(stockCode, resolveStockName(stockCode, info, stats), tradingDate);
        stock.setProductType(info != null ? info.productType() : null);
        stock.setPrevClosePrice(quote.prevClosePrice());
        stock.setOpenPrice(quote.openPrice());
        stock.setCurrentPrice(quote.currentPrice());
        stock.setHighPrice(quote.highPrice());
        stock.setLowPrice(quote.lowPrice());
        stock.setVolume(quote.volume());
        stock.setTradeValue(quote.tradeValue());
        stock.setGapPercent(gapPercent);
        stock.setMarketCap(quote.marketCap());
        stock.setTradeStrength(tradeStrength);
        if (orderbook != null) {
            stock.setSpreadPercent(orderbook.calculateSpreadPercent());
        }

        stats.passed++;
        log.info("Stock {} passed screening: gap={}%, strength={}", stockCode, gapPercent, tradeStrength);
        return stock;
    }

    private void logLegacyScreeningSummary(int total, int qualified, int selected, ScreeningStats stats) {
        log.info("=== Screening Summary (Legacy) ===");
        log.info("Total: {}, Passed: {}, Selected: {}", total, qualified, selected);
        log.info("API failures: {}, Data insufficient: {}, Errors: {}",
            stats.apiFailures, stats.dataInsufficient(), stats.errors);
        log.info("Filtered - Gap: {}, MarketCap: {}, TradeValue: {}, Strength: {}, Spread: {}",
            stats.gapFiltered(), stats.marketCapFiltered, stats.tradeValueFiltered,
            stats.strengthFiltered, stats.spreadFiltered);
        if (stats.nameUnresolved > 0) {
            log.warn("종목명 미확보 {}건 — search-stock-info(CTPF1002R) 실패/필드 부재로 종목코드 대체. "
                + "KisRestClient WARN 의 outputKeys 확인 필요.", stats.nameUnresolved);
        }
        if (stats.productTypeExcluded > 0) {
            log.info("상품 유형 제외 {}건 (universe.excluded-product-types={})", stats.productTypeExcluded,
                stockProperties.getUniverse().getExcludedProductTypes());
        }
    }

    // ========== Inner types ==========

    record StockCandidate(Stock stock, BigDecimal compositeScore,
        BigDecimal gapScore, BigDecimal strengthScore, BigDecimal tradeValueScore,
        BigDecimal spreadScore, BigDecimal marketCapScore) {}

    /**
     * 스크리닝 탈락 사유 집계.
     *
     * {@code dataInsufficient} / {@code gapFiltered} 는 <b>원인이 다른 둘을 합친 값</b>이었고,
     * 그래서 2026-07-20~23 의 4일 연속 0건 선정에서 근본 원인(체결강도 미집계)을 로그만으로
     * 특정할 수 없었다. 이제 원인별로 따로 세고 합계는 파생값으로 유지한다(하위호환).
     */
    private static class ScreeningStats {
        int apiFailures = 0;
        int errors = 0;
        /** 시가 미확정(openPrice null/0) — 장 초반 또는 거래 없는 종목. */
        int openPriceMissing = 0;
        /** 체결강도 미집계(inquire-ccnl tday_rltv 부재/조회 실패) — 데이터 소스 문제 신호. */
        int zeroTradeStrength = 0;
        /** 갭 하한 미달 — 유니버스에 갭 종목이 없다는 신호. */
        int gapBelowFloor = 0;
        /** 갭 상한 초과 — 유니버스가 급등주 위주라는 신호. */
        int gapAboveCeiling = 0;
        int marketCapFiltered = 0;
        int tradeValueFiltered = 0;
        int strengthFiltered = 0;
        int spreadFiltered = 0;
        int notTradable = 0;
        int tradabilityFieldsMissing = 0;
        /** 종목명 미확보(search-stock-info 실패/필드 부재) — 종목코드로 대체된 건수. 선정에는 영향 없음. */
        int nameUnresolved = 0;
        /** universe.excluded-product-types 로 뺀 건수 (ADR stock/algorithm/0011). */
        int productTypeExcluded = 0;
        /** screening.min-price 미만 초저가 (ADR stock/algorithm/0014). */
        int priceBelowFloor = 0;
        int floorPassed = 0;
        int passed = 0;

        int dataInsufficient() {
            return openPriceMissing + zeroTradeStrength;
        }

        int gapFiltered() {
            return gapBelowFloor + gapAboveCeiling;
        }
    }

    private boolean isBelowMinPrice(KisQuoteResponse quote) {
        BigDecimal minPrice = stockProperties.getScreening().getMinPrice();
        BigDecimal price = quote.currentPrice() != null ? quote.currentPrice() : quote.openPrice();
        return minPrice != null && minPrice.signum() > 0 && price != null && price.compareTo(minPrice) < 0;
    }

    // ========== Query Methods ==========

    public List<Stock> getWatchlist(LocalDate tradingDate) {
        return stockRepository.findByTradingDateOrderByGapPercentDesc(tradingDate);
    }

    public List<Stock> getActiveStocks(LocalDate tradingDate) {
        return stockRepository.findActiveStocks(tradingDate);
    }

    public List<Stock> getStocksByState(LocalDate tradingDate, StockState state) {
        return stockRepository.findByTradingDateAndState(tradingDate, state);
    }
}
