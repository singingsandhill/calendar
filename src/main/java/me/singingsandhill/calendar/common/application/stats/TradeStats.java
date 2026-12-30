package me.singingsandhill.calendar.common.application.stats;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * 청산 거래 묶음의 성과 요약과 누적 손익 곡선 — 주식·코인 대시보드 공용 (ADR stock/observability/0006).
 *
 * 금액은 모두 비용(수수료·세금·슬리피지) 차감 후 실현손익이다. cost 는 그 차감분(손익과 따로 보여 주려고 받는다).
 */
public final class TradeStats {

    private TradeStats() {}

    /** 청산 1건. closedAt 은 한국 시각. cost 를 모르면 null. */
    public record ClosedTrade(OffsetDateTime closedAt, BigDecimal pnl, BigDecimal pnlPercent, BigDecimal cost) {}

    /** 곡선 위 한 점 — 청산 1건마다. drawdown 은 직전 최고점 대비 (0 이하). */
    public record CurvePoint(OffsetDateTime time, BigDecimal cumulativePnl, BigDecimal drawdown) {}

    public record Summary(
        int trades,
        int wins,
        int losses,
        BigDecimal winRatePercent,
        /** 거래당 평균 손익률(%) = 기대값 */
        BigDecimal expectancyPercent,
        BigDecimal totalPnl,
        /** 총이익 ÷ 총손실 — 손실이 없으면 null */
        BigDecimal profitFactor,
        BigDecimal averageWin,
        BigDecimal averageLoss,
        BigDecimal largestWin,
        BigDecimal largestLoss,
        int maxConsecutiveLosses,
        /** 누적 손익의 최대 낙폭(원, 0 이하) */
        BigDecimal maxDrawdown,
        /** 비용 합계 — 모르는 거래는 빼고 더한다 */
        BigDecimal totalCost,
        List<CurvePoint> curve
    ) {}

    public static Summary of(List<ClosedTrade> input) {
        List<ClosedTrade> trades = input.stream()
            .filter(t -> t.pnl() != null && t.closedAt() != null)
            .sorted(Comparator.comparing(ClosedTrade::closedAt))
            .toList();
        int n = trades.size();
        BigDecimal gross = BigDecimal.ZERO;
        BigDecimal loss = BigDecimal.ZERO;
        BigDecimal pctSum = BigDecimal.ZERO;
        BigDecimal cost = BigDecimal.ZERO;
        BigDecimal largestWin = BigDecimal.ZERO;
        BigDecimal largestLoss = BigDecimal.ZERO;
        int wins = 0;
        int losses = 0;
        int streak = 0;
        int maxStreak = 0;
        BigDecimal cum = BigDecimal.ZERO;
        BigDecimal peak = BigDecimal.ZERO;
        BigDecimal mdd = BigDecimal.ZERO;
        List<CurvePoint> curve = new ArrayList<>();
        for (ClosedTrade t : trades) {
            BigDecimal p = t.pnl();
            if (p.signum() > 0) {
                wins++;
                gross = gross.add(p);
                largestWin = largestWin.max(p);
                streak = 0;
            } else {
                if (p.signum() < 0) {
                    losses++;
                    loss = loss.add(p.negate());
                    largestLoss = largestLoss.min(p);
                }
                streak++;
                maxStreak = Math.max(maxStreak, streak);
            }
            if (t.pnlPercent() != null) {
                pctSum = pctSum.add(t.pnlPercent());
            }
            if (t.cost() != null) {
                cost = cost.add(t.cost());
            }
            cum = cum.add(p);
            peak = peak.max(cum);
            BigDecimal dd = cum.subtract(peak);
            mdd = mdd.min(dd);
            curve.add(new CurvePoint(t.closedAt(), cum.setScale(0, RoundingMode.HALF_UP), dd.setScale(0, RoundingMode.HALF_UP)));
        }
        return new Summary(
            n, wins, losses,
            n == 0 ? BigDecimal.ZERO : BigDecimal.valueOf(wins * 100.0 / n).setScale(1, RoundingMode.HALF_UP),
            n == 0 ? BigDecimal.ZERO : pctSum.divide(BigDecimal.valueOf(n), 3, RoundingMode.HALF_UP),
            cum.setScale(0, RoundingMode.HALF_UP),
            loss.signum() == 0 ? null : gross.divide(loss, 2, RoundingMode.HALF_UP),
            wins == 0 ? BigDecimal.ZERO : gross.divide(BigDecimal.valueOf(wins), 0, RoundingMode.HALF_UP),
            losses == 0 ? BigDecimal.ZERO : loss.negate().divide(BigDecimal.valueOf(losses), 0, RoundingMode.HALF_UP),
            largestWin.setScale(0, RoundingMode.HALF_UP),
            largestLoss.setScale(0, RoundingMode.HALF_UP),
            maxStreak,
            mdd.setScale(0, RoundingMode.HALF_UP),
            cost.setScale(0, RoundingMode.HALF_UP),
            curve);
    }
}
