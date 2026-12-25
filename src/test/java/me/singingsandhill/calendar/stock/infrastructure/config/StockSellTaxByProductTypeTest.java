package me.singingsandhill.calendar.stock.infrastructure.config;

import me.singingsandhill.calendar.stock.domain.stock.StockProductType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** ETF·ETN 은 증권거래세 면제 (ADR stock/algorithm/0015). */
class StockSellTaxByProductTypeTest {

    private final StockProperties.Risk risk = new StockProperties().getRisk();

    @Test
    void etfAndEtnAreTaxExempt() {
        assertThat(risk.sellTaxRateFor(StockProductType.ETF)).isZero();
        assertThat(risk.sellTaxRateFor(StockProductType.ETN)).isZero();
    }

    @Test
    void stockAndUnknownPayStockTax() {
        assertThat(risk.sellTaxRateFor(StockProductType.STOCK)).isEqualByComparingTo("0.0020");
        assertThat(risk.sellTaxRateFor(null)).isEqualByComparingTo("0.0020");
    }
}
