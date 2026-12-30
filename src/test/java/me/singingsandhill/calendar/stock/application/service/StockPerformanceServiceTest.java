package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.domain.position.StockCloseReason;
import me.singingsandhill.calendar.stock.domain.position.StockPosition;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StockPerformanceServiceTest {

    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private final StockPositionService positions = mock(StockPositionService.class);
    private final StockRepository stocks = mock(StockRepository.class);
    private final Clock clock = Clock.fixed(ZonedDateTime.of(2027, 1, 5, 16, 0, 0, 0, KST).toInstant(), KST);
    private final StockPerformanceService service = new StockPerformanceService(positions, stocks, clock);

    private static StockPosition closed(LocalDate d, String entry, String exit, StockCloseReason reason) {
        StockPosition p = StockPosition.open("005930", d, new BigDecimal(entry), 10,
            new BigDecimal(entry).multiply(new BigDecimal("0.98")), new BigDecimal(entry));
        p.closeRemaining(new BigDecimal(exit), reason, new BigDecimal("0.00015"), new BigDecimal("0.002"));
        return p;
    }

    @Test
    void ruleVersionByDate() {
        assertThat(StockPerformanceService.ruleOn(LocalDate.of(2026, 12, 13))).isNull();
        assertThat(StockPerformanceService.ruleOn(LocalDate.of(2026, 12, 14)).adrs()).contains("0012");
        assertThat(StockPerformanceService.ruleOn(LocalDate.of(2026, 12, 27)).adrs()).contains("0013");
        assertThat(StockPerformanceService.ruleOn(LocalDate.of(2026, 12, 28)).adrs()).contains("0014");
        assertThat(service.currentRule().effectiveFrom()).isEqualTo(LocalDate.of(2026, 12, 28));
    }

    @Test
    void costIsExitProceedsMinusEntryMinusPnl() {
        StockPosition p = closed(LocalDate.of(2026, 12, 28), "10000", "10100", StockCloseReason.TP1);
        // 10주 × 100원 = 1,000원 총이익, 매도 수수료 0.015% + 세금 0.2% ≈ 218원 (진입 수수료 포함 시 그 이상)
        BigDecimal cost = StockPerformanceService.cost(p);
        assertThat(cost).isNotNull();
        assertThat(cost.add(p.getRealizedPnl())).isCloseTo(new BigDecimal("1000"), org.assertj.core.data.Offset.offset(BigDecimal.ONE));
        assertThat(cost.signum()).isPositive();
    }

    @Test
    void performanceDefaultsToCurrentRuleAndChecksTargets() {
        List<StockPosition> list = new ArrayList<>();
        list.add(closed(LocalDate.of(2026, 12, 28), "10000", "10300", StockCloseReason.TP1));
        list.add(closed(LocalDate.of(2026, 12, 29), "10000", "9800", StockCloseReason.STOP_LOSS));
        list.add(closed(LocalDate.of(2026, 12, 30), "10000", "10400", StockCloseReason.TP1));
        list.add(closed(LocalDate.of(2026, 12, 31), "10000", "10200", StockCloseReason.TP1));
        when(positions.getPositionsInRange(any(), any())).thenReturn(list);

        var p = service.performance(null, null);
        assertThat(p.from()).isEqualTo(LocalDate.of(2026, 12, 28));
        assertThat(p.to()).isEqualTo(LocalDate.of(2027, 1, 5));
        assertThat(p.tradingDays()).isEqualTo(4);
        assertThat(p.stats().trades()).isEqualTo(4);
        assertThat(p.targets().tradesMet()).isFalse();
        assertThat(p.targets().daysMet()).isFalse();
        assertThat(p.targets().profitFactorMet()).isTrue();
        assertThat(p.targets().halvesMet()).isTrue();
        assertThat(p.rule().label()).contains("반등 0.5%");
    }

    @Test
    void lastTradingDayPicksLatestDateWithClosedTrades() {
        when(positions.getPositionsInRange(any(), any())).thenReturn(List.of(
            closed(LocalDate.of(2026, 12, 29), "10000", "9800", StockCloseReason.STOP_LOSS),
            closed(LocalDate.of(2026, 12, 31), "10000", "10300", StockCloseReason.TP1),
            closed(LocalDate.of(2026, 12, 31), "20000", "19700", StockCloseReason.STOP_LOSS)));
        when(stocks.findByTradingDate(any())).thenReturn(List.of());

        var d = service.lastTradingDay(LocalDate.of(2027, 1, 5));
        assertThat(d.date()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(d.trades()).isEqualTo(2);
        assertThat(d.wins()).isEqualTo(1);
        assertThat(d.losses()).isEqualTo(1);
        assertThat(d.rows()).allSatisfy(r -> assertThat(r.rule()).contains("반등 0.5%"));
    }
}
