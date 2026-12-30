package me.singingsandhill.calendar.stock.application.replay;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 리플레이 성적 요약 — 건수·승률·거래당 기대손익(%)·손익비(PF)·최대 낙폭·앞/뒤 절반 (ADR stock/observability/0005).
 * 모든 값은 비용(수수료·세금·슬리피지) 차감 후.
 */
public record ReplayReport(
    String name,
    int trades,
    int days,
    BigDecimal winRatePercent,
    BigDecimal expectancyPercent,
    BigDecimal totalPnl,
    BigDecimal profitFactor,
    BigDecimal maxDrawdown,
    BigDecimal firstHalfPnl,
    BigDecimal secondHalfPnl,
    Map<String, Long> byReason
) {

    public static ReplayReport of(String name, List<StockReplayEngine.ReplayTrade> trades, List<LocalDate> days) {
        int n = trades.size();
        long wins = trades.stream().filter(t -> t.realizedPnl().signum() > 0).count();
        BigDecimal gross = trades.stream().map(StockReplayEngine.ReplayTrade::realizedPnl)
            .filter(p -> p.signum() > 0).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal loss = trades.stream().map(StockReplayEngine.ReplayTrade::realizedPnl)
            .filter(p -> p.signum() < 0).reduce(BigDecimal.ZERO, BigDecimal::add).abs();
        BigDecimal total = gross.subtract(loss);
        BigDecimal avgPct = n == 0 ? BigDecimal.ZERO : trades.stream().map(StockReplayEngine.ReplayTrade::realizedPnlPercent)
            .reduce(BigDecimal.ZERO, BigDecimal::add).divide(BigDecimal.valueOf(n), 3, RoundingMode.HALF_UP);

        BigDecimal peak = BigDecimal.ZERO, cum = BigDecimal.ZERO, mdd = BigDecimal.ZERO;
        List<StockReplayEngine.ReplayTrade> ordered = trades.stream()
            .sorted(Comparator.comparing(StockReplayEngine.ReplayTrade::date)
                .thenComparing(StockReplayEngine.ReplayTrade::exitTime))
            .toList();
        for (StockReplayEngine.ReplayTrade t : ordered) {
            cum = cum.add(t.realizedPnl());
            peak = peak.max(cum);
            mdd = mdd.max(peak.subtract(cum));
        }

        List<LocalDate> sortedDays = days.stream().sorted().toList();
        LocalDate split = sortedDays.isEmpty() ? null : sortedDays.get(sortedDays.size() / 2);
        BigDecimal first = trades.stream().filter(t -> split != null && t.date().isBefore(split))
            .map(StockReplayEngine.ReplayTrade::realizedPnl).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal second = total.subtract(first);

        Map<String, Long> byReason = trades.stream().collect(Collectors.groupingBy(
            t -> String.valueOf(t.closeReason()), TreeMap::new, Collectors.counting()));

        return new ReplayReport(name, n, days.size(),
            n == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(wins * 100.0 / n).setScale(1, RoundingMode.HALF_UP),
            avgPct,
            total.setScale(0, RoundingMode.HALF_UP),
            loss.signum() == 0 ? null : gross.divide(loss, 2, RoundingMode.HALF_UP),
            mdd.setScale(0, RoundingMode.HALF_UP),
            first.setScale(0, RoundingMode.HALF_UP),
            second.setScale(0, RoundingMode.HALF_UP),
            byReason);
    }

    public String markdownRow() {
        return String.format("| %s | %d | %d | %s%% | %s%% | %s | %s | %s | %s / %s | %s |",
            name, trades, days, winRatePercent, expectancyPercent, totalPnl,
            profitFactor == null ? "-" : profitFactor.toPlainString(), maxDrawdown, firstHalfPnl, secondHalfPnl, byReason);
    }

    public static String markdownHeader() {
        return "| 설정 | 거래 | 거래일 | 승률 | 거래당 | 순손익(원) | PF | 최대낙폭 | 앞/뒤 절반 | 청산 사유 |\n"
            + "|---|---|---|---|---|---|---|---|---|---|";
    }
}
