package me.singingsandhill.calendar.stock.domain;

import me.singingsandhill.calendar.stock.domain.position.StockPosition;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** 보유 중 가격 경로(MFE/MAE) 기록 (ADR stock/observability/0004). */
class StockPositionExcursionTest {

    private StockPosition position() {
        return StockPosition.open("125490", LocalDate.of(2026, 12, 10),
            new BigDecimal("10000"), 10, new BigDecimal("9800"), new BigDecimal("10500"));
    }

    @Test
    void noTicks_excursionIsNull() {
        StockPosition p = position();
        assertThat(p.maxFavorableExcursionPct()).isNull();
        assertThat(p.maxAdverseExcursionPct()).isNull();
    }

    @Test
    void tracksHighestAndLowestSeenPrice() {
        StockPosition p = position();
        p.recordPriceExcursion(new BigDecimal("10100"));
        p.recordPriceExcursion(new BigDecimal("10250"));
        p.recordPriceExcursion(new BigDecimal("9900"));
        p.recordPriceExcursion(new BigDecimal("9790"));
        p.recordPriceExcursion(new BigDecimal("10000"));

        assertThat(p.maxFavorableExcursionPct()).isEqualByComparingTo("2.5");
        assertThat(p.maxAdverseExcursionPct()).isEqualByComparingTo("-2.1");
    }

    @Test
    void restoredValuesSurviveReload() {
        StockPosition p = position();
        p.restorePriceExcursion(new BigDecimal("10300"), new BigDecimal("9950"));
        p.recordPriceExcursion(new BigDecimal("10200"));

        assertThat(p.getMaxPriceSinceEntry()).isEqualByComparingTo("10300");
        assertThat(p.getMinPriceSinceEntry()).isEqualByComparingTo("9950");
    }
}
