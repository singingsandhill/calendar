package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.common.application.stats.TradeStats;
import me.singingsandhill.calendar.common.presentation.time.ServerTime;
import me.singingsandhill.calendar.stock.domain.position.StockPosition;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 주식 봇 성과 읽기 전용 — "현행 규칙 이후 성과", 마지막 거래일 요약, 거래 목록 (ADR stock/observability/0006).
 *
 * 규칙이 바뀐 날 이전 거래와 섞으면 지금 규칙이 통하는지 알 수 없다. 그래서 기본 구간은 현행 규칙 적용일부터다.
 * 채택 기준(100건·20거래일·거래당 +0.2%·PF 1.3·앞뒤 절반 모두 플러스)은 2026-12-24 전략 계획의 기준과 같다.
 */
@Service
@Transactional(readOnly = true)
public class StockPerformanceService {

    /**
     * 매매 규칙 적용일 — 진입·청산 규칙 ADR 이 배포된 다음 거래일. 새 규칙을 배포하면 여기 한 줄 추가한다.
     * 날짜는 git log 의 커밋·배포일 기준 (0012·0013: 2026-12-13 커밋, 0014·0015: 2026-12-27 배포).
     */
    public static final List<RuleVersion> RULE_VERSIONS = List.of(
        new RuleVersion(LocalDate.of(2026, 12, 14), "고점 추적·눌림 3분", "stock/algorithm/0012, 0013"),
        new RuleVersion(LocalDate.of(2026, 12, 28), "반등 0.5%·일일 손절 1회", "stock/algorithm/0014, 0015")
    );

    public static final int TARGET_TRADES = 100;
    public static final int TARGET_DAYS = 20;
    public static final BigDecimal TARGET_EXPECTANCY_PERCENT = new BigDecimal("0.2");
    public static final BigDecimal TARGET_PROFIT_FACTOR = new BigDecimal("1.3");

    private final StockPositionService positionService;
    private final StockRepository stockRepository;
    private final Clock clock;

    public StockPerformanceService(StockPositionService positionService, StockRepository stockRepository, Clock clock) {
        this.positionService = positionService;
        this.stockRepository = stockRepository;
        this.clock = clock;
    }

    public record RuleVersion(LocalDate effectiveFrom, String label, String adrs) {}

    public record Targets(int trades, int tradingDays, BigDecimal expectancyPercent, BigDecimal profitFactor,
                          boolean tradesMet, boolean daysMet, boolean expectancyMet, boolean profitFactorMet,
                          BigDecimal firstHalfPnl, BigDecimal secondHalfPnl, boolean halvesMet) {}

    public record Performance(LocalDate from, LocalDate to, RuleVersion rule, int tradingDays,
                              TradeStats.Summary stats, Targets targets, List<RuleVersion> ruleVersions) {}

    /** 거래 한 줄 — 기록 화면·CSV·거래일 요약 공용. 시각은 한국 시각. */
    public record TradeRow(Long id, LocalDate tradingDate, String stockCode, String stockName, String status,
                           java.time.OffsetDateTime enteredAt, java.time.OffsetDateTime closedAt,
                           BigDecimal entryPrice, Integer quantity, BigDecimal exitPrice,
                           BigDecimal realizedPnl, BigDecimal realizedPnlPercent, BigDecimal cost,
                           BigDecimal mfePercent, BigDecimal maePercent, String closeReason, String rule) {}

    public record DaySummary(LocalDate date, int trades, int wins, int losses, BigDecimal pnl, List<TradeRow> rows) {}

    /** 현재 적용 중인 규칙 (오늘 기준). */
    public RuleVersion currentRule() {
        return ruleOn(LocalDate.now(clock));
    }

    public static RuleVersion ruleOn(LocalDate date) {
        RuleVersion found = null;
        for (RuleVersion r : RULE_VERSIONS) {
            if (!date.isBefore(r.effectiveFrom())) {
                found = r;
            }
        }
        return found;
    }

    /** from 이 null 이면 현행 규칙 적용일부터, to 가 null 이면 오늘까지. */
    public Performance performance(LocalDate from, LocalDate to) {
        LocalDate today = LocalDate.now(clock);
        RuleVersion current = ruleOn(today);
        LocalDate start = from != null ? from : current != null ? current.effectiveFrom() : today.minusDays(30);
        LocalDate end = to != null ? to : today;
        List<StockPosition> closed = closed(positionService.getPositionsInRange(start, end));
        TradeStats.Summary stats = TradeStats.of(closed.stream()
            .map(p -> new TradeStats.ClosedTrade(ServerTime.kst(p.getClosedAt()), p.getRealizedPnl(),
                p.getRealizedPnlPercent(), cost(p)))
            .toList());
        int days = (int) closed.stream().map(StockPosition::getTradingDate).distinct().count();
        return new Performance(start, end, ruleOn(start), days, stats, targets(stats, days), RULE_VERSIONS);
    }

    /** before(포함) 이전에 청산 거래가 있던 가장 최근 거래일. 2주 안에 없으면 null. */
    public DaySummary lastTradingDay(LocalDate before) {
        List<StockPosition> recent = closed(positionService.getPositionsInRange(before.minusDays(14), before));
        LocalDate last = recent.stream().map(StockPosition::getTradingDate).max(Comparator.naturalOrder()).orElse(null);
        if (last == null) {
            return null;
        }
        List<StockPosition> day = recent.stream().filter(p -> last.equals(p.getTradingDate())).toList();
        List<TradeRow> rows = rows(day);
        BigDecimal pnl = day.stream().map(StockPosition::getRealizedPnl).reduce(BigDecimal.ZERO, BigDecimal::add);
        int wins = (int) day.stream().filter(p -> p.getRealizedPnl().signum() > 0).count();
        int losses = (int) day.stream().filter(p -> p.getRealizedPnl().signum() < 0).count();
        return new DaySummary(last, day.size(), wins, losses, pnl, rows);
    }

    public List<TradeRow> trades(LocalDate from, LocalDate to) {
        List<StockPosition> list = new ArrayList<>(positionService.getPositionsInRange(from, to));
        list.sort(Comparator.comparing((StockPosition p) -> p.getEnteredAt() != null ? p.getEnteredAt() : p.getCreatedAt(),
            Comparator.nullsLast(Comparator.naturalOrder())));
        return rows(list);
    }

    /** 종목명 — 포지션엔 코드만 있어 그날 선정 종목 표에서 찾는다. 못 찾으면 맵에 없음. */
    public Map<String, String> stockNames(List<StockPosition> positions) {
        Map<String, String> names = new HashMap<>();
        positions.stream().map(StockPosition::getTradingDate).filter(Objects::nonNull).distinct().forEach(date -> {
            for (Stock s : stockRepository.findByTradingDate(date)) {
                if (s.getStockName() != null) {
                    names.put(key(s.getStockCode(), date), s.getStockName());
                }
            }
        });
        return names;
    }

    public static String key(String code, LocalDate date) {
        return code + "@" + date;
    }

    /**
     * 비용(수수료·세금 등) = 청산 대금 − 진입가 × 청산 수량 − 실현손익. 모르면 null.
     * 실현손익이 비용 차감 후 값이라 이 차이가 곧 비용이다.
     */
    public static BigDecimal cost(StockPosition p) {
        if (p.getTotalExitAmount() == null || p.getTotalExitQuantity() == null || p.getEntryPrice() == null
            || p.getRealizedPnl() == null) {
            return null;
        }
        BigDecimal gross = p.getTotalExitAmount().subtract(p.getEntryPrice().multiply(BigDecimal.valueOf(p.getTotalExitQuantity())));
        return gross.subtract(p.getRealizedPnl()).setScale(0, RoundingMode.HALF_UP);
    }

    // ==================== 내부 ====================

    private List<TradeRow> rows(List<StockPosition> positions) {
        Map<String, String> names = stockNames(positions);
        return positions.stream().map(p -> {
            RuleVersion r = p.getTradingDate() != null ? ruleOn(p.getTradingDate()) : null;
            BigDecimal exit = p.getAverageExitPrice();
            return new TradeRow(p.getId(), p.getTradingDate(), p.getStockCode(),
                names.get(key(p.getStockCode(), p.getTradingDate())),
                p.getStatus() != null ? p.getStatus().name() : null,
                ServerTime.kst(p.getEnteredAt()), ServerTime.kst(p.getClosedAt()),
                p.getEntryPrice(), p.getEntryQuantity(), exit,
                p.getRealizedPnl(), p.getRealizedPnlPercent(), cost(p),
                scale2(p.maxFavorableExcursionPct()), scale2(p.maxAdverseExcursionPct()),
                p.getCloseReason() != null ? p.getCloseReason().name() : null,
                r != null ? r.label() : "이전 규칙");
        }).toList();
    }

    private static List<StockPosition> closed(List<StockPosition> positions) {
        return positions.stream().filter(p -> p.getRealizedPnl() != null && p.getClosedAt() != null).toList();
    }

    private static Targets targets(TradeStats.Summary s, int days) {
        List<TradeStats.CurvePoint> curve = s.curve();
        BigDecimal first = BigDecimal.ZERO;
        BigDecimal second = BigDecimal.ZERO;
        if (!curve.isEmpty()) {
            int half = curve.size() / 2;
            BigDecimal atHalf = half == 0 ? BigDecimal.ZERO : curve.get(half - 1).cumulativePnl();
            first = atHalf;
            second = curve.get(curve.size() - 1).cumulativePnl().subtract(atHalf);
        }
        boolean pfMet = s.trades() > 0 && (s.profitFactor() == null ? s.totalPnl().signum() > 0
            : s.profitFactor().compareTo(TARGET_PROFIT_FACTOR) >= 0);
        return new Targets(TARGET_TRADES, TARGET_DAYS, TARGET_EXPECTANCY_PERCENT, TARGET_PROFIT_FACTOR,
            s.trades() >= TARGET_TRADES, days >= TARGET_DAYS,
            s.trades() > 0 && s.expectancyPercent().compareTo(TARGET_EXPECTANCY_PERCENT) >= 0, pfMet,
            first, second, curve.size() >= 2 && first.signum() > 0 && second.signum() > 0);
    }

    private static BigDecimal scale2(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }
}
