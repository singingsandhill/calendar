package me.singingsandhill.calendar.common.application.stats;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TradeStatsTest {

    private static TradeStats.ClosedTrade t(int minute, String pnl, String pct, String cost) {
        return new TradeStats.ClosedTrade(OffsetDateTime.parse("2026-12-28T09:00:00+09:00").plusMinutes(minute),
            new BigDecimal(pnl), new BigDecimal(pct), cost == null ? null : new BigDecimal(cost));
    }

    @Test
    void summarizesWinsLossesDrawdownAndCost() {
        // 시간 순: +1000, -400, -300, +200  → 누적 1000, 600, 300, 500 / 최대낙폭 -700 / 연속 손실 2
        var s = TradeStats.of(List.of(t(30, "200", "0.2", "50"), t(0, "1000", "1.0", "100"),
            t(10, "-400", "-0.4", "80"), t(20, "-300", "-0.3", null)));

        assertThat(s.trades()).isEqualTo(4);
        assertThat(s.wins()).isEqualTo(2);
        assertThat(s.losses()).isEqualTo(2);
        assertThat(s.totalPnl()).isEqualByComparingTo("500");
        assertThat(s.profitFactor()).isEqualByComparingTo("1.71");
        assertThat(s.maxDrawdown()).isEqualByComparingTo("-700");
        assertThat(s.maxConsecutiveLosses()).isEqualTo(2);
        assertThat(s.totalCost()).isEqualByComparingTo("230");
        assertThat(s.expectancyPercent()).isEqualByComparingTo("0.125");
        assertThat(s.curve()).extracting(c -> c.cumulativePnl().intValue()).containsExactly(1000, 600, 300, 500);
    }

    @Test
    void emptyAndNoLossCases() {
        var empty = TradeStats.of(List.of());
        assertThat(empty.trades()).isZero();
        assertThat(empty.curve()).isEmpty();
        assertThat(empty.profitFactor()).isNull();

        var allWin = TradeStats.of(List.of(t(0, "100", "0.1", null)));
        assertThat(allWin.profitFactor()).isNull();
        assertThat(allWin.maxDrawdown()).isEqualByComparingTo("0");
    }
}
