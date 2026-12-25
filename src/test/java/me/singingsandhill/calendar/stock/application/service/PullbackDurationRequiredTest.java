package me.singingsandhill.calendar.stock.application.service;

import me.singingsandhill.calendar.stock.domain.screening.EntryAttemptRepository;
import me.singingsandhill.calendar.stock.domain.signal.StockSignalRepository;
import me.singingsandhill.calendar.stock.domain.stock.Stock;
import me.singingsandhill.calendar.stock.domain.stock.StockRepository;
import me.singingsandhill.calendar.stock.domain.stock.StockState;
import me.singingsandhill.calendar.stock.infrastructure.api.KoreaInvestmentApiClient;
import me.singingsandhill.calendar.stock.infrastructure.api.dto.KisOrderbookResponse;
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
 * 눌림 지속시간 필수 조건 (ADR stock/algorithm/0013).
 *
 * 2026-12 PAPER: 체결강도+호가 2/3 로 통과했지만 눌림이 3분 미만(4초~136초)이던 진입 12건이 0승 12패.
 */
class PullbackDurationRequiredTest {

    private final StockRepository stockRepository = mock(StockRepository.class);
    private final StockSignalRepository signalRepository = mock(StockSignalRepository.class);
    private final KoreaInvestmentApiClient kisApiClient = mock(KoreaInvestmentApiClient.class);
    private final EntryAttemptRepository entryAttemptRepository = mock(EntryAttemptRepository.class);

    private PullbackDetectionService service(boolean requireDuration) {
        StockProperties props = new StockProperties();
        props.getEntry().setRequirePullbackDuration(requireDuration);
        return new PullbackDetectionService(stockRepository, signalRepository, kisApiClient, props,
            entryAttemptRepository);
    }

    private Stock pullbackStartedSecondsAgo(long seconds) {
        Stock stock = new Stock("005930", "삼성전자", LocalDate.of(2026, 12, 10));
        stock.setOpenPrice(new BigDecimal("98000"));
        stock.setCurrentPrice(new BigDecimal("99800"));
        stock.updateState(StockState.PULLBACK);
        stock.restorePersistedState(new BigDecimal("101000"), LocalDateTime.now().minusMinutes(5),
            new BigDecimal("99800"), LocalDateTime.now().minusSeconds(seconds), null);
        return stock;
    }

    /** 반등 +0.5% 충족, 체결강도 PASS, 호가 불균형 PASS(매수잔량 2배). */
    private void stubStrongBounce() {
        when(kisApiClient.getQuote("005930")).thenReturn(new KisQuoteResponse("005930",
            new BigDecimal("100300"), new BigDecimal("98000"), new BigDecimal("101000"),
            new BigDecimal("97000"), new BigDecimal("97500"), BigDecimal.ZERO, BigDecimal.ZERO,
            1_000_000L, new BigDecimal("1000000000"), new BigDecimal("300000000000"), BigDecimal.ONE));
        when(kisApiClient.getTradeStrength("005930")).thenReturn(new BigDecimal("130"));
        when(kisApiClient.getOrderbook("005930")).thenReturn(new KisOrderbookResponse("005930",
            null, null, null, null, null, null, null, null, null, null, null, null, 1000L, 2000L));
    }

    @Test
    void secondsLongPullback_isRejected_evenWithStrengthAndImbalance() {
        stubStrongBounce();
        Stock stock = pullbackStartedSecondsAgo(10);

        service(true).updateStockState(stock);

        assertThat(stock.getState()).isEqualTo(StockState.PULLBACK);
    }

    @Test
    void sameTick_entersOncePullbackLastedThreeMinutes() {
        stubStrongBounce();
        Stock stock = pullbackStartedSecondsAgo(200);

        service(true).updateStockState(stock);

        assertThat(stock.getState()).isEqualTo(StockState.ENTRY_READY);
    }

    @Test
    void flagOff_restoresSoftTwoOfThree() {
        stubStrongBounce();
        Stock stock = pullbackStartedSecondsAgo(10);

        service(false).updateStockState(stock);

        assertThat(stock.getState()).isEqualTo(StockState.ENTRY_READY);
    }
}
