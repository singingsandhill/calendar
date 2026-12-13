package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.domain.screening.EntryAttemptRepository;
import me.singingsandhill.calendar.stock.domain.signal.StockSignalRepository;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.domain.stock.StockState;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisQuoteResponse;
import me.singingsandhill.calendar.stock.infrastructure.config.StockProperties;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 기준 고점 추적 회귀 테스트 (ADR stock/algorithm/0012).
 *
 * 사고 이력 (2026-12 PAPER 22건): 기준 고점이 HIGH_FORMED 첫 틱(09:20) 가격으로 고정돼,
 * 거래소 당일고가 대비 5~11% 밀린 종목을 "고점 대비 1.5% 눌림"으로 오인해 진입했다
 * (예: 443670 기준고점 5,680 / 당일고가 6,140 / 진입 5,580 → 실제 -9.1%).
 */
class PullbackHighTrackingTest {

    private static final String CODE = "443670";

    private final StockRepository stockRepository = mock(StockRepository.class);
    private final StockSignalRepository signalRepository = mock(StockSignalRepository.class);
    private final KoreaInvestmentApiClient kisApiClient = mock(KoreaInvestmentApiClient.class);
    private final EntryAttemptRepository entryAttemptRepository = mock(EntryAttemptRepository.class);

    private final PullbackDetectionService service = new PullbackDetectionService(
        stockRepository, signalRepository, kisApiClient, new StockProperties(), entryAttemptRepository);

    private Stock watching(String open) {
        Stock stock = new Stock(CODE, "테스트", LocalDate.of(2026, 12, 1));
        stock.setOpenPrice(new BigDecimal(open));
        stock.setCurrentPrice(new BigDecimal(open));
        return stock;
    }

    private void tick(String price, String dayHigh) {
        when(kisApiClient.getQuote(CODE)).thenReturn(new KisQuoteResponse(CODE, new BigDecimal(price),
            new BigDecimal("5400"), dayHigh == null ? null : new BigDecimal(dayHigh),
            new BigDecimal("5300"), new BigDecimal("5300"),
            BigDecimal.ZERO, BigDecimal.ZERO, 1_000_000L, new BigDecimal("1000000000"),
            new BigDecimal("300000000000"), BigDecimal.ONE));
    }

    @Test
    void highFormed_usesExchangeDayHigh_notFirstTickPrice() {
        Stock stock = watching("5400");
        tick("5680", "6140"); // 09:20 첫 틱: 시가 +5.2%, 그 전에 6,140 고점

        service.updateStockState(stock);

        assertThat(stock.getState()).isEqualTo(StockState.HIGH_FORMED);
        assertThat(stock.getHighAfterOpen()).isEqualByComparingTo("6140");
    }

    @Test
    void fadedGapper_isFilteredOut_insteadOfMistakenForShallowPullback() {
        Stock stock = watching("5400");
        tick("5680", "6140");
        service.updateStockState(stock);

        tick("5580", "6140"); // 첫 틱 대비 -1.76% 지만 당일고가 대비 -9.1%
        service.updateStockState(stock);

        assertThat(stock.getState()).isEqualTo(StockState.FILTERED_OUT);
    }

    @Test
    void highFormed_trailsNewHighs_beforePullback() {
        Stock stock = watching("10000");
        tick("10200", "10200");
        service.updateStockState(stock);

        tick("10800", "10800"); // 더 오름 → 기준 고점 상향
        service.updateStockState(stock);
        assertThat(stock.getHighAfterOpen()).isEqualByComparingTo("10800");
        assertThat(stock.getState()).isEqualTo(StockState.HIGH_FORMED);

        tick("10600", "10800"); // 10,800 대비 -1.85% → 진짜 눌림 (종전엔 10,200 대비 +3.9% 라 못 봄)
        service.updateStockState(stock);
        assertThat(stock.getState()).isEqualTo(StockState.PULLBACK);
    }

    @Test
    void newHighDuringPullback_resetsToHighFormed() {
        Stock stock = watching("10000");
        stock.updateState(StockState.PULLBACK);
        stock.restorePersistedState(new BigDecimal("10500"), LocalDateTime.now().minusMinutes(5),
            new BigDecimal("10300"), LocalDateTime.now().minusMinutes(4), null);

        tick("10550", "10550");
        service.updateStockState(stock);

        assertThat(stock.getState()).isEqualTo(StockState.HIGH_FORMED);
        assertThat(stock.getHighAfterOpen()).isEqualByComparingTo("10550");
        assertThat(stock.getPullbackLow()).isNull();
        assertThat(stock.getPullbackStartAt()).isNull();
    }

    @Test
    void missingDayHigh_fallsBackToCurrentPrice() {
        Stock stock = watching("5400");
        tick("5680", null);

        service.updateStockState(stock);

        assertThat(stock.getHighAfterOpen()).isEqualByComparingTo("5680");
    }
}
