package me.singingsandhill.calendar.stock.application.bar;

import me.singingsandhill.calendar.stock.application.service.UniverseBuilder;
import me.singingsandhill.calendar.stock.domain.bar.MinuteBarRepository;
import me.singingsandhill.calendar.stock.domain.bar.UniverseDayEntry;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisDailyPriceResponse;
import me.singingsandhill.calendar.stock.infrastructure.config.StockBarProperties;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 날짜별 유니버스 전체와 시가 갭을 기록하고, 분봉을 받을 대상을 고른다 (ADR stock/observability/0005).
 *
 * 갭은 일봉 시가/전일 종가로 계산한다(09:20 현재가 갭과 다름). 종목마다 기간 일봉을 한 번만 받아 여러 날짜의 갭을
 * 한꺼번에 얻는다 — 날짜 × 종목으로 부르면 백필이 수천 번이 된다.
 */
@Service
public class UniverseDayRecorder {

    private static final Logger log = LoggerFactory.getLogger(UniverseDayRecorder.class);

    /** 기간 일봉 한 호출 최대 100건 — 달력 130일이면 거래일 90일 안팎이라 한 번에 들어온다. */
    static final int CHART_WINDOW_DAYS = 130;
    /** 첫 날짜의 전일 종가를 얻기 위해 앞으로 더 보는 기간. */
    static final int LOOKBACK_DAYS = 14;

    public static final String SOURCE_PINNED = "PINNED";
    public static final String SOURCE_FALLBACK = "FALLBACK";
    public static final String SOURCE_RANK = "RANK";
    public static final String SOURCE_SCREENED = "SCREENED";
    public static final String SOURCE_PROXY = "PROXY";

    private final KoreaInvestmentApiClient api;
    private final MinuteBarRepository repository;
    private final StockRepository stockRepository;
    private final UniverseBuilder universeBuilder;
    private final StockProperties stockProperties;
    private final StockBarProperties barProperties;

    public UniverseDayRecorder(KoreaInvestmentApiClient api,
                               MinuteBarRepository repository,
                               StockRepository stockRepository,
                               UniverseBuilder universeBuilder,
                               StockProperties stockProperties,
                               StockBarProperties barProperties) {
        this.api = api;
        this.repository = repository;
        this.stockRepository = stockRepository;
        this.universeBuilder = universeBuilder;
        this.stockProperties = stockProperties;
        this.barProperties = barProperties;
    }

    /**
     * 주어진 날짜들 중 아직 기록이 없는 날의 유니버스를 기록한다. 이미 있는 날은 API 를 부르지 않는다.
     *
     * @return 이번에 기록한 날짜 수
     */
    public int recordMissing(Collection<LocalDate> tradingDays, ApiPacer pacer) {
        List<LocalDate> missing = tradingDays.stream()
            .filter(d -> repository.findUniverse(d).isEmpty())
            .sorted()
            .toList();
        if (missing.isEmpty()) {
            return 0;
        }

        // 날짜별 종목 집합과 출처
        Map<LocalDate, Map<String, String>> sourcesByDay = new LinkedHashMap<>();
        Map<LocalDate, Set<String>> selectedByDay = new HashMap<>();
        Set<String> allCodes = new LinkedHashSet<>();
        for (LocalDate day : missing) {
            Map<String, String> sources = new LinkedHashMap<>();
            barProperties.getProxyCodes().forEach(c -> sources.put(c, SOURCE_PROXY));
            stockProperties.getUniverse().getPinned().forEach(c -> sources.putIfAbsent(c, SOURCE_PINNED));
            stockProperties.getUniverse().getFallbackCodes().forEach(c -> sources.putIfAbsent(c, SOURCE_FALLBACK));
            universeBuilder.peek(day).ifPresent(s -> s.codes().forEach(c -> sources.putIfAbsent(c, SOURCE_RANK)));
            Set<String> selected = new HashSet<>();
            for (Stock s : stockRepository.findByTradingDate(day)) {
                selected.add(s.getStockCode());
                sources.putIfAbsent(s.getStockCode(), SOURCE_SCREENED);
            }
            sourcesByDay.put(day, sources);
            selectedByDay.put(day, selected);
            allCodes.addAll(sources.keySet());
        }

        // 종목마다 기간 일봉 한 번(130일 창 단위)
        LocalDate from = missing.get(0).minusDays(LOOKBACK_DAYS);
        LocalDate to = missing.get(missing.size() - 1);
        Map<String, TreeMap<LocalDate, KisDailyPriceResponse>> charts = new HashMap<>();
        for (String code : allCodes) {
            TreeMap<LocalDate, KisDailyPriceResponse> byDate = new TreeMap<>();
            for (LocalDate wStart = from; !wStart.isAfter(to); wStart = wStart.plusDays(CHART_WINDOW_DAYS)) {
                LocalDate wEnd = wStart.plusDays(CHART_WINDOW_DAYS - 1).isAfter(to) ? to : wStart.plusDays(CHART_WINDOW_DAYS - 1);
                pacer.pace();
                List<KisDailyPriceResponse> days = api.getDailyChart(code, wStart, wEnd);
                if (days == null) {
                    log.warn("[{}] 기간 일봉 실패 {}~{} — 갭 없이 기록", code, wStart, wEnd);
                    continue;
                }
                for (KisDailyPriceResponse d : days) {
                    LocalDate date = parseDate(d.tradingDate());
                    if (date != null) {
                        byDate.put(date, d);
                    }
                }
            }
            charts.put(code, byDate);
        }

        for (LocalDate day : missing) {
            List<UniverseDayEntry> entries = new ArrayList<>();
            Set<String> selected = selectedByDay.get(day);
            sourcesByDay.get(day).forEach((code, source) -> entries.add(new UniverseDayEntry(
                day, code, source, openGapPercent(charts.get(code), day), selected.contains(code))));
            repository.saveUniverse(entries);
        }
        return missing.size();
    }

    /**
     * 분봉 수집 대상: 지수 대용 ETF ∪ 그날 선정 종목 ∪ 시가 갭이 floor-gap 이상인 종목. 대용 ETF 가 먼저 온다.
     */
    public List<String> targetsFor(LocalDate day) {
        BigDecimal floorGap = stockProperties.getScreening().getFloorGapPercent();
        Set<String> targets = new LinkedHashSet<>(barProperties.getProxyCodes());
        for (UniverseDayEntry e : repository.findUniverse(day)) {
            if (e.selected() || (e.gapPercent() != null && floorGap != null && e.gapPercent().compareTo(floorGap) >= 0)) {
                targets.add(e.stockCode());
            }
        }
        return new ArrayList<>(targets);
    }

    /** (시가 / 전 거래일 종가 - 1) × 100, 소수 둘째 자리. 자료가 없으면 null. */
    static BigDecimal openGapPercent(TreeMap<LocalDate, KisDailyPriceResponse> chart, LocalDate day) {
        if (chart == null) {
            return null;
        }
        KisDailyPriceResponse today = chart.get(day);
        Map.Entry<LocalDate, KisDailyPriceResponse> prev = chart.lowerEntry(day);
        if (today == null || prev == null || today.openPrice() == null || prev.getValue().closePrice() == null
            || today.openPrice().signum() <= 0 || prev.getValue().closePrice().signum() <= 0) {
            return null;
        }
        return today.openPrice().subtract(prev.getValue().closePrice())
            .multiply(BigDecimal.valueOf(100))
            .divide(prev.getValue().closePrice(), 2, RoundingMode.HALF_UP);
    }

    private static LocalDate parseDate(String yyyymmdd) {
        try {
            return yyyymmdd == null ? null : LocalDate.parse(yyyymmdd.trim(), DateTimeFormatter.BASIC_ISO_DATE);
        } catch (Exception e) {
            return null;
        }
    }
}
