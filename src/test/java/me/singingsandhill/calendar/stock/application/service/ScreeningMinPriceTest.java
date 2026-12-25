package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.application.observability.StockBotMetrics;
import me.singingsandhill.calendar.stock.domain.signal.StockSignalRepository;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisQuoteResponse;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 초저가 배제 (ADR stock/algorithm/0014) — 2026-12 PAPER 에서 107~124원 ETF(252670) 3건이
 * 1틱(0.8~0.9%) 단위 체결로 손절폭을 넘겨 -4,266원.
 */
class ScreeningMinPriceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 24);

    /** 갭 4%, 시총 1000억, 거래대금 100억 — 가격만 바꾼다. */
    private static KisQuoteResponse quote(String price, String prevClose) {
        return new KisQuoteResponse("252670",
            new BigDecimal(price), new BigDecimal(price), new BigDecimal(price),
            new BigDecimal(price), new BigDecimal(prevClose), BigDecimal.ZERO,
            new BigDecimal("4.0"), 1_000_000L, new BigDecimal("10000000000"),
            new BigDecimal("100000000000"), new BigDecimal("1.0"));
    }

    private ScreeningService service(KoreaInvestmentApiClient api, StockProperties props) {
        return new ScreeningService(mock(StockRepository.class), mock(StockSignalRepository.class),
            api, props, mock(StockBotMetrics.class));
    }

    @Test
    void belowMinPrice_isFilteredBeforeStrengthLookup() {
        KoreaInvestmentApiClient api = mock(KoreaInvestmentApiClient.class);
        when(api.getQuote(anyString())).thenReturn(quote("117", "112.5"));

        assertThat(service(api, new StockProperties()).executeScreening(TODAY, List.of("252670"))).isEmpty();
        verify(api, never()).getTradeStrength(anyString());
    }

    @Test
    void minPriceZero_disablesFilter() {
        KoreaInvestmentApiClient api = mock(KoreaInvestmentApiClient.class);
        when(api.getQuote(anyString())).thenReturn(quote("117", "112.5"));
        when(api.getTradeStrength(anyString())).thenReturn(new BigDecimal("130"));
        StockProperties props = new StockProperties();
        props.getScreening().setMinPrice(BigDecimal.ZERO);

        service(api, props).executeScreening(TODAY, List.of("252670"));

        verify(api).getTradeStrength("252670");
    }
}
