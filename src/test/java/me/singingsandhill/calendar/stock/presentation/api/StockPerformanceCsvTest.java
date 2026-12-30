package me.singingsandhill.calendar.stock.presentation.api;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class StockPerformanceCsvTest {

    @Test
    void escapesQuotesAndFormulaInjection() {
        assertThat(StockPerformanceApiController.csv(null)).isEmpty();
        assertThat(StockPerformanceApiController.csv("a\"b,c")).isEqualTo("\"a\"\"b,c\"");
        assertThat(StockPerformanceApiController.csv("=HYPERLINK(1)")).isEqualTo("\"'=HYPERLINK(1)\"");
        assertThat(StockPerformanceApiController.csv(new BigDecimal("-1.25"))).isEqualTo("\"-1.25\"");
    }
}
